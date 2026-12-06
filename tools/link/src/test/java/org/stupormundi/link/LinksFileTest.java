package org.stupormundi.link;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LinksFileTest {

    private static Link link(String chunk, int from) {
        return new Link(chunk, "sentence", 0.8, "high", 1.2,
                List.of(new Link.Range("ru-1", from, from + 3)), List.of(new Link.Range("en-1", from, from + 4)));
    }

    @Test
    void mergeKeepsLinksOfOtherChunksAndReplacesProcessedOnes(@TempDir Path dir) throws Exception {
        Path path = dir.resolve("links.json");
        List<String> order = List.of("c1", "c2", "c3");

        LinksFile.merge(path, "sentence", "book", order, Set.of("c1", "c3"), List.of(link("c1", 0), link("c3", 0)));
        LinksFile.merge(path, "sentence", "book", order, Set.of("c2", "c3"), List.of(link("c2", 0), link("c3", 10)));

        LinksFile read = Json.MAPPER.readValue(path.toFile(), LinksFile.class);
        assertEquals("book", read.bookId());
        assertEquals(List.of("c1", "c2", "c3"), read.links().stream().map(Link::chunk).toList());
        assertEquals(10, read.links().get(2).ru().get(0).from());
    }

    @Test
    void mergeCreatesTheFolderOfTheFile(@TempDir Path dir) throws Exception {
        Path path = dir.resolve("data/books/b/links.json");
        LinksFile.merge(path, "sentence", "book", List.of("c1"), Set.of("c1"), List.of(link("c1", 0)));
        assertEquals(true, Files.exists(path));
    }

    @Test
    void writtenFileHasTheDocumentedShape(@TempDir Path dir) throws Exception {
        Path path = dir.resolve("links.json");
        LinksFile.merge(path, "sentence", "book", List.of("c1"), Set.of("c1"), List.of(link("c1", 2)));
        var node = Json.MAPPER.readTree(Files.readString(path));
        var l = node.get("links").get(0);
        assertEquals("c1", l.get("chunk").asText());
        assertEquals("sentence", l.get("level").asText());
        assertEquals(0.8, l.get("score").asDouble());
        assertEquals("ru-1", l.get("ru").get(0).get("paragraphId").asText());
        assertEquals(2, l.get("ru").get(0).get("from").asInt());
        assertEquals(5, l.get("ru").get(0).get("to").asInt());
        assertEquals(6, l.get("en").get(0).get("to").asInt());
    }

    private static Link phrase(String chunk, int from) {
        return new Link(chunk, "phrase", 0.7, "high", 1.0,
                List.of(new Link.Range("ru-1", from, from + 1)), List.of(new Link.Range("en-1", from, from + 1)));
    }

    @Test
    void mergeByLevelKeepsCoarserLinksAndDropsFinerOnesOfProcessedChunks(@TempDir Path dir) throws Exception {
        Path path = dir.resolve("links.json");
        List<String> order = List.of("c1", "c2");
        LinksFile.merge(path, "sentence", "book", order, Set.of("c1", "c2"), List.of(link("c1", 0), link("c2", 0)));

        // Phrase level for c1 only: sentence links stay, phrase links are added.
        LinksFile.merge(path, "phrase", "book", order, Set.of("c1"), List.of(phrase("c1", 1)));
        LinksFile read = Json.MAPPER.readValue(path.toFile(), LinksFile.class);
        assertEquals(List.of("c1/sentence", "c1/phrase", "c2/sentence"),
                read.links().stream().map(l -> l.chunk() + "/" + l.level()).toList());

        // Phrase level again for c1 replaces its phrase links.
        LinksFile.merge(path, "phrase", "book", order, Set.of("c1"), List.of(phrase("c1", 5)));
        read = Json.MAPPER.readValue(path.toFile(), LinksFile.class);
        assertEquals(3, read.links().size());
        assertEquals(5, read.links().get(1).ru().get(0).from());

        // Sentence level again for c1 drops its (now stale) phrase links.
        LinksFile.merge(path, "sentence", "book", order, Set.of("c1"), List.of(link("c1", 0)));
        read = Json.MAPPER.readValue(path.toFile(), LinksFile.class);
        assertEquals(List.of("c1/sentence", "c2/sentence"),
                read.links().stream().map(l -> l.chunk() + "/" + l.level()).toList());
    }
}
