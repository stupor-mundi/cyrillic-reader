package org.stupormundi.align;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Turns the transcript words of one audio segment into one cue per matched paragraph.
 *
 * <p>All words of the content range (the body text, without the heading) are aligned to the whole
 * transcript in one ordered pass and a cue is derived for each paragraph. Whatever is spoken before the
 * first body words (author, title, "chapter one" ...) pairs with nothing and is reported as the
 * preamble. Footnotes can be matched as spoken text (see {@link NotesMode}). Progress and problems are
 * reported on stderr.
 */
final class Aligner {

    /** A paragraph gets a cue if at least this share of its words was paired with transcript words. */
    private static final double MIN_MATCH_RATIO = 0.3;

    /** Most transcript words that may sit between two paired words of a paragraph (insertions). */
    private static final int MAX_EXTRA_WORDS = 15;

    /** A preamble longer than this is reported as suspicious. */
    private static final int MAX_PREAMBLE_WORDS = 60;

    /** The start of the body text is looked for with this many book words (enough that a text that starts with a passage that is not read, such as French, still has plenty that is) ... */
    private static final int START_WORDS = 100;

    /** ... against this many more transcript words (for words heard in addition), within this many words. */
    private static final int START_SLACK = 40;

    /**
     * A pairing at the very start is dropped when the next pairing is more than this many transcript words
     * later: a preamble word can pair by chance with a book word that is never spoken (for example a Russian
     * word inside a French passage that is read as a note), and it stands alone.
     */
    private static final int MAX_START_GAP = 4;

    private static final int MAX_PREAMBLE_SEARCH = 300;

    /** The start counts as found when its score is at least this much per book word (an exact pair scores 2). */
    private static final double MIN_START_SCORE_PER_WORD = 0.4;

    /** @param totalParagraphs number of paragraphs in the content range, matched or not */
    record Result(List<Cue> cues, int totalParagraphs) {}

    private Aligner() {}

    static Result align(List<Word> words, ParagraphIndex index, Segment segment) {
        return align(words, index, segment, NotesMode.AUTO);
    }

    static Result align(List<Word> words, ParagraphIndex index, Segment segment, NotesMode notesMode) {
        Integer startIdx = index.idToIndex().get(segment.startParagraph);
        if (startIdx == null) {
            throw new AlignException("Start paragraph ID not found in ru.json: " + segment.startParagraph);
        }

        Integer contentStartIdx = index.idToIndex().get(segment.contentStartParagraph);
        Integer endIdx = index.idToIndex().get(segment.endParagraph);

        if (contentStartIdx == null) {
            throw new AlignException("contentStartParagraph ID not found in ru.json: " + segment.contentStartParagraph);
        }
        if (endIdx == null) {
            throw new AlignException("endParagraph ID not found in ru.json: " + segment.endParagraph);
        }
        if (contentStartIdx > endIdx) {
            throw new AlignException("Invalid paragraph range: contentStartParagraph comes after endParagraph.");
        }

        List<Paragraph> paragraphs = index.paragraphs();
        Matched matched = matchChapter(paragraphs, contentStartIdx, endIdx, words, notesMode);
        reportPreamble(words, matched.cues());
        reportUnmatched(paragraphs, contentStartIdx, endIdx, matched.cues());
        return new Result(matched.cues(), endIdx - contentStartIdx + 1);
    }

    /** The cues of one run and how many transcript words were paired with book (or note) words. */
    private record Matched(List<Cue> cues, int paired) {}

    /** Book words of the content range, in order; note words are the ones inserted from footnotes. */
    private record Tokens(List<String> words, List<Boolean> isNote, int[] firstOfParagraph) {}

    /**
     * Aligns all book words of the content range to the transcript words from {@code searchPos} on in
     * one order-preserving pass, then derives one cue per paragraph from the words it was paired with.
     * Because the alignment is global, a wrong match far from where a paragraph belongs cannot win, and
     * cues can never overlap or run backwards.
     */
    private static Matched matchChapter(List<Paragraph> paragraphs, int from, int to, List<Word> words,
            NotesMode notesMode) {
        boolean anyNotes = false;
        for (int i = from; i <= to; i++) {
            anyNotes |= !paragraphs.get(i).notes.isEmpty();
        }
        Matched without = matchChapter(paragraphs, from, to, words, false);
        if (!anyNotes || notesMode == NotesMode.IGNORED) {
            return without;
        }
        Matched with = matchChapter(paragraphs, from, to, words, true);
        if (notesMode == NotesMode.SPOKEN) {
            return with;
        }
        int margin = Math.max(10, words.size() / 50);
        boolean spoken = with.paired() >= without.paired() + margin;
        System.err.println("notes: auto -> " + (spoken ? "spoken" : "ignored") + " (transcript words paired: "
                + with.paired() + " with notes, " + without.paired() + " without)");
        return spoken ? with : without;
    }

    private static Matched matchChapter(List<Paragraph> paragraphs, int from, int to, List<Word> words,
            boolean withNotes) {
        Tokens tokens = tokens(paragraphs, from, to, withNotes);
        String[] spoken = new String[words.size()];
        for (int j = 0; j < spoken.length; j++) {
            spoken[j] = WordTimer.fold(words.get(j).word);
        }
        String[] book = tokens.words().toArray(new String[0]);
        int start = bodyStart(book, spoken);
        String[] spokenFromStart = java.util.Arrays.copyOfRange(spoken, start, spoken.length);
        int[] anchor = WordTimer.align(book, spokenFromStart);
        dropLonePairsAtStart(anchor);
        for (int t = 0; t < anchor.length; t++) {
            if (anchor[t] >= 0) {
                anchor[t] += start;
            }
        }

        int paired = 0;
        for (int a : anchor) {
            if (a >= 0) {
                paired++;
            }
        }
        List<Cue> cues = new ArrayList<>();
        for (int i = from; i <= to; i++) {
            int tokFrom = tokens.firstOfParagraph()[i - from];
            int tokTo = tokens.firstOfParagraph()[i - from + 1];
            Cue cue = cueFromAnchors(paragraphs.get(i), anchor, tokens.isNote(), tokFrom, tokTo, words, withNotes);
            if (cue != null) {
                cues.add(cue);
            }
        }
        return new Matched(cues, paired);
    }

    /**
     * Where the body text starts in the transcript: the position from which the first book words are best
     * explained, as late as possible among (nearly) equally good positions (so a preamble that repeats the first
     * words of the text, such as a title or an epigraph, is not taken for the text). Returns 0 when no
     * position explains the start well, for example when the text begins with a passage that is not read.
     */
    static int bodyStart(String[] book, String[] spoken) {
        int k = Math.min(book.length, START_WORDS);
        if (k == 0) {
            return 0;
        }
        String[] head = java.util.Arrays.copyOf(book, k);
        int last = Math.min(spoken.length - 1, MAX_PREAMBLE_SEARCH);
        int[] scores = new int[last + 1];
        int best = 0;
        for (int c = 0; c <= last; c++) {
            String[] window = java.util.Arrays.copyOfRange(spoken, c, Math.min(spoken.length, c + k + START_SLACK));
            scores[c] = WordTimer.score(head, window);
            best = Math.max(best, scores[c]);
        }
        int bestAt = 0;
        for (int c = 0; c <= last; c++) {
            if (scores[c] >= best) {
                bestAt = c;
            }
        }
        return best >= MIN_START_SCORE_PER_WORD * k ? bestAt : 0;
    }

    /** Unpairs the first paired words while each stands more than {@link #MAX_START_GAP} words before the next. */
    static void dropLonePairsAtStart(int[] anchor) {
        int first = nextPaired(anchor, 0);
        while (first >= 0) {
            int next = nextPaired(anchor, first + 1);
            if (next < 0 || anchor[next] - anchor[first] <= MAX_START_GAP) {
                return;
            }
            anchor[first] = -1;
            first = next;
        }
    }

    private static int nextPaired(int[] anchor, int from) {
        for (int t = from; t < anchor.length; t++) {
            if (anchor[t] >= 0) {
                return t;
            }
        }
        return -1;
    }

    /**
     * The words to align: those of each paragraph and, when {@code withNotes}, the words of its notes right
     * after the word that ends at or after the note's marker. The book's own words stay in place: a passage
     * the narrator replaced by a note (a French passage read in translation) is simply left unpaired.
     */
    private static Tokens tokens(List<Paragraph> paragraphs, int from, int to, boolean withNotes) {
        List<String> words = new ArrayList<>();
        List<Boolean> isNote = new ArrayList<>();
        int[] first = new int[to - from + 2];
        for (int i = from; i <= to; i++) {
            first[i - from] = words.size();
            Paragraph p = paragraphs.get(i);
            for (BookWords.Entry e : BookWords.expand(p.cyr, withNotes ? p.notes : List.of())) {
                if (!e.folded().isEmpty()) {
                    words.add(e.folded());
                    isNote.add(e.isNote());
                }
            }
        }
        first[to - from + 1] = words.size();
        return new Tokens(words, isNote, first);
    }

    /**
     * Builds the cue of one paragraph from the transcript words its tokens {@code [tokFrom, tokTo)} were
     * paired with, or returns null if too few were. Paired words that lie far away from the rest (a
     * spurious pairing of a common word) are ignored: only the largest group of close pairings is used.
     */
    private static Cue cueFromAnchors(Paragraph paragraph, int[] anchor, List<Boolean> isNote, int tokFrom,
            int tokTo, List<Word> words, boolean withNotes) {
        int tokens = tokTo - tokFrom;
        if (tokens == 0) {
            return null;
        }
        // Split the pairings into groups: a new group starts when the transcript jumps more than
        // MAX_EXTRA_WORDS beyond what the book words in between would need. Keep the largest group.
        int bestFrom = -1;
        int bestTo = -1;
        int bestCount = 0;
        int groupFrom = -1;
        int groupCount = 0;
        int prev = -1;
        for (int t = tokFrom; t < tokTo; t++) {
            if (anchor[t] < 0) {
                continue;
            }
            if (prev >= 0 && (anchor[t] - anchor[prev]) - (t - prev) > MAX_EXTRA_WORDS) {
                groupFrom = -1;
                groupCount = 0;
            }
            if (groupFrom < 0) {
                groupFrom = t;
            }
            groupCount++;
            if (groupCount > bestCount) {
                bestCount = groupCount;
                bestFrom = groupFrom;
                bestTo = t;
            }
            prev = t;
        }
        if (bestCount == 0 || bestCount < Math.max(1, (int) (MIN_MATCH_RATIO * tokens))) {
            return null;
        }
        int bookWordsBefore = 0;
        for (int t = tokFrom; t < bestFrom; t++) {
            if (!isNote.get(t)) {
                bookWordsBefore++;
            }
        }
        return buildCue(paragraph, words, anchor[bestFrom], anchor[bestTo], bookWordsBefore, withNotes);
    }

    /** Prints what was spoken before the first matched paragraph (author, title, chapter number ...). */
    private static void reportPreamble(List<Word> words, List<Cue> cues) {
        if (cues.isEmpty()) {
            return;
        }
        double firstStart = cues.get(0).start;
        StringBuilder text = new StringBuilder();
        int count = 0;
        for (Word w : words) {
            if (w.start >= firstStart) {
                break;
            }
            text.append(count > 0 ? " " : "").append(w.word);
            count++;
        }
        System.err.println("preamble: " + count + " words before the first matched paragraph"
                + (count > 0 ? ": " + text : ""));
        if (count > MAX_PREAMBLE_WORDS) {
            System.err.println("Warning: long preamble (" + count + " words); check that the start of the "
                    + "chapter was matched correctly.");
        }
    }

    private static Cue buildCue(Paragraph paragraph, List<Word> words, int first, int last, int wordOffset,
            boolean withNotes) {
        List<CueWord> cueWords = new ArrayList<>();
        for (int w = first; w <= last; w++) {
            Word word = words.get(w);
            CueWord cw = new CueWord();
            cw.text = word.word;
            cw.start = word.start;
            cw.end = word.end;
            cueWords.add(cw);
        }

        Cue cue = new Cue();
        cue.paragraphId = paragraph.id;
        cue.start = words.get(first).start;
        cue.end = words.get(last).end;
        cue.wordOffset = wordOffset;
        cue.words = cueWords;
        cue.wordStarts = roundMillis(WordTimer.wordStarts(paragraph.cyr, withNotes ? paragraph.notes : List.of(), cueWords, cue.start, cue.end));
        return cue;
    }

    private static double[] roundMillis(double[] times) {
        double[] rounded = new double[times.length];
        for (int i = 0; i < times.length; i++) {
            rounded[i] = Math.round(times[i] * 1000.0) / 1000.0;
        }
        return rounded;
    }

    private static void reportUnmatched(List<Paragraph> paragraphs, int from, int to, List<Cue> cues) {
        Set<String> matchedParagraphIds = new HashSet<>();
        for (Cue cue : cues) {
            matchedParagraphIds.add(cue.paragraphId);
        }
        for (int i = from; i <= to; i++) {
            Paragraph p = paragraphs.get(i);
            if (!matchedParagraphIds.contains(p.id)) {
                System.err.println("unmatched: " + p.id + " - " + p.cyr.substring(0, Math.min(60, p.cyr.length())));
            }
        }
    }
}
