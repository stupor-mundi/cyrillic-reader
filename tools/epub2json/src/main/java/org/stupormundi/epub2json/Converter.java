package org.stupormundi.epub2json;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Reads EPUB and plain text files and builds the {@link BookSource}: blocks, then headings, then kinds. */
final class Converter {

    private Converter() {
    }

    /**
     * @param inputs   the files in reading order: {@code .epub} or {@code .txt} (for example volume 1, 2, 3, 4)
     * @param profile  how to read the headings
     * @param language language code to store, or null to take it from the first EPUB
     */
    static BookSource convert(List<Path> inputs, Profile profile, String language) throws IOException {
        return convert(inputs, profile, language, List.of());
    }

    /** As above, plus a labels (overlay) list that overrides the automatic kinds. */
    static BookSource convert(List<Path> inputs, Profile profile, String language, List<LabelRange> labels)
            throws IOException {
        BookSource book = new BookSource();
        List<Paragraph> blocks = new ArrayList<>();

        for (int s = 0; s < inputs.size(); s++) {
            Path file = inputs.get(s);
            book.sources.add(file.getFileName().toString());
            if (isText(file)) {
                BookSource.DocumentInfo info = newDocument(book, s, file.getFileName().toString());
                blocks.addAll(TxtReader.read(file, info.index, profile));
                continue;
            }

            EpubReader.EpubBook epub = EpubReader.read(file);
            if (s == 0) {
                book.title = epub.title();
                book.creator = epub.creator();
                book.language = epub.language();
            }
            for (EpubReader.EpubDoc doc : epub.docs()) {
                BookSource.DocumentInfo info = newDocument(book, s, doc.path());
                info.title = doc.title();
                info.landmark = doc.landmark();
                blocks.addAll(BlockExtractor.extract(doc.html(), info.index, profile.dropNoteRefs));
            }
        }
        if (language != null) {
            book.language = language;
        }
        book.paragraphs = HeadingDetector.detect(blocks, profile);
        Labeler.label(book, profile, labels);
        NoteLinker.link(book);
        return book;
    }

    static boolean isText(Path file) {
        return file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".txt");
    }

    private static BookSource.DocumentInfo newDocument(BookSource book, int source, String path) {
        BookSource.DocumentInfo info = new BookSource.DocumentInfo();
        info.index = book.documents.size();
        info.source = source;
        info.path = path;
        book.documents.add(info);
        return info;
    }
}
