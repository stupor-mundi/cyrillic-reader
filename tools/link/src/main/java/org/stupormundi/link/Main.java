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
 * Command line entry point: links the Russian and English text of each chunk and writes
 * {@code links.json}: at sentence level, or with {@code --phrases} at phrase level inside the sentence links.
 */
public class Main {

    private static final String USAGE = """
            Usage: java -jar link.jar <dataDir> <bookId> [segmentId] [--phrases] [--dry-run]
              segmentId  only the chunks of that segment (from audio_index.json); default: all chunks
              --phrases  phrase level: look inside the sentence links already in links.json
              --dry-run  only split into sentences (or, with --phrases, count what would be sent);
                         no model calls, nothing written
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
        boolean phrases = false;
        List<String> positional = new ArrayList<>();
        for (String arg : args) {
            if (arg.equals("--dry-run")) {
                dryRun = true;
            } else if (arg.equals("--phrases")) {
                phrases = true;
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

        if (phrases) {
            runPhrases(baseDir, bookId, chunksFile, chunks, ruById, enById, dryRun);
            return;
        }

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
        LinksFile.merge(baseDir.resolve("links.json"), LinkBuilder.LEVEL_SENTENCE, bookId, chunkOrder, processed, newLinks);
        System.err.println();
        System.err.print(CoverageReport.format(results));
        System.err.println("Wrote " + baseDir.resolve("links.json"));
    }

    /** Phrase level: asks about the sentence links of each chunk and adds the phrase links. */
    private static void runPhrases(Path baseDir, String bookId, Inputs.ChunksFile chunksFile,
                                   List<Inputs.ChunkEntry> chunks, Map<String, Inputs.RuParagraph> ruById,
                                   Map<String, Inputs.EnParagraph> enById, boolean dryRun) throws Exception {
        Path linksPath = baseDir.resolve("links.json");
        LinksFile existing = read(linksPath, LinksFile.class);
        Map<String, List<Link>> sentenceLinks = new HashMap<>();
        for (Link link : existing.links()) {
            if (LinkBuilder.LEVEL_SENTENCE.equals(link.level())) {
                sentenceLinks.computeIfAbsent(link.chunk(), k -> new ArrayList<>()).add(link);
            }
        }

        LlmClient llm = null;
        if (!dryRun) {
            String apiKey = System.getenv("ANTHROPIC_API_KEY");
            if (apiKey == null || apiKey.isBlank()) {
                throw new IllegalStateException("Environment variable ANTHROPIC_API_KEY must be set.");
            }
            llm = new AnthropicClient(apiKey);
        }
        PhraseLinker linker = new PhraseLinker(llm, ruById, enById);

        List<PhraseLinker.Result> results = new ArrayList<>();
        List<Link> newLinks = new ArrayList<>();
        Set<String> processed = new HashSet<>();
        int n = 0;
        for (Inputs.ChunkEntry chunk : chunks) {
            n++;
            List<Link> links = sentenceLinks.get(chunk.id());
            if (links == null) {
                System.err.printf("[%d/%d] %s: no sentence links, skipped%n", n, chunks.size(), chunk.id());
                continue;
            }
            if (dryRun) {
                List<PhraseUnit> units = linker.units(links);
                System.out.printf("%s: %d sentence links, %d long enough, %d batches%n", chunk.id(), links.size(),
                        units.size(), PhraseLinker.batches(units).size());
                continue;
            }
            PhraseLinker.Result result = linker.link(chunk.id(), links);
            System.err.printf("[%d/%d] %s: %d sentence links looked into -> %d phrases%s%n", n, chunks.size(), chunk.id(),
                    result.units(), result.links().size(), result.failedBatches() > 0 ? " (SOME BATCHES FAILED)" : "");
            results.add(result);
            // A chunk with a failed batch keeps its old phrase links; the others are replaced.
            if (result.failedBatches() == 0) {
                newLinks.addAll(result.links());
                processed.add(chunk.id());
            }
        }
        if (dryRun) {
            return;
        }

        List<String> chunkOrder = new ArrayList<>();
        for (Inputs.ChunkEntry c : chunksFile.chunks()) {
            chunkOrder.add(c.id());
        }
        LinksFile.merge(linksPath, PhraseResolver.LEVEL_PHRASE, bookId, chunkOrder, processed, newLinks);
        System.err.println();
        System.err.print(PhraseReport.format(results));
        System.err.println("Wrote " + linksPath);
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
