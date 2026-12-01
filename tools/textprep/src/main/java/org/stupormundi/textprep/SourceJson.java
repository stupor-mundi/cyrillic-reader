package org.stupormundi.textprep;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Reads the paragraph file that {@code epub2json} writes ({@code ru.src.json} / {@code en.src.json}) and picks
 * the paragraphs that are text of the book: kind {@code body} or {@code heading}. The others (note, front, back,
 * other) stay in the source file but are left out of {@code ru.json} / {@code en.json}.
 */
final class SourceJson {

    private static final String FORMAT = "epub2json/1";
    private static final Set<String> KEPT_KINDS = Set.of("body", "heading");

    /** Where a paragraph came from: its index in the source file and, for a heading, its level and number. */
    record SourceRef(int src, String headingLevel, Integer headingNumber) {

        /** The same source paragraph without the heading (for the second and later parts of a split paragraph). */
        SourceRef withoutHeading() {
            return new SourceRef(src, null, null);
        }
    }

    /** The chosen paragraphs, where they came from, and how many were left out per kind. */
    record Selection(List<String> texts, List<SourceRef> sources, Map<String, Integer> leftOut, String language,
            int total) {
    }

    private SourceJson() {
    }

    static Selection read(Path file) throws IOException {
        JsonNode root = new ObjectMapper().readTree(file.toFile());
        if (root == null || !FORMAT.equals(root.path("format").asText())) {
            throw new IOException(file + " is not an " + FORMAT + " file (missing or other \"format\")");
        }
        JsonNode paragraphs = root.path("paragraphs");
        List<String> texts = new ArrayList<>();
        List<SourceRef> sources = new ArrayList<>();
        Map<String, Integer> leftOut = new LinkedHashMap<>();
        for (int i = 0; i < paragraphs.size(); i++) {
            JsonNode p = paragraphs.get(i);
            String kind = p.path("kind").asText("body");
            if (KEPT_KINDS.contains(kind)) {
                texts.add(p.path("text").asText());
                JsonNode heading = p.path("heading");
                String level = heading.hasNonNull("level") ? heading.get("level").asText() : null;
                Integer number = heading.hasNonNull("number") ? heading.get("number").asInt() : null;
                sources.add(new SourceRef(i, level, number));
            } else {
                leftOut.merge(kind, 1, Integer::sum);
            }
        }
        String language = root.hasNonNull("language") ? root.get("language").asText() : null;
        return new Selection(texts, sources, leftOut, language, paragraphs.size());
    }
}
