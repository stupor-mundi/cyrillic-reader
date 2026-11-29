package org.stupormundi.link;

import java.util.List;

/** The parts of the input JSON files this tool reads. Unknown properties are ignored. */
final class Inputs {

    private Inputs() {
    }

    /** A paragraph of {@code ru.json}. */
    record RuParagraph(String id, String cyr) {
    }

    /** The contents of {@code ru.json}. */
    record RuBook(List<RuParagraph> paragraphs) {
    }

    /** A paragraph of {@code en.json}. */
    record EnParagraph(String id, String text) {
    }

    /** The contents of {@code en.json}. */
    record EnBook(List<EnParagraph> paragraphs) {
    }

    /** One row of {@code chunks.json}. */
    record ChunkEntry(String id, List<String> ru, List<String> en) {
    }

    /** The contents of {@code chunks.json}. */
    record ChunksFile(List<ChunkEntry> chunks) {
    }

    /** One segment of {@code audio_index.json}. */
    record SegmentEntry(String id, String startParagraph, String endParagraph) {
    }

    /** The contents of {@code audio_index.json}. */
    record AudioIndex(List<SegmentEntry> segments) {
    }
}
