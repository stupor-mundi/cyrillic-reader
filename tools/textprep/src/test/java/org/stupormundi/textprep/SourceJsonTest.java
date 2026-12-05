package org.stupormundi.textprep;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The epub2json input route: ru.src.json is used instead of ru.txt, and only body and heading are kept. */
class SourceJsonTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @TempDir
    Path dataDir;

    private static String source(String language, String... kindAndText) {
        StringBuilder sb = new StringBuilder("{\"format\":\"epub2json/1\",\"language\":\"" + language + "\",\"paragraphs\":[");
        for (int i = 0; i < kindAndText.length; i += 2) {
            sb.append(i > 0 ? "," : "").append("{\"text\":\"").append(kindAndText[i + 1]).append("\",\"kind\":\"")
                    .append(kindAndText[i]).append("\"}");
        }
        return sb.append("]}").toString();
    }

    private Path book(String ruSrc, String enTxt) throws IOException {
        Path book = Files.createDirectories(dataDir.resolve("book"));
        Files.writeString(book.resolve("ru.src.json"), ruSrc, StandardCharsets.UTF_8);
        Files.writeString(book.resolve("en.txt"), enTxt, StandardCharsets.UTF_8);
        Files.writeString(book.resolve("ru.txt"), "должен быть проигнорирован", StandardCharsets.UTF_8);
        return book;
    }

    @Test
    void footnotesLinkedInTheSourceBecomeNotesOfTheirParagraph() throws IOException {
        Path book = Files.createDirectories(dataDir.resolve("book"));
        Files.writeString(book.resolve("ru.src.json"), "{\"format\":\"epub2json/1\",\"language\":\"ru\",\"paragraphs\":["
                + "{\"text\":\"Он сказал привет.\",\"kind\":\"body\",\"refs\":1,\"noteRefs\":[{\"at\":3,\"to\":\"#n1\",\"note\":1}]},"
                + "{\"text\":\"↑ Перевод.\",\"kind\":\"note\"}]}", StandardCharsets.UTF_8);
        Files.writeString(book.resolve("en.txt"), "He said hello.", StandardCharsets.UTF_8);

        Main.main(new String[] {dataDir.toString(), "book"});

        JsonNode p = MAPPER.readTree(book.resolve("ru.json").toFile()).get("paragraphs").get(0);
        assertEquals(1, p.get("notes").size());
        assertEquals(3, p.get("notes").get(0).get("at").asInt());
        assertEquals("Перевод.", p.get("notes").get(0).get("text").asText());
        assertEquals(1, p.get("notes").get(0).get("src").asInt());
        assertFalse(MAPPER.readTree(book.resolve("en.json").toFile()).get("paragraphs").get(0).has("notes"));
    }

    @Test
    void keepsOnlyBodyAndHeadingAndRecordsSourceIndex() throws IOException {
        Path book = book(source("ru", "front", "Титул", "heading", "Глава I", "body", "Текст", "note", "↑ Заметка",
                "body", "Ещё текст", "back", "Об издании"), "Chapter I");
        Main.main(new String[] {dataDir.toString(), "book"});

        JsonNode ru = MAPPER.readTree(book.resolve("ru.json").toFile());
        JsonNode ps = ru.get("paragraphs");
        assertEquals(3, ps.size());
        assertEquals("Глава I", ps.get(0).get("cyr").asText());
        assertEquals("ru-000001", ps.get(0).get("id").asText());
        assertEquals("Glava I", ps.get(0).get("lat").asText());
        assertEquals(1, ps.get(0).get("src").asInt());
        assertEquals(2, ps.get(1).get("src").asInt());
        assertEquals("Ещё текст", ps.get(2).get("cyr").asText());
        assertEquals(4, ps.get(2).get("src").asInt());

        // English still comes from en.txt and has no src field
        JsonNode en = MAPPER.readTree(book.resolve("en.json").toFile());
        assertFalse(en.get("paragraphs").get(0).has("src"));
    }

    @Test
    void splitsLongParagraphsAndKeepsTheirSourceIndex() throws IOException {
        String longText = "Это очень длинное предложение. ".repeat(100).trim();
        Path book = book(source("ru", "body", "Короткий", "body", longText), "x");
        Main.main(new String[] {dataDir.toString(), "book"});

        JsonNode ps = MAPPER.readTree(book.resolve("ru.json").toFile()).get("paragraphs");
        assertTrue(ps.size() > 2);
        for (int i = 1; i < ps.size(); i++) {
            assertTrue(ps.get(i).get("cyr").asText().length() <= 1200);
            assertEquals(1, ps.get(i).get("src").asInt());
        }
    }

    @Test
    void headingsKeepTheirLevelAndNumber() throws IOException {
        Path book = Files.createDirectories(dataDir.resolve("b3"));
        Files.writeString(book.resolve("ru.src.json"), """
                {"format":"epub2json/1","paragraphs":[
                  {"text":"ЧАСТЬ ПЕРВАЯ.","kind":"heading","heading":{"level":"part","number":1}},
                  {"text":"I.","kind":"heading","heading":{"level":"chapter","number":1}},
                  {"text":"Что-то.","kind":"body"},
                  {"text":"Рамка","kind":"heading","heading":{"level":"heading"}}]}
                """, StandardCharsets.UTF_8);
        Files.writeString(book.resolve("en.txt"), "One", StandardCharsets.UTF_8);
        Main.main(new String[] {dataDir.toString(), "b3"});

        JsonNode ps = MAPPER.readTree(book.resolve("ru.json").toFile()).get("paragraphs");
        assertEquals("part", ps.get(0).get("heading").get("level").asText());
        assertEquals(1, ps.get(0).get("heading").get("number").asInt());
        assertEquals("chapter", ps.get(1).get("heading").get("level").asText());
        assertFalse(ps.get(2).has("heading"));
        assertEquals("heading", ps.get(3).get("heading").get("level").asText());
        assertFalse(ps.get(3).get("heading").has("number"));
    }

    @Test
    void aSplitHeadingKeepsTheHeadingOnlyOnItsFirstPart() throws IOException {
        String longText = "Это очень длинное предложение. ".repeat(100).trim();
        Path book = Files.createDirectories(dataDir.resolve("b4"));
        Files.writeString(book.resolve("ru.src.json"), "{\"format\":\"epub2json/1\",\"paragraphs\":[{\"text\":\""
                + longText + "\",\"kind\":\"heading\",\"heading\":{\"level\":\"chapter\"}}]}", StandardCharsets.UTF_8);
        Files.writeString(book.resolve("en.txt"), "One", StandardCharsets.UTF_8);
        Main.main(new String[] {dataDir.toString(), "b4"});

        JsonNode ps = MAPPER.readTree(book.resolve("ru.json").toFile()).get("paragraphs");
        assertTrue(ps.size() > 1);
        assertTrue(ps.get(0).has("heading"));
        assertFalse(ps.get(1).has("heading"));
    }

    @Test
    void textWithoutKindCountsAsBody() throws IOException {
        Path book = Files.createDirectories(dataDir.resolve("b2"));
        Files.writeString(book.resolve("ru.src.json"),
                "{\"format\":\"epub2json/1\",\"paragraphs\":[{\"text\":\"Один\"}]}", StandardCharsets.UTF_8);
        Files.writeString(book.resolve("en.txt"), "One", StandardCharsets.UTF_8);
        Main.main(new String[] {dataDir.toString(), "b2"});
        assertEquals(1, MAPPER.readTree(book.resolve("ru.json").toFile()).get("paragraphs").size());
    }

    @Test
    void rejectsAFileThatIsNotAnEpub2jsonFile() throws IOException {
        Path file = dataDir.resolve("x.json");
        Files.writeString(file, "{\"lang\":\"ru\",\"paragraphs\":[]}", StandardCharsets.UTF_8);
        assertThrows(IOException.class, () -> SourceJson.read(file));
    }
}
