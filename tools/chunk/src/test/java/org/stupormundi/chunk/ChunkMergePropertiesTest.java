package org.stupormundi.chunk;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Rules for {@link ChunkMerge} that must hold for any book, any existing chunks and any range, checked on many
 * seeded random ones (plain JUnit, no property-testing library). A failure message names the seed.
 */
class ChunkMergePropertiesTest {

    private static final int CASES = 2000;

    private static RuBook book(int paragraphs) {
        RuBook ru = new RuBook();
        ru.paragraphs = new ArrayList<>();
        for (int i = 0; i < paragraphs; i++) {
            RuParagraph p = new RuParagraph();
            p.id = "ru-" + (i + 1);
            ru.paragraphs.add(p);
        }
        return ru;
    }

    private static Chunk chunk(String id, List<String> ru) {
        Chunk c = new Chunk();
        c.id = id;
        c.ru = ru;
        c.en = List.of("en-" + id);
        return c;
    }

    /** Chunks of 1 to 4 Russian paragraphs each, over paragraphs {@code from..to} (indices), with the given id prefix. */
    private static List<Chunk> chunksOver(Random random, int from, int to, String prefix) {
        List<Chunk> chunks = new ArrayList<>();
        int i = from;
        int number = 1;
        while (i <= to) {
            int take = Math.min(to - i + 1, 1 + random.nextInt(4));
            List<String> ids = new ArrayList<>();
            for (int k = 0; k < take; k++) {
                ids.add("ru-" + (i + k + 1));
            }
            chunks.add(chunk(prefix + number++, ids));
            i += take;
        }
        return chunks;
    }

    private static List<String> ids(List<Chunk> chunks) {
        List<String> ids = new ArrayList<>();
        for (Chunk c : chunks) {
            ids.add(c.id);
        }
        return ids;
    }

    private static List<String> ruIds(List<Chunk> chunks) {
        List<String> ids = new ArrayList<>();
        for (Chunk c : chunks) {
            ids.addAll(c.ru);
        }
        return ids;
    }

    private static List<String> paragraphIds(int from, int to) {
        List<String> ids = new ArrayList<>();
        for (int i = from; i <= to; i++) {
            ids.add("ru-" + (i + 1));
        }
        return ids;
    }

    /**
     * A whole book already chunked, a range inside it, and a new chunking of exactly that range: the merge must
     * keep what lies outside the range untouched and in place, put the new chunks where the range was, and
     * keep every Russian paragraph in exactly one chunk, in book order.
     */
    @Test
    void mergingANewChunkingOfARangeKeepsEverythingElseInPlace() {
        for (long seed = 0; seed < CASES; seed++) {
            String where = "seed " + seed;
            Random random = new Random(seed);
            int size = 1 + random.nextInt(30);
            RuBook ru = book(size);
            List<Chunk> existing = chunksOver(random, 0, size - 1, "old");
            int from = random.nextInt(size);
            int to = from + random.nextInt(size - from);
            // the old chunks must not cut through the range edges, as the real tool never cuts a chapter
            // in the middle of an old chunk: widen the range to the old chunk boundaries
            int[] edges = alignToChunkBoundaries(existing, from, to);
            from = edges[0];
            to = edges[1];
            List<Chunk> added = chunksOver(random, from, to, "new");
            ChunkRange range = new ChunkRange(from, to, 0, 0, 1, Set.of());

            List<Chunk> merged = ChunkMerge.merge(existing, added, ru, range);

            // every chunk id once, every paragraph once and in book order
            assertEquals(ids(merged).size(), new HashSet<>(ids(merged)).size(), where + ": duplicate chunk id");
            assertEquals(paragraphIds(0, size - 1), ruIds(merged), where + ": paragraphs");
            // the chunks outside the range are the very same objects, in the same order, before and after the new ones
            List<Chunk> expected = new ArrayList<>();
            for (Chunk c : existing) {
                int index = Integer.parseInt(c.ru.get(0).substring("ru-".length())) - 1;
                if (index < from) {
                    expected.add(c);
                }
            }
            expected.addAll(added);
            for (Chunk c : existing) {
                int index = Integer.parseInt(c.ru.get(0).substring("ru-".length())) - 1;
                if (index > to) {
                    expected.add(c);
                }
            }
            assertEquals(expected.size(), merged.size(), where);
            for (int i = 0; i < expected.size(); i++) {
                assertSame(expected.get(i), merged.get(i), where + ": chunk " + i);
            }
        }
    }

    /** Merging the same new chunks twice gives the same result as merging them once. */
    @Test
    void mergingTheSameChunksAgainChangesNothing() {
        for (long seed = 0; seed < CASES; seed++) {
            String where = "seed " + seed;
            Random random = new Random(seed);
            int size = 1 + random.nextInt(30);
            RuBook ru = book(size);
            List<Chunk> existing = chunksOver(random, 0, size - 1, "old");
            int from = random.nextInt(size);
            int to = from + random.nextInt(size - from);
            int[] edges = alignToChunkBoundaries(existing, from, to);
            List<Chunk> added = chunksOver(random, edges[0], edges[1], "new");
            ChunkRange range = new ChunkRange(edges[0], edges[1], 0, 0, 1, Set.of());

            List<Chunk> once = ChunkMerge.merge(existing, added, ru, range);
            List<Chunk> twice = ChunkMerge.merge(once, added, ru, range);

            assertEquals(ids(once), ids(twice), where);
            assertEquals(ruIds(once), ruIds(twice), where);
        }
    }

    /** The smallest range that contains {@code from..to} and starts and ends at the edges of the old chunks. */
    private static int[] alignToChunkBoundaries(List<Chunk> existing, int from, int to) {
        int start = from;
        int end = to;
        for (Chunk c : existing) {
            int first = Integer.parseInt(c.ru.get(0).substring("ru-".length())) - 1;
            int last = Integer.parseInt(c.ru.get(c.ru.size() - 1).substring("ru-".length())) - 1;
            if (first <= from && from <= last) {
                start = first;
            }
            if (first <= to && to <= last) {
                end = last;
            }
        }
        assertTrue(start <= end);
        return new int[] {start, end};
    }
}
