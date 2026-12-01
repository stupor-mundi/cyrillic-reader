package org.stupormundi.epub2json;

import java.io.IOException;
import java.io.InputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.parser.Parser;

/** Opens an EPUB (a zip file) and returns its text documents in reading order, plus a little metadata. */
final class EpubReader {

    /** One content document of the book. */
    record EpubDoc(String path, String title, String landmark, String html) {
    }

    /** A whole book: metadata and the documents of the spine, in reading order. */
    record EpubBook(String title, String creator, String language, List<EpubDoc> docs) {
    }

    private EpubReader() {
    }

    static EpubBook read(Path file) throws IOException {
        try (ZipFile zip = new ZipFile(file.toFile())) {
            Document container = xml(readEntry(zip, "META-INF/container.xml"));
            Element rootfile = container.selectFirst("rootfile");
            if (rootfile == null || rootfile.attr("full-path").isEmpty()) {
                throw new IOException("Not an EPUB: META-INF/container.xml names no package file");
            }
            String opfPath = rootfile.attr("full-path");
            String opfDir = opfPath.contains("/") ? opfPath.substring(0, opfPath.lastIndexOf('/')) : "";
            Document opf = xml(readEntry(zip, opfPath));

            Map<String, Element> manifest = new HashMap<>();
            for (Element item : opf.select("manifest > item")) {
                manifest.put(item.attr("id"), item);
            }

            Map<String, String> titles = new HashMap<>();
            Map<String, String> landmarks = new HashMap<>();
            for (Element item : manifest.values()) {
                if (item.attr("properties").contains("nav")) {
                    readNav(xml(readEntry(zip, resolve(opfDir, item.attr("href")))), opfDir, item, titles, landmarks);
                } else if ("application/x-dtbncx+xml".equals(item.attr("media-type")) && titles.isEmpty()) {
                    readNcx(xml(readEntry(zip, resolve(opfDir, item.attr("href")))), opfDir, titles);
                }
            }

            List<EpubDoc> docs = new ArrayList<>();
            for (Element itemref : opf.select("spine > itemref")) {
                Element item = manifest.get(itemref.attr("idref"));
                if (item == null || !isMarkup(item.attr("media-type"))) {
                    continue;
                }
                String path = resolve(opfDir, item.attr("href"));
                String html = readEntry(zip, path);
                String landmark = landmarks.get(path);
                if (landmark == null) {
                    landmark = bodyEpubType(html);
                }
                docs.add(new EpubDoc(path, titles.get(path), landmark, html));
            }

            return new EpubBook(
                    metadata(opf, "dc:title"), metadata(opf, "dc:creator"), metadata(opf, "dc:language"), docs);
        }
    }

    private static boolean isMarkup(String mediaType) {
        return mediaType.equals("application/xhtml+xml") || mediaType.equals("text/html");
    }

    private static String metadata(Document opf, String tagName) {
        for (Element element : opf.getAllElements()) {
            if (element.tagName().equals(tagName)) {
                return element.text();
            }
        }
        return null;
    }

    /** Table of contents titles and landmark types from an EPUB 3 navigation document. */
    private static void readNav(
            Document nav, String opfDir, Element navItem, Map<String, String> titles, Map<String, String> landmarks) {
        String navDir = parentOf(resolve(opfDir, navItem.attr("href")));
        for (Element navElement : nav.select("nav")) {
            String type = navElement.attr("epub:type");
            for (Element a : navElement.select("a[href]")) {
                String target = resolve(navDir, a.attr("href"));
                if (type.contains("toc")) {
                    titles.putIfAbsent(target, a.text());
                } else if (type.contains("landmarks") && !a.attr("epub:type").isEmpty()) {
                    landmarks.putIfAbsent(target, a.attr("epub:type"));
                }
            }
        }
    }

    /** Table of contents titles from an EPUB 2 NCX file. */
    private static void readNcx(Document ncx, String opfDir, Map<String, String> titles) {
        for (Element navPoint : ncx.select("navPoint")) {
            Element label = navPoint.selectFirst("navLabel > text");
            Element content = navPoint.selectFirst("content");
            if (label != null && content != null) {
                titles.putIfAbsent(resolve(opfDir, content.attr("src")), label.text());
            }
        }
    }

    /** The {@code epub:type} of the body or of its first section, if the document declares one. */
    private static String bodyEpubType(String html) {
        Element body = xml(html).selectFirst("body");
        if (body == null) {
            return null;
        }
        if (!body.attr("epub:type").isEmpty()) {
            return body.attr("epub:type");
        }
        Element section = body.selectFirst("section");
        return section != null && !section.attr("epub:type").isEmpty() ? section.attr("epub:type") : null;
    }

    private static Document xml(String text) {
        return Jsoup.parse(text, "", Parser.xmlParser());
    }

    private static String readEntry(ZipFile zip, String path) throws IOException {
        ZipEntry entry = zip.getEntry(path);
        if (entry == null) {
            throw new IOException("Missing file in EPUB: " + path);
        }
        try (InputStream in = zip.getInputStream(entry)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /** Resolves a (possibly URL-encoded, possibly fragment-carrying) link against a folder inside the zip. */
    static String resolve(String dir, String href) {
        String clean = href.contains("#") ? href.substring(0, href.indexOf('#')) : href;
        clean = URLDecoder.decode(clean.replace("+", "%2B"), StandardCharsets.UTF_8);
        String joined = dir.isEmpty() ? clean : dir + "/" + clean;
        return Path.of("/" + joined).normalize().toString().substring(1);
    }

    private static String parentOf(String path) {
        return path.contains("/") ? path.substring(0, path.lastIndexOf('/')) : "";
    }
}
