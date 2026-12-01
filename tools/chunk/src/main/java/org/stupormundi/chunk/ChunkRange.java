package org.stupormundi.chunk;

import java.util.Set;

/**
 * The part of the books one {@link ChunkAligner} run works on. Nothing is cut from the source files: the
 * range only limits which paragraphs the windows are taken from.
 *
 * @param ruFrom           index of the first Russian paragraph to chunk
 * @param ruTo             index of the last Russian paragraph to chunk (inclusive)
 * @param enFrom           index of the English paragraph where the English pointer starts
 * @param enLimit          index after the last English paragraph a window may contain
 * @param firstChunkNumber number of the first chunk ID ({@code c000001} is 1)
 * @param enExcluded       English paragraph IDs that must not be offered (they belong to other chapters)
 */
record ChunkRange(int ruFrom, int ruTo, int enFrom, int enLimit, int firstChunkNumber, Set<String> enExcluded) {

    /** The whole book: the default when no chapter is chosen. */
    static ChunkRange whole(RuBook ru, EnBook en) {
        return new ChunkRange(0, ru.paragraphs.size() - 1, 0, en.paragraphs.size(), 1, Set.of());
    }
}
