package org.stupormundi.textprep;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class NoteMapperTest {

    private static NoteMapper.Note note(int at) {
        return new NoteMapper.Note(at, 9, "заметка");
    }

    @Test
    void unsplitTextKeepsPosition() {
        List<List<NoteMapper.Note>> mapped = NoteMapper.map("Один два", List.of(note(4)), List.of("Один два"));
        assertEquals(4, mapped.get(0).get(0).at());
    }

    @Test
    void removedCharactersBeforeTheMarkerShiftIt() {
        // a soft hyphen (invisible) is removed by the cleaner
        String raw = "Од\u00ADин два";
        List<List<NoteMapper.Note>> mapped = NoteMapper.map(raw, List.of(note(5)), List.of("Один два"));
        assertEquals(4, mapped.get(0).get(0).at());
    }

    @Test
    void aNoteGoesToThePartThatHoldsItsMarker() {
        String raw = "Первая часть. Вторая часть.";
        List<String> parts = List.of("Первая часть.", "Вторая часть.");
        List<List<NoteMapper.Note>> mapped = NoteMapper.map(raw, List.of(note(5), note(20)), parts);
        assertEquals(List.of(5), mapped.get(0).stream().map(NoteMapper.Note::at).toList());
        assertEquals(List.of(6), mapped.get(1).stream().map(NoteMapper.Note::at).toList());
    }

    @Test
    void aMarkerAtTheSplitPointStaysAtTheEndOfTheFirstPart() {
        List<List<NoteMapper.Note>> mapped =
                NoteMapper.map("Первая часть. Вторая часть.", List.of(note(13)), List.of("Первая часть.", "Вторая часть."));
        assertEquals(13, mapped.get(0).get(0).at());
        assertEquals(0, mapped.get(1).size());
    }
}
