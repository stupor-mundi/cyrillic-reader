package org.stupormundi.epub2json;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Connects each footnote marker ({@link NoteRef}) to the paragraph that holds its note: the paragraph (in the
 * same document, or in the file the link names) that carries the id the marker points to.
 */
final class NoteLinker {

    private NoteLinker() {
    }

    /** Sets {@link NoteRef#note} wherever the target is found; returns the number of markers linked. */
    static int link(BookSource book) {
        List<Paragraph> paragraphs = book.paragraphs;
        Map<String, Integer> byAnchor = new HashMap<>();
        for (int i = 0; i < paragraphs.size(); i++) {
            Paragraph p = paragraphs.get(i);
            if (p.anchorIds != null) {
                for (String id : p.anchorIds) {
                    byAnchor.putIfAbsent(key(p.doc, id), i);
                }
            }
        }
        Map<String, Integer> docByPath = new HashMap<>();
        for (BookSource.DocumentInfo d : book.documents) {
            docByPath.put(d.source + ":" + d.path, d.index);
        }

        int linked = 0;
        for (Paragraph p : paragraphs) {
            if (p.noteRefs == null) {
                continue;
            }
            for (NoteRef ref : p.noteRefs) {
                if (ref.to == null) {
                    continue;
                }
                int hash = ref.to.indexOf('#');
                String file = hash < 0 ? ref.to : ref.to.substring(0, hash);
                String id = decode(hash < 0 ? "" : ref.to.substring(hash + 1));
                if (id.isEmpty()) {
                    continue;
                }
                Integer doc = p.doc;
                if (!file.isEmpty()) {
                    BookSource.DocumentInfo from = book.documents.get(p.doc);
                    Path resolved = Path.of(from.path).resolveSibling(decode(file)).normalize();
                    doc = docByPath.get(from.source + ":" + resolved.toString().replace('\\', '/'));
                }
                Integer target = doc == null ? null : byAnchor.get(key(doc, id));
                if (target != null) {
                    ref.note = target;
                    linked++;
                }
            }
        }
        return linked;
    }

    private static String key(int doc, String id) {
        return doc + "#" + id;
    }

    private static String decode(String s) {
        try {
            return URLDecoder.decode(s.replace("+", "%2B"), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return s;
        }
    }
}
