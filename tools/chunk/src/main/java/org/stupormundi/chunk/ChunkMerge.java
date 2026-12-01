package org.stupormundi.chunk;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Puts the chunks of one chapter run into the chunks already in {@code chunks.json}. */
final class ChunkMerge {

    private ChunkMerge() {
    }

    /**
     * Replaces the existing chunks that start inside the range with the new ones. Chunks without Russian
     * paragraphs stay on the same side as the chunk before them.
     *
     * @throws IllegalStateException if the result would contain a duplicate chunk ID or Russian paragraph
     */
    static List<Chunk> merge(List<Chunk> existing, List<Chunk> added, RuBook ru, ChunkRange range) {
        Map<String, Integer> ruIndex = new HashMap<>();
        for (int i = 0; i < ru.paragraphs.size(); i++) {
            ruIndex.put(ru.paragraphs.get(i).id, i);
        }

        List<Chunk> before = new ArrayList<>();
        List<Chunk> after = new ArrayList<>();
        boolean sawAfter = false;
        for (Chunk chunk : existing) {
            Integer idx = chunk.ru == null || chunk.ru.isEmpty() ? null : ruIndex.get(chunk.ru.get(0));
            if (idx == null) {
                (sawAfter ? after : before).add(chunk);
            } else if (idx < range.ruFrom()) {
                before.add(chunk);
            } else if (idx > range.ruTo()) {
                sawAfter = true;
                after.add(chunk);
            }
            // otherwise: inside the range, replaced
        }

        List<Chunk> result = new ArrayList<>(before);
        result.addAll(added);
        result.addAll(after);

        Set<String> chunkIds = new HashSet<>();
        Set<String> ruIds = new HashSet<>();
        for (Chunk chunk : result) {
            if (!chunkIds.add(chunk.id)) {
                throw new IllegalStateException("Duplicate chunk id after merge: " + chunk.id);
            }
            if (chunk.ru != null) {
                for (String id : chunk.ru) {
                    if (!ruIds.add(id)) {
                        throw new IllegalStateException("Russian paragraph in two chunks after merge: " + id);
                    }
                }
            }
        }
        return result;
    }
}
