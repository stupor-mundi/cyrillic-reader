package org.stupormundi.align;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.OutputStream;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * Rules that must hold for any book and any transcript, checked on many seeded random ones (plain JUnit, no
 * property-testing library). A failure message names the seed, which reproduces the case exactly.
 */
class CuePropertiesTest {

    private static final String[] VOCABULARY = {
        "Он", "она", "сказал", "ушёл", "домой", "вчера", "тихо", "город", "старый", "дом", "ночью", "дождь",
        "шёл", "всю", "дорогу", "молчал", "думал", "о", "том", "что", "было", "и", "не", "могло", "быть",
        "иначе", "Петр", "Иванович", "посмотрел", "на", "неё", "—", "«Да»,", "«Нет».", "ну,", "хорошо."
    };

    private static final int CASES = 300;

    /** A book of 3 to 8 paragraphs, each of 4 to 25 words. */
    private static List<Paragraph> randomBook(Random random) {
        List<Paragraph> paragraphs = new ArrayList<>();
        int count = 3 + random.nextInt(6);
        for (int i = 0; i < count; i++) {
            Paragraph p = new Paragraph();
            p.id = "ru-" + (i + 1);
            StringBuilder text = new StringBuilder();
            int words = 4 + random.nextInt(22);
            for (int w = 0; w < words; w++) {
                text.append(w == 0 ? "" : " ").append(VOCABULARY[random.nextInt(VOCABULARY.length)]);
            }
            p.cyr = text.toString();
            paragraphs.add(p);
        }
        return paragraphs;
    }

    /**
     * The book read aloud, imperfectly: about one word in ten is dropped, one in ten replaced by another and one
     * in ten followed by an extra word, at irregular times that never go backwards.
     */
    private static List<Word> randomTranscript(Random random, List<Paragraph> book) {
        List<Word> words = new ArrayList<>();
        double time = random.nextDouble();
        for (Paragraph p : book) {
            for (String piece : p.cyr.split("\\s+")) {
                int roll = random.nextInt(10);
                if (roll == 0) {
                    continue;
                }
                String heard = roll == 1 ? VOCABULARY[random.nextInt(VOCABULARY.length)] : piece;
                time = add(words, heard, time, random);
                if (roll == 2) {
                    time = add(words, VOCABULARY[random.nextInt(VOCABULARY.length)], time, random);
                }
            }
        }
        return words;
    }

    private static double add(List<Word> words, String text, double time, Random random) {
        String norm = TextNormalizer.normalizeText(text);
        if (norm.isEmpty()) {
            return time;
        }
        Word w = new Word();
        w.word = text;
        w.norm = norm;
        w.start = time;
        w.end = time + 0.1 + random.nextDouble() * 0.4;
        words.add(w);
        return w.end + random.nextDouble() * 0.3;
    }

    private static Aligner.Result align(List<Paragraph> book, List<Word> words) {
        Map<String, Integer> ids = new HashMap<>();
        for (int i = 0; i < book.size(); i++) {
            ids.put(book.get(i).id, i);
        }
        Segment s = new Segment();
        s.id = "s001";
        s.audioFile = "a.mp3";
        s.startParagraph = book.get(0).id;
        s.contentStartParagraph = book.get(0).id;
        s.endParagraph = book.get(book.size() - 1).id;
        return Aligner.align(words, new ParagraphIndex(book, ids), s);
    }

    @Test
    void cuesFollowTheBookAndTheAudioForAnyBookAndTranscript() {
        int checked = 0;
        PrintStream stderr = System.err;
        System.setErr(new PrintStream(OutputStream.nullOutputStream())); // the aligner reports each run there
        try {
            checked = checkAll();
        } finally {
            System.setErr(stderr);
        }
        // the generator must produce mostly readable books, or the checks would prove nothing
        assertTrue(checked > CASES * 3, "only " + checked + " cues checked");
    }

    private static int checkAll() {
        int checked = 0;
        for (long seed = 0; seed < CASES; seed++) {
            Random random = new Random(seed);
            List<Paragraph> book = randomBook(random);
            List<Word> words = randomTranscript(random, book);
            double audioEnd = words.get(words.size() - 1).end;
            String where = "seed " + seed;

            Aligner.Result result = align(book, words);

            assertEquals(book.size(), result.totalParagraphs(), where);
            Map<String, Integer> position = new HashMap<>();
            for (int i = 0; i < book.size(); i++) {
                position.put(book.get(i).id, i);
            }
            int lastParagraph = -1;
            double lastEnd = 0;
            for (Cue cue : result.cues()) {
                checked++;
                String at = where + ", " + cue.paragraphId;
                // one cue per paragraph at most, in book order
                Integer index = position.get(cue.paragraphId);
                assertTrue(index != null && index > lastParagraph, at + ": paragraph order");
                lastParagraph = index;
                // the times lie inside the audio, run forward and never overlap the cue before
                assertTrue(cue.start >= 0 && cue.start <= cue.end && cue.end <= audioEnd + 0.001, at + ": times");
                assertTrue(cue.start >= lastEnd - 0.001, at + ": overlaps the cue before: " + cue.start + " < " + lastEnd);
                lastEnd = cue.end;
                // one start time per displayed word, none decreasing, all inside the cue
                int displayed = book.get(index).cyr.split("\\s+").length;
                assertEquals(displayed, cue.wordStarts.length, at + ": wordStarts length");
                for (int i = 0; i < cue.wordStarts.length; i++) {
                    assertTrue(cue.wordStarts[i] >= cue.start - 0.001 && cue.wordStarts[i] <= cue.end + 0.001,
                            at + ": word " + i + " outside the cue");
                    assertTrue(i == 0 || cue.wordStarts[i] >= cue.wordStarts[i - 1], at + ": word " + i + " before word " + (i - 1));
                }
                // the words heard are in the cue's own order
                for (int i = 1; i < cue.words.size(); i++) {
                    assertTrue(cue.words.get(i).start >= cue.words.get(i - 1).start, at + ": heard words out of order");
                }
            }
        }
        return checked;
    }
}
