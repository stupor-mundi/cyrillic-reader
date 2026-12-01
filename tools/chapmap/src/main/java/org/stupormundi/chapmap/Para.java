package org.stupormundi.chapmap;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * One paragraph of {@code ru.json} or {@code en.json}: its id, its text, and its heading level if it is a heading.
 * A heading's text does not count as book text.
 */
record Para(String id, String text, String headingLevel) {

    boolean isHeading() {
        return headingLevel != null;
    }

    /** Reads the paragraphs of a {@code ru.json} (field {@code cyr}) or {@code en.json} (field {@code text}). */
    static List<Para> read(Path file, String textField) throws IOException {
        JsonNode root = new ObjectMapper().readTree(file.toFile());
        JsonNode array = root.get("paragraphs");
        if (array == null || !array.isArray() || array.isEmpty()) {
            throw new IllegalStateException(file + " contains no paragraphs");
        }
        List<Para> paragraphs = new ArrayList<>();
        for (JsonNode node : array) {
            JsonNode id = node.get("id");
            JsonNode text = node.get(textField);
            if (id == null || text == null) {
                throw new IllegalStateException(file + ": a paragraph has no id or no " + textField);
            }
            JsonNode level = node.path("heading").get("level");
            paragraphs.add(new Para(id.asText(), text.asText(), level == null ? null : level.asText()));
        }
        return paragraphs;
    }
}
