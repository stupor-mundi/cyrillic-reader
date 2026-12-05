package org.stupormundi.textprep;

import com.ibm.icu.text.Transliterator;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Builds the contents of {@code ru.json} and {@code en.json}.
 *
 * <p>Russian paragraphs have {@code id}, {@code cyr} and {@code lat}; English paragraphs have
 * {@code id} and {@code text}. IDs are {@code <lang>-NNNNNN}, counted from 1. When the paragraphs came from an
 * {@code epub2json} file, each also has {@code src}: the index of its paragraph in that file, and headings have
 * {@code heading} ({@code level}, and {@code number} when known). A paragraph with footnotes also has
 * {@code notes}: a list of {@code at} (the marker stood after that many characters of the paragraph text),
 * {@code text} (the note) and {@code src} (index of the note in the source file).
 */
final class ParagraphJson {

    private ParagraphJson() {
    }

    static Map<String, Object> build(Language language, List<String> paragraphs) {
        return build(language, paragraphs, null);
    }

    /** As above; {@code sources} (may be null) gives the {@code src} of each paragraph. */
    static Map<String, Object> build(
            Language language, List<String> paragraphs, List<SourceJson.SourceRef> sources) {
        Transliterator transliterator =
                language.transliterates() ? Transliterator.getInstance("Cyrillic-Latin") : null;

        List<Map<String, Object>> entries = new ArrayList<>();
        for (int i = 0; i < paragraphs.size(); i++) {
            String id = String.format("%s-%06d", language.code(), i + 1);
            String text = paragraphs.get(i);

            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("id", id);
            if (transliterator != null) {
                entry.put("cyr", text);
                entry.put("lat", transliterator.transliterate(text));
            } else {
                entry.put("text", text);
            }
            if (sources != null) {
                SourceJson.SourceRef ref = sources.get(i);
                entry.put("src", ref.src());
                if (ref.headingLevel() != null) {
                    Map<String, Object> heading = new LinkedHashMap<>();
                    heading.put("level", ref.headingLevel());
                    if (ref.headingNumber() != null) {
                        heading.put("number", ref.headingNumber());
                    }
                    entry.put("heading", heading);
                }
            }
            if (sources != null && !sources.get(i).notes().isEmpty()) {
                List<Map<String, Object>> notes = new ArrayList<>();
                for (NoteMapper.Note note : sources.get(i).notes()) {
                    Map<String, Object> n = new LinkedHashMap<>();
                    n.put("at", note.at());
                    n.put("text", note.text());
                    n.put("src", note.src());
                    notes.add(n);
                }
                entry.put("notes", notes);
            }
            entries.add(entry);
        }

        Map<String, Object> output = new LinkedHashMap<>();
        output.put("lang", language.code());
        output.put("paragraphs", entries);
        return output;
    }
}
