package org.stupormundi.align;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Footnotes read aloud in place of a foreign passage, and finding where the body text starts. */
class NotesAndStartTest {

    @TempDir
    Path dir;

    private static Paragraph paragraph(String id, String cyr, Note... notes) {
        Paragraph p = new Paragraph();
        p.id = id;
        p.cyr = cyr;
        p.notes = List.of(notes);
        return p;
    }

    private static Note note(int at, String text) {
        Note n = new Note();
        n.at = at;
        n.text = text;
        return n;
    }

    /** One word per second. */
    private static List<Word> spoken(String text) {
        List<Word> words = new ArrayList<>();
        String[] parts = text.split(" ");
        for (int i = 0; i < parts.length; i++) {
            Word w = new Word();
            w.word = parts[i];
            w.start = i;
            w.end = i + 0.5;
            words.add(w);
        }
        return words;
    }

    private static Aligner.Result align(List<Word> words, NotesMode mode, Paragraph... paragraphs) {
        Map<String, Integer> ids = new java.util.HashMap<>();
        for (int i = 0; i < paragraphs.length; i++) {
            ids.put(paragraphs[i].id, i);
        }
        Segment s = new Segment();
        s.id = "s001";
        s.audioFile = "a.mp3";
        s.startParagraph = paragraphs[0].id;
        s.contentStartParagraph = paragraphs[0].id;
        s.endParagraph = paragraphs[paragraphs.length - 1].id;
        return Aligner.align(words, new ParagraphIndex(List.of(paragraphs), ids), s, mode);
    }

    // A French sentence that the narrator replaces by its Russian translation (the note), between Russian text.
    private static final String BOOK = "Он сказал Je vous avoue que je suis fatigué и ушёл домой.";
    private static final String NOTE = "Признаюсь вам что я очень устал";
    private static final String HEARD = "Он сказал признаюсь вам что я очень устал и ушёл домой";

    @Test
    void aSpokenNoteIsMatchedAtItsMarker() {
        Paragraph p = paragraph("p1", BOOK, note(BOOK.indexOf("fatigué") + "fatigué".length(), NOTE));
        Aligner.Result result = align(spoken(HEARD), NotesMode.SPOKEN, p);

        assertEquals(1, result.cues().size());
        Cue cue = result.cues().get(0);
        assertEquals(0.0, cue.start);
        assertEquals(10.5, cue.end);
        assertEquals(11, cue.words.size());
        // wordStarts has one time per displayed word and never decreases
        assertEquals(BOOK.split(" ").length, cue.wordStarts.length);
        for (int i = 1; i < cue.wordStarts.length; i++) {
            assertTrue(cue.wordStarts[i] >= cue.wordStarts[i - 1]);
        }
        // the Russian words after the passage get the times they are heard at
        assertEquals(8.0, cue.wordStarts[cue.wordStarts.length - 3]);
    }

    private static final String LONG_TRANSLATION = "Признаюсь вам что я очень устал сегодня и поэтому хочу домой "
            + "немедленно потому что дорога была длинная скучная холодная и тёмная совсем и никто не встретился";
    private static final String FRENCH = "Je vous avoue que je suis fatigué aujourd'hui";

    private static Paragraph longFrenchParagraph() {
        return paragraph("p1", "Он сказал " + FRENCH + " и ушёл.", note(10 + FRENCH.length(), LONG_TRANSLATION));
    }

    private static List<Word> longHeard() {
        return spoken("Он сказал " + LONG_TRANSLATION + " и ушёл");
    }

    @Test
    void withoutTheNoteTheWordsAfterALongSpokenTranslationGetTheWrongTimes() {
        int heardBefore = LONG_TRANSLATION.split(" ").length + 2; // "Он сказал" + the translation
        int andIndex = longFrenchParagraph().cyr.split(" ").length - 2; // the "и" before "ушёл."

        double withNote = align(longHeard(), NotesMode.SPOKEN, longFrenchParagraph()).cues().get(0).wordStarts[andIndex];
        assertEquals(heardBefore, withNote);

        // ignoring the note, that "и" pairs with an "и" inside the translation: the cue is wrong
        Aligner.Result ignored = align(longHeard(), NotesMode.IGNORED, longFrenchParagraph());
        assertTrue(ignored.cues().isEmpty() || ignored.cues().get(0).wordStarts[andIndex] != heardBefore);
    }

    @Test
    void autoTakesTheNotesWhenTheyExplainMoreOfTheTranscript() {
        Aligner.Result auto = align(longHeard(), NotesMode.AUTO, longFrenchParagraph());
        assertEquals(1, auto.cues().size());
        assertEquals(align(longHeard(), NotesMode.SPOKEN, longFrenchParagraph()).cues().get(0).words.size(),
                auto.cues().get(0).words.size());
    }

    @Test
    void autoLeavesNotesAloneWhenTheyAreNotRead() {
        Paragraph p = paragraph("p1", "Он сказал " + FRENCH + " и ушёл домой потом.", note(10 + FRENCH.length(), LONG_TRANSLATION));
        List<Word> words = spoken("Он сказал и ушёл домой потом");
        Aligner.Result auto = align(words, NotesMode.AUTO, p);
        assertEquals(6, auto.cues().get(0).words.size());
    }

    @Test
    void paragraphsWithoutNotesGiveTheSameCuesInEveryMode() {
        Paragraph p = paragraph("p1", "Мой отец служил при графе Минихе.");
        List<Word> words = spoken("Мой отец служил при графе Минихе");
        int spoken = align(words, NotesMode.SPOKEN, p).cues().get(0).words.size();
        assertEquals(spoken, align(words, NotesMode.IGNORED, p).cues().get(0).words.size());
        assertEquals(spoken, align(words, NotesMode.AUTO, p).cues().get(0).words.size());
    }

    @Test
    void wordOffsetCountsOnlyTheBooksOwnWords() {
        // the first spoken thing is the note (the book text starts with the unread French); the offset is
        // the number of the book's own words in front of the first pairing: the five French ones
        Paragraph p = paragraph("p1", "Je vous avoue que oui Вот так.", note("Je vous avoue que oui".length(), "Признаюсь да"));
        Aligner.Result result = align(spoken("Признаюсь да Вот так"), NotesMode.SPOKEN, p);
        assertEquals(5, result.cues().get(0).wordOffset);
        assertEquals(0.0, result.cues().get(0).start);
    }

    @Test
    void notesModeIsReadFromAlignJson() throws IOException {
        ObjectMapper mapper = new ObjectMapper();
        assertEquals(NotesMode.AUTO, InputLoader.loadNotesMode(mapper, dir.resolve("none.json")));
        Path config = dir.resolve("align.json");
        Files.writeString(config, "{\"notes\": \"spoken\"}", StandardCharsets.UTF_8);
        assertEquals(NotesMode.SPOKEN, InputLoader.loadNotesMode(mapper, config));
        Files.writeString(config, "{\"notes\": \"sometimes\"}", StandardCharsets.UTF_8);
        assertThrows(AlignException.class, () -> InputLoader.loadNotesMode(mapper, config));
    }

    @Test
    void aMisspeltSettingInAlignJsonIsAnErrorThatNamesIt() throws IOException {
        ObjectMapper mapper = new ObjectMapper();
        Path config = dir.resolve("align.json");
        Files.writeString(config, "{\"note\": \"spoken\"}", StandardCharsets.UTF_8);
        AlignException e = assertThrows(AlignException.class, () -> InputLoader.loadNotesMode(mapper, config));
        assertEquals("align.json: unknown setting \"note\". The only setting is \"notes\".", e.getMessage());

        Files.writeString(config, "{\"notes\": \"spoken\", \"extra\": 1}", StandardCharsets.UTF_8);
        assertThrows(AlignException.class, () -> InputLoader.loadNotesMode(mapper, config));

        Files.writeString(config, "[\"spoken\"]", StandardCharsets.UTF_8);
        assertThrows(AlignException.class, () -> InputLoader.loadNotesMode(mapper, config));

        Files.writeString(config, "{}", StandardCharsets.UTF_8);
        assertEquals(NotesMode.AUTO, InputLoader.loadNotesMode(mapper, config));
        Files.writeString(config, "", StandardCharsets.UTF_8);
        assertEquals(NotesMode.AUTO, InputLoader.loadNotesMode(mapper, config));
    }

    @Test
    void notesAreReadFromRuJson() throws IOException {
        Path ru = dir.resolve("ru.json");
        Files.writeString(ru, "{\"paragraphs\":[{\"id\":\"ru-1\",\"cyr\":\"Да.\",\"notes\":[{\"at\":3,\"text\":\"Yes\",\"src\":9}]},"
                + "{\"id\":\"ru-2\",\"cyr\":\"Нет.\"}]}", StandardCharsets.UTF_8);
        ParagraphIndex index = InputLoader.loadParagraphs(new ObjectMapper(), ru);
        assertEquals(1, index.paragraphs().get(0).notes.size());
        assertEquals(3, index.paragraphs().get(0).notes.get(0).at);
        assertEquals("Yes", index.paragraphs().get(0).notes.get(0).text);
        assertTrue(index.paragraphs().get(1).notes.isEmpty());
    }

    @Test
    void bodyStartIsTheLateCompleteMatchWhenThePreambleRepeatsTheFirstWords() {
        String[] book = {"мой", "отец", "служил"};
        String[] spoken = {"мой", "отец", "глава", "первая", "мой", "отец", "служил"};
        assertEquals(4, Aligner.bodyStart(book, spoken));
    }

    @Test
    void bodyStartIsZeroWhenNothingExplainsTheStart() {
        assertEquals(0, Aligner.bodyStart(new String[] {"alpha", "beta", "gamma", "delta"},
                new String[] {"один", "два", "три", "четыре", "пять"}));
    }

    @Test
    void aLoneChancePairingBeforeTheTextIsDropped() {
        int[] anchor = {-1, 7, -1, -1, 12, 13, 14};
        Aligner.dropLonePairsAtStart(anchor);
        assertEquals(-1, anchor[1]);
        assertEquals(12, anchor[4]);

        int[] close = {3, 4, 5};
        Aligner.dropLonePairsAtStart(close);
        assertEquals(3, close[0]);
    }
}
