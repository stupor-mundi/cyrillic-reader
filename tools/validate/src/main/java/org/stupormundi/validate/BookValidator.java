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
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Checks one book folder (`<dataDir>/<bookId>/`): every file against its JSON Schema, then the things a schema cannot
 * say, such as "every paragraph a chunk names exists", "a link's word range lies inside its paragraph" and "a cue file
 * has one start time per word of its paragraph". Reads only; never changes a file.
 */
final class BookValidator {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** What the web page counts as whitespace (JavaScript's `\s`), which is wider than Java's. */
    private static final Pattern JS_WHITESPACE =
        Pattern.compile("[\\s\\u00a0\\u1680\\u2000-\\u200a\\u2028\\u2029\\u202f\\u205f\\u3000\\ufeff]+");

    private record Segment(String id, String audioFile, String start, String content, String end) {}

    private final Path bookDir;
    private final String bookId;
    private final Findings findings = new Findings();

    /** Paragraph id to its position in the file, and to its number of whitespace-separated words. */
    private final Map<String, Integer> ruIndex = new LinkedHashMap<>();
    private final Map<String, Integer> enIndex = new LinkedHashMap<>();
    private final Map<String, Integer> ruWords = new HashMap<>();
    private final Map<String, Integer> enWords = new HashMap<>();

    private final Map<String, Set<String>> chunkRu = new HashMap<>();
    private final Map<String, Set<String>> chunkEn = new HashMap<>();
    private final List<Segment> segments = new ArrayList<>();

    /** Whether a file passed its schema; checks that depend on it are skipped otherwise (they would only add noise). */
    private boolean ruOk;
    private boolean enOk;
    private boolean chunksOk;

    private BookValidator(Path bookDir, String bookId) {
        this.bookDir = bookDir;
        this.bookId = bookId;
    }

    static Findings validate(Path bookDir, String bookId) {
        BookValidator validator = new BookValidator(bookDir, bookId);
        validator.run();
        return validator.findings;
    }

    private void run() {
        if (!Files.isDirectory(bookDir)) {
            findings.error("file", bookDir.toString(), "the book folder does not exist");
            return;
        }
        JsonNode ru = read("ru.json", true);
        JsonNode en = read("en.json", true);
        JsonNode chunks = read("chunks.json", true);
        JsonNode audioIndex = read("audio_index.json", false);
        JsonNode links = read("links.json", false);

        ruOk = ru != null && Schemas.check("ru", "ru.json", ru, findings);
        enOk = en != null && Schemas.check("en", "en.json", en, findings);
        chunksOk = chunks != null && Schemas.check("chunks", "chunks.json", chunks, findings);
        if (ruOk) {
            paragraphs("ru.json", ru, "ru-", "cyr", ruIndex, ruWords);
        }
        if (enOk) {
            paragraphs("en.json", en, "en-", "text", enIndex, enWords);
        }
        if (chunksOk && ruOk && enOk) {
            chunks(chunks);
        }
        if (audioIndex != null && Schemas.check("audio_index", "audio_index.json", audioIndex, findings)) {
            audioIndex(audioIndex);
        }
        if (links != null && Schemas.check("links", "links.json", links, findings) && ruOk && enOk && chunksOk) {
            links(links);
        }
        cueFiles();

        // The two files that are written by hand. Absent is normal, so it is not even a note.
        JsonNode audioConfig = readIfThere("audio.json");
        if (audioConfig != null && Schemas.check("audio", "audio.json", audioConfig, findings)) {
            audioConfig(audioConfig);
        }
        JsonNode alignConfig = readIfThere("align.json");
        if (alignConfig != null) {
            Schemas.check("align", "align.json", alignConfig, findings);
        }
    }

    // ---- reading ----

    private JsonNode readIfThere(String name) {
        return Files.isRegularFile(bookDir.resolve(name)) ? read(name, false) : null;
    }

    private JsonNode read(String name, boolean required) {
        Path file = bookDir.resolve(name);
        if (!Files.isRegularFile(file)) {
            if (required) {
                findings.error("file", name, "missing (the book cannot be read without it)");
            } else {
                findings.note("file", name, "not there (optional)");
            }
            return null;
        }
        try {
            return MAPPER.readTree(file.toFile());
        } catch (IOException e) {
            findings.error("file", name, "cannot be read as JSON: " + e.getMessage());
            return null;
        }
    }

    private void sameBook(String where, JsonNode document) {
        String declared = document.path("bookId").asText("");
        if (!declared.equals(bookId)) {
            findings.error("bookId", where, "bookId is \"" + declared + "\" but the book folder is \"" + bookId + "\"");
        }
    }

    // ---- ru.json and en.json ----

    private void paragraphs(String where, JsonNode document, String prefix, String textField,
                            Map<String, Integer> index, Map<String, Integer> words) {
        long previous = -1;
        int position = 0;
        for (JsonNode paragraph : document.path("paragraphs")) {
            String id = paragraph.path("id").asText();
            if (index.putIfAbsent(id, position) != null) {
                findings.error("duplicate id", where, "paragraph id " + id + " is used more than once");
            }
            long number = Long.parseLong(id.substring(prefix.length()));
            if (number <= previous) {
                findings.error("paragraph order", where, id + " does not come after the paragraph before it");
            }
            previous = number;

            String text = paragraph.path(textField).asText();
            int count = countWords(text);
            words.put(id, count);
            int webCount = countWordsLikeTheWebPage(text);
            if (count != webCount) {
                findings.warning("whitespace", where, id + " has " + count + " words for the tools (ASCII whitespace) but "
                    + webCount + " for the web page (it also splits at non-breaking and other Unicode spaces)");
            }
            position++;
        }
    }

    /** The tools' definition of a word: a run of non-whitespace, whitespace being Java's `\s`. */
    static int countWords(String text) {
        String trimmed = text.trim();
        return trimmed.isEmpty() ? 0 : trimmed.split("\\s+").length;
    }

    static int countWordsLikeTheWebPage(String text) {
        int count = 0;
        for (String piece : JS_WHITESPACE.split(text)) {
            if (!piece.isEmpty()) {
                count++;
            }
        }
        return count;
    }

    // ---- chunks.json ----

    private void chunks(JsonNode document) {
        sameBook("chunks.json", document);
        Set<String> chunkIds = new HashSet<>();
        Map<String, String> ruOwner = new HashMap<>();
        Map<String, String> enOwner = new HashMap<>();
        int lastRu = -1;
        int lastEn = -1;
        for (JsonNode chunk : document.path("chunks")) {
            String id = chunk.path("id").asText();
            if (!chunkIds.add(id)) {
                findings.error("duplicate id", "chunks.json", "chunk id " + id + " is used more than once");
            }
            Set<String> ru = new HashSet<>();
            Set<String> en = new HashSet<>();
            lastRu = chunkParagraphs(id, chunk.path("ru"), "Russian", ruIndex, ruOwner, ru, lastRu);
            lastEn = chunkParagraphs(id, chunk.path("en"), "English", enIndex, enOwner, en, lastEn);
            chunkRu.put(id, ru);
            chunkEn.put(id, en);
        }
        if (!ruIndex.isEmpty() && !chunkIds.isEmpty()) {
            note("chunk coverage", "chunks.json", ruIndex.size() - ruOwner.size(), ruIndex.size(),
                "Russian paragraphs are in no chunk (chapters that `chunk` has not run for)");
            note("chunk coverage", "chunks.json", enIndex.size() - enOwner.size(), enIndex.size(),
                "English paragraphs are in no chunk (translator notes, or chapters not chunked yet)");
        }
    }

    private void note(String rule, String where, int count, int total, String what) {
        if (count > 0) {
            findings.note(rule, where, count + " of " + total + " " + what);
        }
    }

    /** Checks the paragraphs one chunk names; returns the position of the last one (for the order check). */
    private int chunkParagraphs(String chunkId, JsonNode ids, String language, Map<String, Integer> index,
                                Map<String, String> owner, Set<String> collected, int last) {
        for (JsonNode node : ids) {
            String id = node.asText();
            Integer position = index.get(id);
            if (position == null) {
                findings.error("unknown paragraph", "chunks.json", "chunk " + chunkId + " names " + language + " paragraph "
                    + id + ", which is not in the " + (language.equals("Russian") ? "ru" : "en") + ".json");
                continue;
            }
            String other = owner.putIfAbsent(id, chunkId);
            if (other != null) {
                findings.error("paragraph in two chunks", "chunks.json", id + " is in chunk " + other + " and in chunk " + chunkId);
            }
            if (position <= last) {
                findings.warning("chunk order", "chunks.json", "chunk " + chunkId + ": " + language + " paragraph " + id
                    + " is not after the one before it (the chunks are out of order or a paragraph is misplaced)");
            }
            last = Math.max(last, position);
            collected.add(id);
        }
        return last;
    }

    // ---- audio_index.json ----

    private void audioIndex(JsonNode document) {
        sameBook("audio_index.json", document);
        Set<String> ids = new HashSet<>();
        Set<String> files = new HashSet<>();
        int previousEnd = -1;
        for (JsonNode node : document.path("segments")) {
            Segment segment = new Segment(
                node.path("id").asText(),
                node.path("audioFile").asText(),
                node.path("startParagraph").asText(),
                node.path("contentStartParagraph").asText(node.path("startParagraph").asText()),
                node.path("endParagraph").asText());
            segments.add(segment);
            String where = "audio_index.json " + segment.id();
            if (!ids.add(segment.id())) {
                findings.error("duplicate id", where, "segment id is used more than once");
            }
            if (!files.add(segment.audioFile())) {
                findings.warning("audio file", where, "audio file " + segment.audioFile() + " is used by another segment too");
            }
            Integer start = paragraphPosition(where, segment.start());
            Integer content = paragraphPosition(where, segment.content());
            Integer end = paragraphPosition(where, segment.end());
            if (start != null && content != null && end != null) {
                if (!(start <= content && content <= end)) {
                    findings.error("segment range", where, "startParagraph, contentStartParagraph and endParagraph are not in order");
                }
                if (start <= previousEnd) {
                    findings.error("segment overlap", where, "starts at " + segment.start()
                        + ", which is not after the end of the segment before it");
                }
                previousEnd = Math.max(previousEnd, end);
            }
            checkAudioFile(where, segment.audioFile());
        }
    }

    private Integer paragraphPosition(String where, String id) {
        Integer position = ruIndex.get(id);
        if (position == null && !ruIndex.isEmpty()) {
            findings.error("unknown paragraph", where, id + " is not in ru.json");
        }
        return position;
    }

    private void checkAudioFile(String where, String audioFile) {
        if (audioFile.startsWith("http://") || audioFile.startsWith("https://") || audioFile.startsWith("/")) {
            return; // not in the book folder; the reader uses it as it is
        }
        if (!Files.isRegularFile(bookDir.resolve(audioFile))) {
            findings.warning("audio file", where, audioFile + " is not in the book folder");
        }
    }

    // ---- links.json ----

    private void links(JsonNode document) {
        sameBook("links.json", document);
        int index = 0;
        for (JsonNode link : document.path("links")) {
            String where = "links.json link " + index++;
            String chunk = link.path("chunk").asText();
            if (!chunkRu.containsKey(chunk)) {
                findings.error("unknown chunk", where, "chunk " + chunk + " is not in chunks.json");
                continue;
            }
            ranges(where, chunk, link.path("ru"), "ru-", chunkRu.get(chunk), ruWords);
            ranges(where, chunk, link.path("en"), "en-", chunkEn.get(chunk), enWords);
        }
    }

    private void ranges(String where, String chunk, JsonNode ranges, String prefix, Set<String> chunkParagraphs,
                        Map<String, Integer> words) {
        for (JsonNode range : ranges) {
            String id = range.path("paragraphId").asText();
            int from = range.path("from").asInt();
            int to = range.path("to").asInt();
            if (!id.startsWith(prefix)) {
                findings.error("link language", where, "the " + prefix.substring(0, 2) + " side names paragraph " + id);
            } else if (!chunkParagraphs.contains(id)) {
                findings.error("link paragraph", where, id + " is not one of the paragraphs of chunk " + chunk);
            } else if (from > to) {
                findings.error("link range", where, id + " words " + from + ".." + to + " run backwards");
            } else if (to >= words.getOrDefault(id, 0)) {
                findings.error("link range", where, id + " words " + from + ".." + to + " go past its last word (it has "
                    + words.getOrDefault(id, 0) + " words)");
            }
        }
    }

    // ---- audio.json ----

    /** What segment demands of the pattern (see its AudioConfig): a valid regular expression with a capture group. */
    private void audioConfig(JsonNode document) {
        String pattern = document.path("order").path("pattern").asText(null);
        if (pattern == null) {
            return;
        }
        try {
            if (Pattern.compile(pattern).matcher("").groupCount() < 1) {
                findings.error("order pattern", "audio.json", "order.pattern has no capture group, so there is nothing to sort by"
                    + " (write the part to sort by in parentheses, such as chapter-(\\d+))");
            }
        } catch (java.util.regex.PatternSyntaxException e) {
            findings.error("order pattern", "audio.json", "order.pattern is not a valid regular expression: " + e.getDescription());
        }
    }

    // ---- cues/<segmentId>.json ----

    private void cueFiles() {
        Path dir = bookDir.resolve("cues");
        Map<String, Segment> byId = new HashMap<>();
        segments.forEach(s -> byId.put(s.id(), s));
        Set<String> withCues = new HashSet<>();
        if (Files.isDirectory(dir)) {
            List<Path> files;
            try (Stream<Path> stream = Files.list(dir)) {
                files = stream.filter(p -> p.getFileName().toString().endsWith(".json")).sorted().toList();
            } catch (IOException e) {
                findings.error("file", "cues", "cannot list the folder: " + e.getMessage());
                return;
            }
            for (Path file : files) {
                String name = file.getFileName().toString();
                String segmentId = name.substring(0, name.length() - ".json".length());
                String where = "cues/" + name;
                JsonNode document = read("cues/" + name, true);
                if (document == null || !Schemas.check("cues", where, document, findings)) {
                    continue;
                }
                Segment segment = byId.get(segmentId);
                if (segment == null) {
                    if (!segments.isEmpty()) {
                        findings.error("orphan cues", where, "there is no segment " + segmentId + " in audio_index.json");
                    }
                    continue;
                }
                withCues.add(segmentId);
                cues(where, document, segment);
            }
        }
        List<String> missing = segments.stream().map(Segment::id).filter(id -> !withCues.contains(id)).toList();
        if (!missing.isEmpty()) {
            findings.note("segments without cues", "cues", missing.size() + " of " + segments.size()
                + " segments have no cue file (not aligned yet): " + abbreviated(missing));
        }
    }

    private static String abbreviated(List<String> ids) {
        return ids.size() <= 6 ? String.join(", ", ids)
            : String.join(", ", ids.subList(0, 3)) + ", ... , " + String.join(", ", ids.subList(ids.size() - 2, ids.size()));
    }

    private void cues(String where, JsonNode document, Segment segment) {
        sameBook(where, document);
        if (!ruOk) {
            return;
        }
        if (!document.path("audioFile").asText().equals(segment.audioFile())) {
            findings.warning("audio file", where, "audioFile is " + document.path("audioFile").asText()
                + " but audio_index.json gives " + segment.audioFile() + " for " + segment.id());
        }
        Integer from = ruIndex.get(segment.start());
        Integer to = ruIndex.get(segment.end());
        double previousStart = -1;
        Set<String> seen = new HashSet<>();
        for (JsonNode cue : document.path("cues")) {
            String id = cue.path("paragraphId").asText();
            String at = where + " " + id;
            Integer position = ruIndex.get(id);
            if (position == null) {
                findings.error("unknown paragraph", at, id + " is not in ru.json");
                continue;
            }
            if (from != null && to != null && (position < from || position > to)) {
                findings.error("cue outside segment", at, "the paragraph is not within " + segment.start() + ".." + segment.end()
                    + " of segment " + segment.id());
            }
            if (!seen.add(id)) {
                findings.warning("duplicate cue", at, "the paragraph has more than one cue");
            }
            double start = cue.path("start").asDouble();
            if (start > cue.path("end").asDouble()) {
                findings.error("cue time", at, "start " + start + " is after end " + cue.path("end").asDouble());
            }
            if (start < previousStart) {
                findings.warning("cue order", at, "starts at " + start + ", before the cue before it (" + previousStart + ")");
            }
            previousStart = Math.max(previousStart, start);
            wordStarts(at, cue.path("wordStarts"), ruWords.get(id));
        }
    }

    private void wordStarts(String at, JsonNode starts, Integer wordCount) {
        if (!starts.isArray() || wordCount == null) {
            return;
        }
        if (starts.size() != wordCount) {
            findings.error("word starts", at, "wordStarts has " + starts.size() + " times but the paragraph has " + wordCount + " words");
        }
        double previous = -1;
        for (JsonNode time : starts) {
            if (time.asDouble() < previous) {
                findings.warning("word starts order", at, "wordStarts goes backwards (" + time.asDouble() + " after " + previous + ")");
                return;
            }
            previous = time.asDouble();
        }
    }
}
