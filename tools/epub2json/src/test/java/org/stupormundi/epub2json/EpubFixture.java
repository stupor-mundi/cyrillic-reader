package org.stupormundi.epub2json;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Builds small EPUB files for tests, with invented text. */
final class EpubFixture {

    private static final String XHTML_HEAD =
            "<?xml version=\"1.0\" encoding=\"utf-8\"?><html xmlns=\"http://www.w3.org/1999/xhtml\" "
                    + "xmlns:epub=\"http://www.idpf.org/2007/ops\"><head><title>t</title>"
                    + "<style>p { color: red }</style></head><body>";

    private final Map<String, String> chapters = new LinkedHashMap<>();
    private String language = "ru";

    EpubFixture language(String language) {
        this.language = language;
        return this;
    }

    /** Adds a content document; {@code bodyHtml} goes inside the body. Documents keep the order added. */
    EpubFixture document(String name, String bodyHtml) {
        chapters.put(name, XHTML_HEAD + bodyHtml + "</body></html>");
        return this;
    }

    Path write(Path dir, String fileName) throws IOException {
        Path file = dir.resolve(fileName);
        try (OutputStream out = Files.newOutputStream(file); ZipOutputStream zip = new ZipOutputStream(out)) {
            put(zip, "mimetype", "application/epub+zip");
            put(zip, "META-INF/container.xml", """
                <?xml version="1.0"?>
                <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                  <rootfiles><rootfile full-path="OPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles>
                </container>""");

            StringBuilder manifest = new StringBuilder("<item id=\"nav\" href=\"nav.xhtml\" "
                    + "media-type=\"application/xhtml+xml\" properties=\"nav\"/>");
            StringBuilder spine = new StringBuilder();
            StringBuilder toc = new StringBuilder();
            int n = 0;
            for (String name : chapters.keySet()) {
                n++;
                manifest.append("<item id=\"d").append(n).append("\" href=\"").append(name)
                        .append("\" media-type=\"application/xhtml+xml\"/>");
                spine.append("<itemref idref=\"d").append(n).append("\"/>");
                toc.append("<li><a href=\"").append(name).append("\">Title of ").append(name).append("</a></li>");
                put(zip, "OPS/" + name, chapters.get(name));
            }
            put(zip, "OPS/content.opf", """
                <?xml version="1.0"?>
                <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
                  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:title>Test book</dc:title><dc:creator>An Author</dc:creator><dc:language>%s</dc:language>
                  </metadata>
                  <manifest>%s</manifest><spine>%s</spine>
                </package>""".formatted(language, manifest, spine));
            put(zip, "OPS/nav.xhtml", XHTML_HEAD + "<nav epub:type=\"toc\"><ol>" + toc + "</ol></nav></body></html>");
        }
        return file;
    }

    private static void put(ZipOutputStream zip, String name, String content) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(content.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }
}
