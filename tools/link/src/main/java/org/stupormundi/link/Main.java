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
 * {@code links.json}: at sentence level, or with {@code --phrases} at phrase level inside the sentence links, with {@code --words} at word level inside the phrase links.
 */
public class Main {

    private static final String USAGE = """
            Usage: java -jar link.jar <dataDir> <bookId> [segmentId] [--phrases | --words] [--dry-run]
                   java -jar link.jar <dataDir> <bookId> --status
              segmentId  only the chunks of that segment (from audio_index.json); default: all chunks
              --phrases  phrase level: look inside the sentence links already in links.json
              --words    word level: look inside the phrase links already in links.json
              --status   what is done per segment and level, and what looks wrong; reads only, no model calls
              --dry-run  only split into sentences (or, with --phrases/--words, count what would be sent);
                         no model calls, nothing written
            """;

    public static void main(String[] args) {
        try {
            run(args);
        } catch (Exception e) {
            System.err.println("Fatal error: " + e.getMessage());
            e.printStackTrace(System.err);
            printUsage();
            System.exit(1);
        }
        printUsage();
    }

    private static void printUsage() {
        String usage = AnthropicClient.usageSummary();
        if (usage != null) {
            System.err.println(usage);
        }
    }

    private static void run(String[] args) throws Exception {
        boolean dryRun = false;
        boolean phrases = false;
        boolean words = false;
        boolean status = false;
        List<String> positional = new ArrayList<>();
        for (String arg : args) {
            if (arg.equals("--dry-run")) {
                dryRun = true;
            } else if (arg.equals("--phrases")) {
                phrases = true;
            } else if (arg.equals("--words")) {
                words = true;
            } else if (arg.equals("--status")) {
                status = true;
            } else {
                positional.add(arg);
            }
        }
        if (phrases && words) {
            System.err.println("Error: --phrases and --words are separate runs.");
            System.err.println(USAGE);
            System.exit(1);
        }
        if (status && (phrases || words || dryRun || positional.size() != 2)) {
            System.err.println("Error: --status takes only <dataDir> <bookId>.");
            System.err.println(USAGE);
            System.exit(1);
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

        if (status) {
            printStatus(baseDir, bookId, ruBook, enBook, chunksFile);
            return;
        }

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

        if (phrases || words) {
            LlmClient llm = null;
            if (!dryRun) {
                llm = new AnthropicClient(apiKey());
            }
            LevelLinker<?> linker = phrases ? new PhraseLinker(llm, ruById, enById) : new WordLinker(llm, ruById, enById);
            runLevel(baseDir, bookId, chunksFile, chunks, linker, dryRun);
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

        ChunkLinker linker = new ChunkLinker(new SentenceAligner(new AnthropicClient(apiKey())), ruById, enById);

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

    private static void printStatus(Path baseDir, String bookId, Inputs.RuBook ruBook, Inputs.EnBook enBook,
                                    Inputs.ChunksFile chunksFile) throws Exception {
        Path indexPath = baseDir.resolve("audio_index.json");
        Inputs.AudioIndex index = Files.exists(indexPath) ? read(indexPath, Inputs.AudioIndex.class) : null;
        Set<String> cues = new HashSet<>();
        Path cueDir = baseDir.resolve("cues");
        if (Files.isDirectory(cueDir)) {
            try (var files = Files.list(cueDir)) {
                files.map(f -> f.getFileName().toString()).filter(n -> n.endsWith(".json"))
                        .forEach(n -> cues.add(n.substring(0, n.length() - ".json".length())));
            }
        }
        Path linksPath = baseDir.resolve("links.json");
        LinksFile links = Files.exists(linksPath) ? read(linksPath, LinksFile.class) : null;
        System.out.print(StatusReport.format(bookId, ruBook, enBook, chunksFile, index, cues, links));
    }

    private static String apiKey() {
        String apiKey = System.getenv("ANTHROPIC_API_KEY");
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException("Environment variable ANTHROPIC_API_KEY must be set.");
        }
        return apiKey;
    }

    /** A finer level (phrases, words): asks about the parent links of each chunk and adds the links found. */
    private static void runLevel(Path baseDir, String bookId, Inputs.ChunksFile chunksFile,
                                 List<Inputs.ChunkEntry> chunks, LevelLinker<?> linker, boolean dryRun)
            throws Exception {
        Path linksPath = baseDir.resolve("links.json");
        LinksFile existing = read(linksPath, LinksFile.class);
        Map<String, List<Link>> parentLinks = new HashMap<>();
        for (Link link : existing.links()) {
            if (linker.parentLevel().equals(link.level())) {
                parentLinks.computeIfAbsent(link.chunk(), k -> new ArrayList<>()).add(link);
            }
        }

        List<LevelLinker.Result> results = new ArrayList<>();
        List<Link> newLinks = new ArrayList<>();
        Set<String> processed = new HashSet<>();
        int totalUnits = 0;
        int totalBatches = 0;
        int n = 0;
        for (Inputs.ChunkEntry chunk : chunks) {
            n++;
            List<Link> links = parentLinks.get(chunk.id());
            if (links == null) {
                System.err.printf("[%d/%d] %s: no %s links, skipped%n", n, chunks.size(), chunk.id(), linker.parentLevel());
                continue;
            }
            if (dryRun) {
                List<PhraseUnit> units = linker.units(links);
                int batches = linker.batchesOf(units).size();
                totalUnits += units.size();
                totalBatches += batches;
                System.out.printf("%s: %d %s links, %d worth looking into, %d batches%n", chunk.id(), links.size(),
                        linker.parentLevel(), units.size(), batches);
                continue;
            }
            LevelLinker.Result result = linker.link(chunk.id(), links);
            System.err.printf("[%d/%d] %s: %d %s links looked into -> %d %s links%s%n", n, chunks.size(), chunk.id(),
                    result.units(), linker.parentLevel(), result.links().size(), linker.level(),
                    result.failedBatches() > 0 ? " (SOME BATCHES FAILED)" : "");
            results.add(result);
            // A chunk with a failed batch keeps its old links of this level; the others are replaced.
            if (result.failedBatches() == 0) {
                newLinks.addAll(result.links());
                processed.add(chunk.id());
            }
        }
        if (dryRun) {
            System.out.printf("Total: %d %s links to look into, %d batches (model calls)%n", totalUnits,
                    linker.parentLevel(), totalBatches);
            return;
        }

        List<String> chunkOrder = new ArrayList<>();
        for (Inputs.ChunkEntry c : chunksFile.chunks()) {
            chunkOrder.add(c.id());
        }
        LinksFile.merge(linksPath, linker.level(), bookId, chunkOrder, processed, newLinks);
        System.err.println();
        System.err.print(PhraseReport.format(results, linker.parentLevel(), linker.level()));
        System.err.println("Wrote " + linksPath);
    }

    /** The chunks that contain at least one paragraph of the segment. */
    static List<Inputs.ChunkEntry> chunksOfSegment(Inputs.AudioIndex index, String segmentId,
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
