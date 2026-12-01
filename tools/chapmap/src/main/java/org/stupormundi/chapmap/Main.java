package org.stupormundi.chapmap;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

/**
 * Command line entry point: finds where each Russian chapter starts in the English text and writes
 * {@code en_chapters.json}.
 */
public class Main {

    /** A start is flagged for review below this score, or below this margin over other places. */
    static final double REVIEW_SCORE = 0.5;
    static final double REVIEW_MARGIN = 0.05;
    /** ... or below this paragraph fit (see {@link ChapterMatcher.Match}). */
    static final double REVIEW_FIT = -0.4;

    public static void main(String[] args) {
        String level = "chapter";
        double ratio = 0;
        if (args.length < 2 || (args.length - 2) % 2 != 0) {
            usage();
        }
        for (int i = 2; i < args.length; i += 2) {
            switch (args[i]) {
                case "--level" -> level = args[i + 1];
                case "--ratio" -> ratio = Double.parseDouble(args[i + 1]);
                default -> usage();
            }
        }

        String bookId = args[1];
        Path baseDir = Paths.get(args[0], bookId);
        try {
            List<Para> ru = Para.read(baseDir.resolve("ru.json"), "cyr");
            List<Para> en = Para.read(baseDir.resolve("en.json"), "text");
            ChapterMatcher.Result result = ChapterMatcher.match(ru, en, level, ratio);
            Path out = baseDir.resolve("en_chapters.json");
            write(bookId, level, ru, en, result, out);
            summarize(result, out);
        } catch (NoSuchFileException e) {
            System.err.println("File not found: " + e.getFile());
            System.exit(1);
        } catch (IOException e) {
            System.err.println("I/O error: " + e.getMessage());
            System.exit(1);
        } catch (IllegalStateException e) {
            System.err.println("Error: " + e.getMessage());
            System.exit(1);
        }
    }

    private static void usage() {
        System.err.println("Usage: java -jar chapmap.jar <dataDir> <bookId> [--level <headingLevel>] [--ratio <enPerRu>]");
        System.exit(1);
    }

    static void write(String bookId, String level, List<Para> ru, List<Para> en, ChapterMatcher.Result result,
            Path out) throws IOException {
        ObjectMapper mapper = new ObjectMapper();
        ObjectNode root = mapper.createObjectNode();
        root.put("bookId", bookId);
        root.put("level", level);
        root.put("ratio", Math.round(result.ratio() * 1000) / 1000.0);
        ArrayNode chapters = root.putArray("chapters");
        for (ChapterMatcher.Match m : result.matches()) {
            ObjectNode node = chapters.addObject();
            node.put("ruTitle", ru.get(m.ruIndex()).text());
            node.put("ruStart", ru.get(m.ruIndex()).id());
            if (!m.found()) {
                node.putNull("enStart");
                node.put("review", true);
                continue;
            }
            node.put("enStart", en.get(m.enIndex()).id());
            node.put("score", Math.round(m.score() * 1000) / 1000.0);
            node.put("margin", Math.round(m.margin() * 1000) / 1000.0);
            if (!Double.isNaN(m.fit())) {
                node.put("fit", Math.round(m.fit() * 1000) / 1000.0);
            }
            node.put("snappedToHeading", m.snapped());
            node.put("review", needsReview(m));
            int heading = m.enIndex();
            while (heading >= 0 && !en.get(heading).isHeading()) {
                heading--;
            }
            if (heading >= 0) {
                node.put("enHeading", en.get(heading).text());
                node.put("paragraphsIntoEnHeading", m.enIndex() - heading);
            }
        }
        mapper.writerWithDefaultPrettyPrinter().writeValue(out.toFile(), root);
    }

    static boolean needsReview(ChapterMatcher.Match m) {
        return !m.found() || m.score() < REVIEW_SCORE || m.margin() < REVIEW_MARGIN
                || (!Double.isNaN(m.fit()) && m.fit() < REVIEW_FIT);
    }

    private static void summarize(ChapterMatcher.Result result, Path out) {
        long found = result.matches().stream().filter(ChapterMatcher.Match::found).count();
        long review = result.matches().stream().filter(m -> m.found() && needsReview(m)).count();
        System.out.println("Chapters: " + result.matches().size() + ", found in the English: " + found
                + ", of those flagged for review: " + review + ", length ratio en/ru: "
                + Math.round(result.ratio() * 1000) / 1000.0);
        System.out.println("Wrote " + out);
    }
}
