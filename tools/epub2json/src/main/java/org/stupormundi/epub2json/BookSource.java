package org.stupormundi.epub2json;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.ArrayList;
import java.util.List;

/** The output file: the paragraphs of one or more EPUB files, in reading order, plus where they came from. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class BookSource {

    public static final String FORMAT = "epub2json/1";

    public String format = FORMAT;

    public String language;

    public String title;

    public String creator;

    /** File names of the EPUB files, in the order given. */
    public List<String> sources = new ArrayList<>();

    public List<DocumentInfo> documents = new ArrayList<>();

    public List<Paragraph> paragraphs = new ArrayList<>();

    /** One XHTML document of an EPUB (usually one chapter, or the whole book). */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class DocumentInfo {
        public int index;

        /** Index into {@link BookSource#sources}. */
        public int source;

        /** Path inside the EPUB zip. */
        public String path;

        /** Title from the table of contents of the EPUB, if it lists this document. */
        public String title;

        /** What the EPUB says this document is, for example "copyright-page" or "bodymatter chapter". */
        public String landmark;
    }
}
