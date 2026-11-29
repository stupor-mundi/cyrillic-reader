package org.stupormundi.link;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The contents of {@code links.json}. */
record LinksFile(String bookId, List<Link> links) {

    /**
     * Writes {@code links.json}, keeping the links of chunks that were not processed in this run, so the
     * book can be done segment by segment. Links are ordered by chunk (as in {@code chunkOrder}).
     */
    static void merge(Path path, String bookId, List<String> chunkOrder, Set<String> processedChunks,
                      List<Link> newLinks) throws IOException {
        List<Link> all = new ArrayList<>();
        if (Files.exists(path)) {
            LinksFile existing = Json.MAPPER.readValue(path.toFile(), LinksFile.class);
            if (existing.links() != null) {
                for (Link link : existing.links()) {
                    if (!processedChunks.contains(link.chunk())) {
                        all.add(link);
                    }
                }
            }
        }
        all.addAll(newLinks);
        Map<String, Integer> order = new java.util.HashMap<>();
        for (int i = 0; i < chunkOrder.size(); i++) {
            order.put(chunkOrder.get(i), i);
        }
        // A stable sort keeps the reading order of the links inside one chunk.
        all.sort(java.util.Comparator.comparingInt(l -> order.getOrDefault(l.chunk(), Integer.MAX_VALUE)));
        ObjectMapper pretty = Json.MAPPER.copy().enable(SerializationFeature.INDENT_OUTPUT);
        if (path.getParent() != null) {
            Files.createDirectories(path.getParent());
        }
        pretty.writeValue(path.toFile(), new LinksFile(bookId, all));
    }
}
