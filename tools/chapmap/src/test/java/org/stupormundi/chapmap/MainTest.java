package org.stupormundi.chapmap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** End to end: ru.json and en.json in, en_chapters.json out. */
class MainTest {

    @TempDir
    Path dataDir;

    private static String paragraphs(String textField, List<String[]> rows) {
        StringBuilder sb = new StringBuilder("{\"paragraphs\":[");
        for (int i = 0; i < rows.size(); i++) {
            String[] r = rows.get(i);
            sb.append(i > 0 ? "," : "").append("{\"id\":\"").append(r[0]).append("\",\"").append(textField)
                    .append("\":\"").append(r[1]).append('"');
            if (r.length > 2) {
                sb.append(",\"heading\":{\"level\":\"").append(r[2]).append("\",\"number\":1}");
            }
            sb.append('}');
        }
        return sb.append("]}").toString();
    }

    @Test
    void writesTheMappingFile() throws IOException {
        List<String[]> ru = new ArrayList<>();
        List<String[]> en = new ArrayList<>();
        String[][] pairs = {{"Борис", "Boris"}, {"Иван", "Ivan"}, {"Ольга", "Olga"}};
        for (int c = 0; c < 3; c++) {
            ru.add(new String[] {"ru-h" + c, "Глава " + (c + 1), "chapter"});
            en.add(new String[] {"en-h" + c, "CHAPTER " + (c + 1), "chapter"});
            for (int i = 0; i < 10; i++) {
                ru.add(new String[] {"ru-" + c + "-" + i,
                    "Тогда " + pairs[c][0] + " сказал " + pairs[(c + 1) % 3][0] + " о дороге домой и дальше"});
                en.add(new String[] {"en-" + c + "-" + i,
                    "Then " + pairs[c][1] + " told " + pairs[(c + 1) % 3][1] + " about the road home and on"});
            }
        }
        Path book = Files.createDirectories(dataDir.resolve("book"));
        Files.writeString(book.resolve("ru.json"), paragraphs("cyr", ru), StandardCharsets.UTF_8);
        Files.writeString(book.resolve("en.json"), paragraphs("text", en), StandardCharsets.UTF_8);

        Main.main(new String[] {dataDir.toString(), "book"});

        JsonNode out = new ObjectMapper().readTree(book.resolve("en_chapters.json").toFile());
        assertEquals("book", out.get("bookId").asText());
        assertEquals("chapter", out.get("level").asText());
        JsonNode chapters = out.get("chapters");
        assertEquals(3, chapters.size());
        for (int c = 0; c < 3; c++) {
            JsonNode ch = chapters.get(c);
            assertEquals("ru-h" + c, ch.get("ruStart").asText());
            assertEquals("en-h" + c, ch.get("enStart").asText());
            assertEquals("Глава " + (c + 1), ch.get("ruTitle").asText());
            assertEquals("CHAPTER " + (c + 1), ch.get("enHeading").asText());
            assertTrue(ch.has("score"));
        }
    }
}
