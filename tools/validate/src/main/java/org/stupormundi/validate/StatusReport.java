package org.stupormundi.validate;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Where a book stands in the pipeline and what can be run next: the order of the tools made visible. Reads only; it
 * looks at which files exist and at what they cover, and does not check them (that is {@link BookValidator}).
 *
 * <p>The order itself is the small table in this class. Book stages are done once per book; the per-chapter columns
 * are done per audio segment (a segment is a chapter), in any order of chapters:
 * <pre>
 *   textprep (ru.txt, en.txt)       -> ru.json, en.json
 *   segment (ru.json, audio/*.mp3)  -> audio_index.json                     only for audio
 *   chapmap (ru.json, en.json)      -> en_chapters.json                     only for chunk --chapter
 *   chunk   (ru.json, en.json)      -> chunks.json     per chapter or whole book
 *   words   (the segment's audio)   -> words/sNNN.json (transcribe)         per segment
 *   cues    (words, ru.json)        -> cues/sNNN.json  (align)              per segment
 *   sentence (chunks)               -> links.json level 1 (link)            per segment, needs no audio
 *   phrase  (sentence links)        -> level 2 (link --phrases)
 *   word    (phrase links)          -> level 3 (link --words)
 * </pre>
 */
final class StatusReport {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    enum State {
        /** Done. */
        DONE,
        /** Some of it is done. */
        PART,
        /** Not done, and can be run now. */
        TODO,
        /** Not done, and something it needs is not there yet. */
        WAITS,
        /** Links of this level exist for some chunks (whether all that could have them do is for `link --status`). */
        STARTED,
        /** Nothing to do here. */
        NONE
    }

    /** `detail` is what a part is done of, or what a waiting step waits for. */
    record Cell(State state, String detail) {
        String text() {
            return switch (state) {
                case DONE -> "done";
                case PART -> detail + " part";
                case TODO -> "todo";
                case WAITS -> "waits: " + detail;
                case STARTED -> "started";
                case NONE -> "-";
            };
        }

        static Cell of(State state) {
            return new Cell(state, "");
        }

        static Cell waits(String waitsFor) {
            return new Cell(State.WAITS, waitsFor);
        }
    }

    /** One line of the per-chapter table: the cells follow {@link #COLUMNS}. */
    record Row(String name, List<Cell> cells) {
        String key() {
            return cells.stream().map(Cell::text).reduce("", (a, b) -> a + "|" + b);
        }
    }

    /** The per-chapter steps and the command that runs each. */
    static final List<String> COLUMNS = List.of("chunk", "words", "cues", "sentence", "phrase", "word");
    private static final List<String> COMMANDS = List.of("chunk --chapter N", "transcribe", "align", "link",
        "link --phrases", "link --words");

    private record Segment(String id, String audioFile, String start, String end) {}

    private final Path bookDir;
    private final List<String> problems = new ArrayList<>();

    private StatusReport(Path bookDir) {
        this.bookDir = bookDir;
    }

    static String format(Path bookDir, String bookId) {
        if (!Files.isDirectory(bookDir)) {
            return "Book " + bookId + ": the folder " + bookDir + " does not exist.\n";
        }
        return new StatusReport(bookDir).report(bookId);
    }

    // ---- reading ----

    private boolean exists(String name) {
        return Files.isRegularFile(bookDir.resolve(name));
    }

    private JsonNode json(String name) {
        Path file = bookDir.resolve(name);
        if (!Files.isRegularFile(file)) {
            return null;
        }
        try {
            return MAPPER.readTree(file.toFile());
        } catch (IOException e) {
            problems.add(name + ": cannot be read as JSON (run validate)");
            return null;
        }
    }

    private boolean hasMp3() {
        Path audio = bookDir.resolve("audio");
        if (!Files.isDirectory(audio)) {
            return false;
        }
        try (Stream<Path> files = Files.list(audio)) {
            return files.anyMatch(f -> f.getFileName().toString().toLowerCase().endsWith(".mp3"));
        } catch (IOException e) {
            return false;
        }
    }

    private static List<String> idsOf(JsonNode array, String field) {
        List<String> ids = new ArrayList<>();
        if (array != null && array.isArray()) {
            for (JsonNode item : array) {
                if (item.path(field).isTextual()) {
                    ids.add(item.path(field).asText());
                }
            }
        }
        return ids;
    }

    private static List<String> strings(JsonNode array) {
        List<String> values = new ArrayList<>();
        if (array != null && array.isArray()) {
            array.forEach(v -> values.add(v.asText()));
        }
        return values;
    }

    // ---- the report ----

    private String report(String bookId) {
        StringBuilder out = new StringBuilder("Book " + bookId + " (" + bookDir + ")\n\n");

        boolean ru = exists("ru.json");
        boolean en = exists("en.json");
        out.append("Book steps (each once per book)\n");
        bookStep(out, "textprep", ru && en ? Cell.of(State.DONE)
            : (exists("ru.txt") || exists("ru.src.json")) && (exists("en.txt") || exists("en.src.json")) ? Cell.of(State.TODO)
            : Cell.waits("ru.txt and en.txt"), "ru.json, en.json", "first step");
        bookStep(out, "segment", exists("audio_index.json") ? Cell.of(State.DONE)
            : ru && hasMp3() ? Cell.of(State.TODO)
            : Cell.waits(join(!ru ? "ru.json" : null, !hasMp3() ? "audio/*.mp3" : null)), "audio_index.json",
            "only for audio");
        bookStep(out, "chapmap", exists("en_chapters.json") ? Cell.of(State.DONE)
            : ru && en ? Cell.of(State.TODO)
            : Cell.waits(join(!ru ? "ru.json" : null, !en ? "en.json" : null)), "en_chapters.json",
            "only for chunk --chapter");

        out.append('\n');
        if (!ru) {
            out.append("Per chapter: nothing yet, ru.json is missing.\n");
            return out.append(problemLines()).toString();
        }
        List<Row> rows = rows(en);
        out.append("Per chapter (an audio segment is a chapter; chapters can be done in any order)\n");
        out.append(table(rows));
        out.append(runnable(rows));
        out.append("\nphrase and word only say whether links exist; `link --status` says which chunks are long enough\n");
        out.append("to have them. Run `validate <dataDir> <bookId>` (without --status) to check the files themselves.\n");
        return out.append(problemLines()).toString();
    }

    private static String join(String a, String b) {
        return a == null ? (b == null ? "" : b) : b == null ? a : a + ", " + b;
    }

    private static void bookStep(StringBuilder out, String name, Cell cell, String files, String role) {
        out.append(String.format("  %-9s %-22s %-18s (%s)%n", name, cell.text(), files, role));
    }

    private String problemLines() {
        if (problems.isEmpty()) {
            return "";
        }
        StringBuilder out = new StringBuilder("\nCheck:\n");
        problems.forEach(p -> out.append("  ").append(p).append('\n'));
        return out.toString();
    }

    // ---- per chapter ----

    private List<Row> rows(boolean en) {
        JsonNode ruJson = json("ru.json");
        List<String> ruIds = idsOf(ruJson == null ? null : ruJson.path("paragraphs"), "id");
        Map<String, Integer> ruPos = new HashMap<>();
        for (int i = 0; i < ruIds.size(); i++) {
            ruPos.put(ruIds.get(i), i);
        }

        // chunks: which chunk holds each Russian paragraph, and which chunks have both texts
        Map<String, String> chunkOfRu = new HashMap<>();
        Set<String> linkable = new HashSet<>();
        JsonNode chunksJson = json("chunks.json");
        if (chunksJson != null) {
            for (JsonNode chunk : chunksJson.path("chunks")) {
                String id = chunk.path("id").asText();
                List<String> chunkRu = strings(chunk.path("ru"));
                chunkRu.forEach(p -> chunkOfRu.put(p, id));
                if (!chunkRu.isEmpty() && !strings(chunk.path("en")).isEmpty()) {
                    linkable.add(id);
                }
            }
        }

        // links: the levels each chunk has
        Map<String, Set<String>> levels = new HashMap<>();
        JsonNode linksJson = json("links.json");
        if (linksJson != null) {
            for (JsonNode link : linksJson.path("links")) {
                levels.computeIfAbsent(link.path("chunk").asText(), k -> new HashSet<>()).add(link.path("level").asText());
            }
        }

        List<Segment> segments = new ArrayList<>();
        JsonNode index = json("audio_index.json");
        if (index != null) {
            for (JsonNode s : index.path("segments")) {
                segments.add(new Segment(s.path("id").asText(), s.path("audioFile").asText(),
                    s.path("startParagraph").asText(), s.path("endParagraph").asText()));
            }
        }

        List<Row> rows = new ArrayList<>();
        if (segments.isEmpty()) {
            if (!ruIds.isEmpty()) {
                rows.add(row("book", null, 0, ruIds.size() - 1, ruIds, en, chunkOfRu, linkable, levels));
            }
            return rows;
        }
        for (Segment s : segments) {
            Integer from = ruPos.get(s.start());
            Integer to = ruPos.get(s.end());
            if (from == null || to == null || from > to) {
                problems.add(s.id() + ": its paragraphs are not in ru.json in order (run validate)");
                continue;
            }
            rows.add(row(s.id(), s, from, to, ruIds, en, chunkOfRu, linkable, levels));
        }
        return rows;
    }

    private Row row(String name, Segment segment, int from, int to, List<String> ruIds, boolean en,
                    Map<String, String> chunkOfRu, Set<String> linkable, Map<String, Set<String>> levels) {
        Set<String> chunks = new LinkedHashSet<>();
        int covered = 0;
        for (int i = from; i <= to; i++) {
            String chunk = chunkOfRu.get(ruIds.get(i));
            if (chunk != null) {
                covered++;
                chunks.add(chunk);
            }
        }
        int total = to - from + 1;

        Cell chunkCell = !en ? Cell.waits("en.json")
            : covered == total ? Cell.of(State.DONE)
            : covered == 0 ? Cell.of(State.TODO)
            : new Cell(State.PART, covered + "/" + total + " paragraphs");

        Cell words;
        Cell cues;
        if (segment == null) {
            words = Cell.waits("segment");
            cues = Cell.waits("segment");
        } else {
            words = exists("words/" + segment.id() + ".json") ? Cell.of(State.DONE)
                : Files.isRegularFile(bookDir.resolve(segment.audioFile())) ? Cell.of(State.TODO)
                : Cell.waits("audio file");
            cues = exists("cues/" + segment.id() + ".json") ? Cell.of(State.DONE)
                : words.state() == State.DONE ? Cell.of(State.TODO)
                : Cell.waits("words");
        }

        List<String> linkableChunks = chunks.stream().filter(linkable::contains).toList();
        Cell sentence;
        if (chunks.isEmpty()) {
            sentence = Cell.waits("chunk");
        } else if (linkableChunks.isEmpty()) {
            sentence = Cell.of(State.NONE);
        } else {
            long done = linkableChunks.stream().filter(c -> has(levels, c, "sentence")).count();
            sentence = done == linkableChunks.size() ? Cell.of(State.DONE)
                : done == 0 ? Cell.of(State.TODO)
                : new Cell(State.PART, done + "/" + linkableChunks.size() + " chunks");
        }
        Cell phrase = deeper(chunks, levels, sentence, "sentence", "phrase");
        Cell word = deeper(chunks, levels, phrase, "phrase", "word");
        return new Row(name, List.of(chunkCell, words, cues, sentence, phrase, word));
    }

    /** Phrase and word links: they need the level above, and are started when any chunk has them. */
    private static Cell deeper(Set<String> chunks, Map<String, Set<String>> levels, Cell above, String parent,
                               String level) {
        if (above.state() == State.NONE) {
            return Cell.of(State.NONE);
        }
        if (above.state() == State.WAITS || chunks.stream().noneMatch(c -> has(levels, c, parent))) {
            return Cell.waits(above.state() == State.WAITS ? above.detail() : parent);
        }
        return chunks.stream().anyMatch(c -> has(levels, c, level)) ? Cell.of(State.STARTED) : Cell.of(State.TODO);
    }

    private static boolean has(Map<String, Set<String>> levels, String chunk, String level) {
        return levels.getOrDefault(chunk, Set.of()).contains(level);
    }

    // ---- output ----

    /** Neighbouring rows that say the same are written as one line, `s002-s014`. */
    static List<Row> collapse(List<Row> rows) {
        List<Row> out = new ArrayList<>();
        int i = 0;
        while (i < rows.size()) {
            int j = i;
            while (j + 1 < rows.size() && rows.get(j + 1).key().equals(rows.get(i).key())) {
                j++;
            }
            out.add(new Row(j == i ? rows.get(i).name() : rows.get(i).name() + "-" + rows.get(j).name(), rows.get(i).cells()));
            i = j + 1;
        }
        return out;
    }

    private static String table(List<Row> rows) {
        List<Row> lines = collapse(rows);
        int[] width = new int[COLUMNS.size() + 1];
        width[0] = lines.stream().mapToInt(r -> r.name().length()).max().orElse(0);
        width[0] = Math.max(width[0], "chapter".length());
        for (int c = 0; c < COLUMNS.size(); c++) {
            int w = COLUMNS.get(c).length();
            for (Row r : lines) {
                w = Math.max(w, r.cells().get(c).text().length());
            }
            width[c + 1] = w;
        }
        StringBuilder out = new StringBuilder();
        StringBuilder head = new StringBuilder(String.format("  %-" + width[0] + "s", "chapter"));
        for (int c = 0; c < COLUMNS.size(); c++) {
            head.append(String.format("  %-" + width[c + 1] + "s", COLUMNS.get(c)));
        }
        out.append(head.toString().stripTrailing()).append('\n');
        for (Row r : lines) {
            StringBuilder line = new StringBuilder(String.format("  %-" + width[0] + "s", r.name()));
            for (int c = 0; c < COLUMNS.size(); c++) {
                line.append(String.format("  %-" + width[c + 1] + "s", r.cells().get(c).text()));
            }
            out.append(line.toString().stripTrailing()).append('\n');
        }
        return out.toString();
    }

    /** For each step, the chapters it can be run for now. */
    private static String runnable(List<Row> rows) {
        List<Row> lines = collapse(rows);
        Map<String, List<String>> now = new LinkedHashMap<>();
        for (int c = 0; c < COLUMNS.size(); c++) {
            List<String> names = new ArrayList<>();
            for (Row r : lines) {
                if (r.cells().get(c).state() == State.TODO) {
                    names.add(r.name());
                }
            }
            if (!names.isEmpty()) {
                now.put(COLUMNS.get(c) + " (" + COMMANDS.get(c) + ")", names);
            }
        }
        StringBuilder out = new StringBuilder("\nCan be run now\n");
        if (now.isEmpty()) {
            return out.append("  nothing\n").toString();
        }
        now.forEach((step, names) -> out.append("  ").append(step).append(": ").append(String.join(", ", names)).append('\n'));
        return out.toString();
    }
}
