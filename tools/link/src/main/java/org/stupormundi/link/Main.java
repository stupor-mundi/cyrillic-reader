package org.stupormundi.link;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Command line entry point: links the Russian and English text of each chunk at sentence level and
 * writes {@code links.json}.
 */
public class Main {

    private static final String USAGE = """
            Usage: java -jar link.jar <dataDir> <bookId> [segmentId] [--dry-run]
              segmentId  only the chunks of that segment (from audio_index.json); default: all chunks
              --dry-run  only split into sentences and print the counts; no model calls, nothing written
            """;

    public static void main(String[] args) {
        try {
            run(args);
        } catch (Exception e) {
            System.err.println("Fatal error: " + e.getMessage());
            e.printStackTrace(System.err);
            System.exit(1);
        }
    }

    private static void run(String[] args) throws Exception {
        boolean dryRun = false;
        List<String> positional = new ArrayList<>();
        for (String arg : args) {
            if (arg.equals("--dry-run")) {
                dryRun = true;
            } else {
                positional.add(arg);
            }
        }
        if (positional.size() < 2 || positional.size() > 3) {
            System.err.println("Error: expected <dataDir> <bookId> [segmentId]");
            System.err.println(USAGE);
            System.exit(1);
        }
        String bookId = positional.get(1);
        String segmentId = positional.size() == 3 ? positional.get(2) : null;
        Path baseDir = Path.of(positional.get(0), bookId);

        Inputs.RuBook ruBook = read(baseDir.resolve("ru.json"), Inputs.RuBook.class);
        Inputs.EnBook enBook = read(baseDir.resolve("en.json"), Inputs.EnBook.class);
        Inputs.ChunksFile chunksFile = read(baseDir.resolve("chunks.json"), Inputs.ChunksFile.class);

        Map<String, Inputs.RuParagraph> ruById = new HashMap<>();
        for (Inputs.RuParagraph p : ruBook.paragraphs()) {
            ruById.put(p.id(), p);
        }
        Map<String, Inputs.EnParagraph> enById = new HashMap<>();
        for (Inputs.EnParagraph p : enBook.paragraphs()) {
            enById.put(p.id(), p);
        }

        List<Inputs.ChunkEntry> chunks = chunksFile.chunks();
        if (segmentId != null) {
            Inputs.AudioIndex index = read(baseDir.resolve("audio_index.json"), Inputs.AudioIndex.class);
            chunks = chunksOfSegment(index, segmentId, ruBook, chunksFile);
        }
        System.err.println("Chunks to process: " + chunks.size());

        if (dryRun) {
            ChunkLinker linker = new ChunkLinker(null, ruById, enById);
            for (Inputs.ChunkEntry chunk : chunks) {
                System.out.printf("%s: %d ru paragraphs -> %d sentences, %d en paragraphs -> %d sentences%n",
                        chunk.id(), chunk.ru().size(), linker.russianSentences(chunk).size(),
                        chunk.en().size(), linker.englishSentences(chunk).size());
            }
            return;
        }

        String apiKey = System.getenv("ANTHROPIC_API_KEY");
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException("Environment variable ANTHROPIC_API_KEY must be set.");
        }
        ChunkLinker linker = new ChunkLinker(new SentenceAligner(new AnthropicClient(apiKey)), ruById, enById);

        List<ChunkLinker.Result> results = new ArrayList<>();
        List<Link> newLinks = new ArrayList<>();
        Set<String> processed = new HashSet<>();
        int n = 0;
        for (Inputs.ChunkEntry chunk : chunks) {
            n++;
            ChunkLinker.Result result = linker.link(chunk);
            System.err.printf("[%d/%d] %s: %d ru / %d en sentences -> %d links%s%n", n, chunks.size(), chunk.id(),
                    result.ruSentences(), result.enSentences(), result.links().size(), result.failed() ? " (FAILED)" : "");
            results.add(result);
            // A chunk that failed keeps whatever links it had before; the others are replaced.
            if (!result.failed()) {
                newLinks.addAll(result.links());
                processed.add(chunk.id());
            }
        }

        List<String> chunkOrder = new ArrayList<>();
        for (Inputs.ChunkEntry c : chunksFile.chunks()) {
            chunkOrder.add(c.id());
        }
        LinksFile.merge(baseDir.resolve("links.json"), bookId, chunkOrder, processed, newLinks);
        System.err.println();
        System.err.print(CoverageReport.format(results));
        System.err.println("Wrote " + baseDir.resolve("links.json"));
    }

    /** The chunks that contain at least one paragraph of the segment. */
    private static List<Inputs.ChunkEntry> chunksOfSegment(Inputs.AudioIndex index, String segmentId,
                                                           Inputs.RuBook ruBook, Inputs.ChunksFile chunksFile) {
        Inputs.SegmentEntry segment = index.segments().stream()
                .filter(s -> segmentId.equals(s.id()))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Segment not found in audio_index.json: " + segmentId));
        Map<String, Integer> position = new LinkedHashMap<>();
        for (int i = 0; i < ruBook.paragraphs().size(); i++) {
            position.put(ruBook.paragraphs().get(i).id(), i);
        }
        Integer from = position.get(segment.startParagraph());
        Integer to = position.get(segment.endParagraph());
        if (from == null || to == null) {
            throw new IllegalArgumentException("Segment " + segmentId + " refers to paragraphs not in ru.json.");
        }
        List<Inputs.ChunkEntry> selected = new ArrayList<>();
        for (Inputs.ChunkEntry chunk : chunksFile.chunks()) {
            boolean inside = chunk.ru().stream().map(position::get).anyMatch(p -> p != null && p >= from && p <= to);
            if (inside) {
                selected.add(chunk);
            }
        }
        return selected;
    }

    private static <T> T read(Path path, Class<T> type) throws java.io.IOException {
        if (!Files.exists(path)) {
            throw new IllegalArgumentException("File not found: " + path);
        }
        return Json.MAPPER.readValue(path.toFile(), type);
    }
}
