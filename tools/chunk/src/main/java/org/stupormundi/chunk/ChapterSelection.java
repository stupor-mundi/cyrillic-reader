package org.stupormundi.chunk;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Turns "chapter N" into a {@link ChunkRange}, using {@code en_chapters.json} (written by {@code chapmap}).
 *
 * <p>Chapter N is entry N of that file, the same chapter as segment {@code sNNN}. The Russian range of a
 * chapter runs from its own start to the paragraph before the next chapter starts, so every paragraph
 * (including outer headings such as a part title) belongs to exactly one chapter. The first chapter also
 * takes everything before it.
 */
final class ChapterSelection {

    private ChapterSelection() {
    }

    /** Parses {@code 3} or {@code s003} into 3. */
    static int parseChapterNumber(String text) {
        String digits = text.startsWith("s") ? text.substring(1) : text;
        try {
            int n = Integer.parseInt(digits);
            if (n >= 1) {
                return n;
            }
        } catch (NumberFormatException e) {
            // falls through
        }
        throw new IllegalArgumentException("Invalid chapter '" + text + "': use a number like 3 or s003.");
    }

    /**
     * @param chapterNumber 1-based number of the chapter in {@code en_chapters.json}
     * @param existing      the chunks already in {@code chunks.json} (may be empty)
     * @throws IllegalArgumentException if the chapter does not exist or has no English start
     */
    static ChunkRange select(
            int chapterNumber,
            RuBook ru,
            EnBook en,
            JsonNode enChaptersFile,
            List<Chunk> existing
    ) {
        JsonNode chapters = enChaptersFile.path("chapters");
        if (!chapters.isArray() || chapters.isEmpty()) {
            throw new IllegalArgumentException("en_chapters.json has no chapters.");
        }
        if (chapterNumber > chapters.size()) {
            throw new IllegalArgumentException(
                    "Chapter " + chapterNumber + " does not exist: en_chapters.json has " + chapters.size() + ".");
        }

        Map<String, Integer> ruIndex = new HashMap<>();
        for (int i = 0; i < ru.paragraphs.size(); i++) {
            ruIndex.put(ru.paragraphs.get(i).id, i);
        }
        Map<String, Integer> enIndex = new HashMap<>();
        for (int i = 0; i < en.paragraphs.size(); i++) {
            enIndex.put(en.paragraphs.get(i).id, i);
        }

        JsonNode chapter = chapters.get(chapterNumber - 1);
        int ruStart = lookup(ruIndex, chapter.path("ruStart").asText(null), "ruStart", chapterNumber);
        String enStartId = chapter.path("enStart").asText(null);
        if (enStartId == null || chapter.path("enStart").isNull()) {
            throw new IllegalArgumentException("Chapter " + chapterNumber
                    + " has no English start in en_chapters.json (not found by chapmap).");
        }
        int enFrom = lookup(enIndex, enStartId, "enStart", chapterNumber);

        int ruFrom = chapterNumber == 1 ? 0 : ruStart;
        int ruTo = ru.paragraphs.size() - 1;
        if (chapterNumber < chapters.size()) {
            int nextRuStart = lookup(ruIndex, chapters.get(chapterNumber).path("ruStart").asText(null),
                    "ruStart", chapterNumber + 1);
            ruTo = nextRuStart - 1;
        }

        // English ends where the next chapter that was found starts.
        int enEnd = en.paragraphs.size();
        for (int k = chapterNumber; k < chapters.size(); k++) {
            JsonNode next = chapters.get(k).path("enStart");
            if (!next.isNull() && !next.isMissingNode()) {
                enEnd = lookup(enIndex, next.asText(), "enStart", k + 1);
                break;
            }
        }
        if (enEnd <= enFrom) {
            throw new IllegalArgumentException("Chapter " + chapterNumber + " has an empty English range.");
        }
        int enLimit = Math.min(en.paragraphs.size(), enEnd + ChunkSettings.EN_CHAPTER_END_MARGIN);

        Set<String> excluded = new HashSet<>();
        for (Chunk chunk : existing) {
            if (chunk.en != null && !inRange(chunk, ruIndex, ruFrom, ruTo)) {
                excluded.addAll(chunk.en);
            }
        }

        // The chunks of one chapter number up from its first paragraph and never outnumber its paragraphs,
        // so IDs of different chapters cannot collide and stay in book order.
        return new ChunkRange(ruFrom, ruTo, enFrom, enLimit, ruFrom + 1, excluded);
    }

    /** True if the chunk's first Russian paragraph is in the range. Chunks without Russian are never in. */
    static boolean inRange(Chunk chunk, Map<String, Integer> ruIndex, int ruFrom, int ruTo) {
        if (chunk.ru == null || chunk.ru.isEmpty()) {
            return false;
        }
        Integer idx = ruIndex.get(chunk.ru.get(0));
        return idx != null && idx >= ruFrom && idx <= ruTo;
    }

    private static int lookup(Map<String, Integer> index, String id, String field, int chapterNumber) {
        Integer i = id == null ? null : index.get(id);
        if (i == null) {
            throw new IllegalArgumentException(
                    "Chapter " + chapterNumber + ": " + field + " '" + id + "' is not a paragraph of the book.");
        }
        return i;
    }
}
