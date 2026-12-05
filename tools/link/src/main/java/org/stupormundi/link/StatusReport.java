package org.stupormundi.link;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What has been done for a book, per segment and level, and what looks wrong: no model calls, nothing written.
 * A level is "done" for a chunk when the chunk has links of that level. The number to compare with is the
 * chunks the level could look at: sentences need Russian and English text in the chunk; phrases and words need
 * parent links long enough to be worth asking about (the same rule the runs use).
 */
final class StatusReport {

    /** Longest list of chunk ids printed on one line of a warning. */
    private static final int MAX_LISTED = 8;

    /** What is there for one chunk. */
    record ChunkState(String id, boolean linkable, boolean sentence, int phraseUnits, boolean phrase, int wordUnits,
                      boolean word) {
    }

    private StatusReport() {
    }

    /**
     * @param index        the audio index, or null: then the whole book is one row
     * @param cueSegments  ids of the segments that have a cue file
     */
    static String format(String bookId, Inputs.RuBook ruBook, Inputs.EnBook enBook, Inputs.ChunksFile chunksFile,
                         Inputs.AudioIndex index, Set<String> cueSegments, LinksFile linksFile) {
        Map<String, Inputs.RuParagraph> ruById = new HashMap<>();
        ruBook.paragraphs().forEach(p -> ruById.put(p.id(), p));
        Map<String, Inputs.EnParagraph> enById = new HashMap<>();
        enBook.paragraphs().forEach(p -> enById.put(p.id(), p));

        Map<String, ChunkState> states = states(chunksFile, ruById, enById, linksFile);

        StringBuilder out = new StringBuilder();
        out.append(String.format("Book %s: %d chunks, %d with Russian and English text%n", bookId,
                chunksFile.chunks().size(), states.values().stream().filter(ChunkState::linkable).count()));
        out.append(String.format("%-6s %-5s %6s  %9s  %9s  %9s%n", "seg", "cues", "chunks", "sentence", "phrase", "word"));

        List<String> warnings = new ArrayList<>();
        if (index != null && index.segments() != null) {
            for (Inputs.SegmentEntry segment : index.segments()) {
                List<ChunkState> inSegment = new ArrayList<>();
                try {
                    for (Inputs.ChunkEntry chunk : Main.chunksOfSegment(index, segment.id(), ruBook, chunksFile)) {
                        inSegment.add(states.get(chunk.id()));
                    }
                } catch (IllegalArgumentException e) {
                    warnings.add(segment.id() + ": " + e.getMessage());
                    continue;
                }
                if (inSegment.isEmpty()) {
                    continue; // a segment without chunks (not prepared yet) is not part of the status
                }
                out.append(row(segment.id(), cueSegments.contains(segment.id()) ? "yes" : "no", inSegment));
                missing(segment.id(), inSegment, warnings);
            }
        } else {
            missing("book", new ArrayList<>(states.values()), warnings);
        }
        out.append(row("all", "", new ArrayList<>(states.values())));

        warnings.addAll(checkParagraphs(chunksFile, ruBook, enBook));
        if (warnings.isEmpty()) {
            out.append("\nNo problems found.\n");
        } else {
            out.append("\nCheck:\n");
            warnings.forEach(w -> out.append("  ").append(w).append('\n'));
        }
        return out.toString();
    }

    static Map<String, ChunkState> states(Inputs.ChunksFile chunksFile, Map<String, Inputs.RuParagraph> ruById,
                                          Map<String, Inputs.EnParagraph> enById, LinksFile linksFile) {
        Map<String, List<Link>> byChunk = new HashMap<>();
        if (linksFile != null && linksFile.links() != null) {
            for (Link link : linksFile.links()) {
                byChunk.computeIfAbsent(link.chunk(), k -> new ArrayList<>()).add(link);
            }
        }
        PhraseLinker phraseLinker = new PhraseLinker(null, ruById, enById);
        WordLinker wordLinker = new WordLinker(null, ruById, enById);
        Map<String, ChunkState> states = new LinkedHashMap<>();
        for (Inputs.ChunkEntry chunk : chunksFile.chunks()) {
            List<Link> links = byChunk.getOrDefault(chunk.id(), List.of());
            boolean sentence = hasLevel(links, LinkBuilder.LEVEL_SENTENCE);
            boolean phrase = hasLevel(links, PhraseResolver.LEVEL_PHRASE);
            boolean word = hasLevel(links, "word");
            boolean linkable = !chunk.ru().isEmpty() && !chunk.en().isEmpty();
            int phraseUnits = phraseLinker.units(links).size();
            int wordUnits = wordLinker.units(links).size();
            states.put(chunk.id(), new ChunkState(chunk.id(), linkable, sentence, phraseUnits, phrase, wordUnits, word));
        }
        return states;
    }

    private static boolean hasLevel(List<Link> links, String level) {
        return links.stream().anyMatch(l -> level.equals(l.level()));
    }

    private static String row(String name, String cues, List<ChunkState> chunks) {
        long linkable = chunks.stream().filter(ChunkState::linkable).count();
        long sentence = chunks.stream().filter(ChunkState::sentence).count();
        long phraseEligible = chunks.stream().filter(c -> c.phraseUnits() > 0).count();
        long phrase = chunks.stream().filter(c -> c.phraseUnits() > 0 && c.phrase()).count();
        long wordEligible = chunks.stream().filter(c -> c.wordUnits() > 0).count();
        long word = chunks.stream().filter(c -> c.wordUnits() > 0 && c.word()).count();
        return String.format("%-6s %-5s %6d  %9s  %9s  %9s%n", name, cues, chunks.size(),
                cell(sentence, linkable), cell(phrase, phraseEligible), cell(word, wordEligible));
    }

    /** "done/possible", or "-" when nothing could be done at this level (yet). */
    private static String cell(long done, long possible) {
        if (possible == 0 && done == 0) {
            return "-";
        }
        return done + "/" + possible;
    }

    /**
     * Chunks a level could have links for but has none, in a segment where that level has been run at all
     * (elsewhere the level simply has not been run yet).
     */
    private static void missing(String segment, List<ChunkState> chunks, List<String> warnings) {
        if (chunks.stream().anyMatch(ChunkState::sentence)) {
            list(warnings, segment + ": no sentence links although the chunk has both texts: ",
                    chunks.stream().filter(c -> c.linkable() && !c.sentence()).map(ChunkState::id).toList());
        }
        if (chunks.stream().anyMatch(ChunkState::phrase)) {
            list(warnings, segment + ": no phrase links although there are long enough sentence links: ",
                    chunks.stream().filter(c -> c.phraseUnits() > 0 && !c.phrase()).map(ChunkState::id).toList());
        }
        if (chunks.stream().anyMatch(ChunkState::word)) {
            list(warnings, segment + ": no word links although there are phrase links to look into: ",
                    chunks.stream().filter(c -> c.wordUnits() > 0 && !c.word()).map(ChunkState::id).toList());
        }
    }

    private static void list(List<String> warnings, String text, List<String> ids) {
        if (ids.isEmpty()) {
            return;
        }
        String shown = String.join(", ", ids.subList(0, Math.min(ids.size(), MAX_LISTED)));
        warnings.add(text + shown + (ids.size() > MAX_LISTED ? " ... (" + ids.size() + " in all)" : ""));
    }

    /**
     * The chunks against the texts: every id exists, no paragraph is in two chunks, no gaps in the Russian run,
     * English paragraphs in reading order. Paragraphs before the first and after the last chunk are not a gap
     * (a book can be chunked part by part).
     */
    static List<String> checkParagraphs(Inputs.ChunksFile chunksFile, Inputs.RuBook ruBook, Inputs.EnBook enBook) {
        List<String> warnings = new ArrayList<>();
        Map<String, Integer> ruPos = positions(ruBook.paragraphs().stream().map(Inputs.RuParagraph::id).toList());
        Map<String, Integer> enPos = positions(enBook.paragraphs().stream().map(Inputs.EnParagraph::id).toList());

        Map<String, String> ruOwner = new HashMap<>();
        Map<String, String> enOwner = new HashMap<>();
        List<String> unknown = new ArrayList<>();
        List<String> duplicated = new ArrayList<>();
        List<String> outOfOrder = new ArrayList<>();
        int lastEn = -1;
        int minRu = Integer.MAX_VALUE;
        int maxRu = -1;
        Set<Integer> covered = new HashSet<>();
        for (Inputs.ChunkEntry chunk : chunksFile.chunks()) {
            for (String id : chunk.ru()) {
                Integer pos = ruPos.get(id);
                if (pos == null) {
                    unknown.add(chunk.id() + ":" + id);
                    continue;
                }
                String owner = ruOwner.put(id, chunk.id());
                if (owner != null) {
                    duplicated.add(id + " (" + owner + ", " + chunk.id() + ")");
                }
                covered.add(pos);
                minRu = Math.min(minRu, pos);
                maxRu = Math.max(maxRu, pos);
            }
            for (String id : chunk.en()) {
                Integer pos = enPos.get(id);
                if (pos == null) {
                    unknown.add(chunk.id() + ":" + id);
                    continue;
                }
                String owner = enOwner.put(id, chunk.id());
                if (owner != null) {
                    duplicated.add(id + " (" + owner + ", " + chunk.id() + ")");
                }
                if (pos <= lastEn && owner == null) {
                    outOfOrder.add(chunk.id() + ":" + id);
                }
                lastEn = Math.max(lastEn, pos);
            }
        }
        list(warnings, "paragraph ids in chunks.json that are not in ru.json / en.json: ", unknown);
        list(warnings, "paragraphs in more than one chunk: ", duplicated);
        list(warnings, "English paragraphs out of reading order: ", outOfOrder);
        List<String> gaps = new ArrayList<>();
        for (int pos = minRu; pos <= maxRu; pos++) {
            if (!covered.contains(pos)) {
                gaps.add(ruBook.paragraphs().get(pos).id());
            }
        }
        list(warnings, "Russian paragraphs in no chunk (inside the chunked range): ", gaps);
        return warnings;
    }

    private static Map<String, Integer> positions(List<String> ids) {
        Map<String, Integer> positions = new HashMap<>();
        for (int i = 0; i < ids.size(); i++) {
            positions.put(ids.get(i), i);
        }
        return positions;
    }
}
