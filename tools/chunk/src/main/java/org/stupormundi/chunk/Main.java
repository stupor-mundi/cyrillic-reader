package org.stupormundi.chunk;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Command line entry point: aligns {@code ru.json} and {@code en.json} into {@code chunks.json}. */
public class Main {

    private static final String USAGE = """
            Usage: java -jar chunk.jar <dataDir> <bookId> [--chapter <N|sNNN>] [--dry-run]

              --chapter  chunk only chapter N (entry N of en_chapters.json, the same as segment sNNN) and
                         merge the result into chunks.json; the other chapters' chunks are kept
              --dry-run  with --chapter: print the ranges that would be used and stop (no API call)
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
        if (args.length < 2) {
            System.err.println("Error: expected at least 2 arguments, got " + args.length);
            System.err.println(USAGE);
            System.exit(1);
        }

        String dataDir = args[0];
        String bookId = args[1];
        String chapterArg = null;
        boolean dryRun = false;
        for (int i = 2; i < args.length; i++) {
            switch (args[i]) {
                case "--chapter" -> {
                    if (i + 1 >= args.length) {
                        throw new IllegalArgumentException("--chapter needs a value.\n" + USAGE);
                    }
                    chapterArg = args[++i];
                }
                case "--dry-run" -> dryRun = true;
                default -> throw new IllegalArgumentException("Unknown argument: " + args[i] + "\n" + USAGE);
            }
        }
        if (dryRun && chapterArg == null) {
            throw new IllegalArgumentException("--dry-run needs --chapter.\n" + USAGE);
        }

        Path baseDir = Path.of(dataDir, bookId);
        Path ruPath = baseDir.resolve("ru.json");
        Path enPath = baseDir.resolve("en.json");
        Path outPath = baseDir.resolve("chunks.json");

        if (!Files.exists(ruPath)) {
            throw new IllegalArgumentException("ru.json not found: " + ruPath);
        }
        if (!Files.exists(enPath)) {
            throw new IllegalArgumentException("en.json not found: " + enPath);
        }

        RuBook ruBook = Json.MAPPER.readValue(ruPath.toFile(), RuBook.class);
        EnBook enBook = Json.MAPPER.readValue(enPath.toFile(), EnBook.class);

        if (!"ru".equalsIgnoreCase(ruBook.lang)) {
            System.err.println("Warning: ru.json lang is '" + ruBook.lang + "', expected 'ru'. Continuing.");
        }
        if (!"en".equalsIgnoreCase(enBook.lang)) {
            System.err.println("Warning: en.json lang is '" + enBook.lang + "', expected 'en'. Continuing.");
        }

        ChunkRange range = null;
        List<Chunk> existing = List.of();
        if (chapterArg != null) {
            Path chaptersPath = baseDir.resolve("en_chapters.json");
            if (!Files.exists(chaptersPath)) {
                throw new IllegalArgumentException("en_chapters.json not found (run chapmap first): " + chaptersPath);
            }
            if (Files.exists(outPath)) {
                List<Chunk> read = Json.MAPPER.readValue(outPath.toFile(), ChunksFile.class).chunks;
                existing = read == null ? List.of() : read;
            }
            int chapter = ChapterSelection.parseChapterNumber(chapterArg);
            range = ChapterSelection.select(chapter, ruBook, enBook, Json.MAPPER.readTree(chaptersPath.toFile()), existing);
            System.err.printf("Chapter %d: ru %s..%s (%d paragraphs), en from %s up to index %d, first chunk %s, "
                            + "%d English paragraphs excluded (used by other chapters)%n",
                    chapter,
                    ruBook.paragraphs.get(range.ruFrom()).id,
                    ruBook.paragraphs.get(range.ruTo()).id,
                    range.ruTo() - range.ruFrom() + 1,
                    enBook.paragraphs.get(range.enFrom()).id,
                    range.enLimit(),
                    ChunkIds.format(range.firstChunkNumber()),
                    range.enExcluded().size());
            if (dryRun) {
                return;
            }
        }

        String apiKey = System.getenv("ANTHROPIC_API_KEY");
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException("Environment variable ANTHROPIC_API_KEY must be set.");
        }

        ChunkAligner aligner = new ChunkAligner(new AnthropicClient(apiKey));
        List<Chunk> chunks;
        if (range == null) {
            chunks = aligner.align(ruBook, enBook);
        } else {
            chunks = ChunkMerge.merge(existing, aligner.align(ruBook, enBook, range), ruBook, range);
        }

        Map<String, Object> output = new LinkedHashMap<>();
        output.put("bookId", bookId);
        output.put("chunks", chunks);

        if (outPath.getParent() != null) {
            Files.createDirectories(outPath.getParent());
        }
        ObjectMapper prettyMapper = Json.MAPPER.copy().enable(SerializationFeature.INDENT_OUTPUT);
        prettyMapper.writeValue(outPath.toFile(), output);
    }
}
