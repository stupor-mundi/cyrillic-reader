package org.stupormundi.epub2json;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads a plain text book (a Wikisource TXT export, a Gutenberg file, a hand-made {@code ru.txt}) into
 * paragraphs. Paragraphs are separated by empty lines. The cleaning is the same as in {@code textprep}:
 * footnote markers like {@code [12]}, invisible format characters and the BOM are removed, Unicode spaces
 * become plain spaces. Long paragraphs are not split here; that stays the job of {@code textprep}.
 */
final class TxtReader {

    private static final Pattern FOOTNOTE_MARKER = Pattern.compile("\\[\\d+\\]");
    private static final Pattern INVISIBLE_CHARS = Pattern.compile("[\\p{Cf}\\uFEFF]");
    private static final Pattern UNICODE_SPACE = Pattern.compile("\\p{Zs}");
    private static final Pattern PARAGRAPH_BREAK = Pattern.compile("\\n\\s*\\n+");
    private static final Pattern SPACES = Pattern.compile("\\s+");

    private TxtReader() {
    }

    static List<Paragraph> read(Path file, int docIndex, Profile profile) throws IOException {
        String content = Files.readString(file, StandardCharsets.UTF_8);
        return parse(content, docIndex, profile);
    }

    static List<Paragraph> parse(String content, int docIndex, Profile profile) {
        String text = INVISIBLE_CHARS.matcher(content).replaceAll("");
        text = UNICODE_SPACE.matcher(text).replaceAll(" ");
        text = text.replace("\r\n", "\n").replace("\r", "\n");

        boolean splitLines = "split".equals(profile.txtLines);
        List<Paragraph> result = new ArrayList<>();
        for (String raw : PARAGRAPH_BREAK.split(text)) {
            int refs = 0;
            if (profile.dropNoteRefs) {
                Matcher markers = FOOTNOTE_MARKER.matcher(raw);
                while (markers.find()) {
                    refs++;
                }
                raw = markers.reset().replaceAll("");
            }
            if (splitLines) {
                // refs are reported on the first line: the markers cannot be told apart per line cheaply
                for (String line : raw.split("\n")) {
                    refs = add(result, line, docIndex, refs);
                }
            } else {
                add(result, raw, docIndex, refs);
            }
        }
        return result;
    }

    /** Adds the paragraph if it has any text; returns the refs still to be reported. */
    private static int add(List<Paragraph> result, String raw, int docIndex, int refs) {
        String text = SPACES.matcher(raw).replaceAll(" ").trim();
        if (text.isEmpty()) {
            return refs;
        }
        Paragraph p = new Paragraph();
        p.text = text;
        p.doc = docIndex;
        p.refs = refs > 0 ? refs : null;
        result.add(p);
        return 0;
    }
}
