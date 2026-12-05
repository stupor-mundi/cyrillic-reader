package org.stupormundi.textprep;

import java.util.ArrayList;
import java.util.List;

/**
 * Moves footnote positions from the source text of a paragraph to the text that ends up in {@code ru.json}: the
 * text is cleaned (which can remove characters) and long paragraphs are split, so an offset in the source is not
 * an offset in the output paragraph.
 */
final class NoteMapper {

    /** A note attached to a paragraph: the marker stood after {@code at} characters; {@code src} is the note's own source index. */
    record Note(int at, int src, String text) {
    }

    private NoteMapper() {
    }

    /**
     * @param raw   the source text of the paragraph
     * @param notes the notes with {@code at} counted in {@code raw}
     * @param parts the pieces the cleaned, trimmed text was split into (one piece if it was not split)
     * @return for each part, its notes with {@code at} counted in that part
     */
    static List<List<Note>> map(String raw, List<Note> notes, List<String> parts) {
        String cleanedFull = TextCleaner.clean(raw);
        int lead = cleanedFull.length() - cleanedFull.stripLeading().length();
        String cleaned = cleanedFull.trim();

        int[] starts = new int[parts.size()];
        int cursor = 0;
        for (int k = 0; k < parts.size(); k++) {
            int found = cleaned.indexOf(parts.get(k), cursor);
            starts[k] = found >= 0 ? found : cursor;
            cursor = starts[k] + parts.get(k).length();
        }

        List<List<Note>> result = new ArrayList<>();
        for (int k = 0; k < parts.size(); k++) {
            result.add(new ArrayList<>());
        }
        for (Note note : notes) {
            int prefix = TextCleaner.clean(raw.substring(0, Math.min(note.at(), raw.length()))).length();
            int at = Math.max(0, Math.min(prefix - lead, cleaned.length()));
            int k = 0;
            while (k < parts.size() - 1 && at > starts[k] + parts.get(k).length()) {
                k++;
            }
            int inPart = Math.max(0, Math.min(at - starts[k], parts.get(k).length()));
            result.get(k).add(new Note(inPart, note.src(), note.text()));
        }
        return result;
    }
}
