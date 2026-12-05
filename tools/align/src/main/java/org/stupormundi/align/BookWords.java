package org.stupormundi.align;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The words of a paragraph as they are matched against the transcript: the displayed words (whitespace-separated
 * spans of {@code cyr}, the same split the web reader uses) and, when notes are spoken, the words of each note
 * right after the span that ends at or after the note's marker.
 */
final class BookWords {

    /** A word to match. {@code span} is the index of the displayed word, or -1 for a word of a note. */
    record Entry(String folded, int span) {
        boolean isNote() {
            return span < 0;
        }
    }

    private static final Pattern SPAN = Pattern.compile("\\S+");

    private BookWords() {}

    static List<Entry> expand(String cyr, List<Note> notes) {
        List<Entry> entries = new ArrayList<>();
        List<Note> pending = new ArrayList<>(notes);
        addNotesUpTo(pending, 0, entries);
        Matcher m = SPAN.matcher(cyr == null ? "" : cyr);
        int span = 0;
        while (m.find()) {
            entries.add(new Entry(WordTimer.fold(m.group()), span++));
            addNotesUpTo(pending, m.end(), entries);
        }
        addNotesUpTo(pending, Integer.MAX_VALUE, entries);
        return entries;
    }

    private static void addNotesUpTo(List<Note> pending, int position, List<Entry> entries) {
        while (!pending.isEmpty() && pending.get(0).at <= position) {
            for (String word : WordTimer.spans(pending.remove(0).text)) {
                entries.add(new Entry(WordTimer.fold(word), -1));
            }
        }
    }
}
