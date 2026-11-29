package org.stupormundi.link;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Produces the links of one chunk: splits its paragraphs into sentences and aligns them. */
final class ChunkLinker {

    /** What happened to one chunk. {@code failed} is set when the model never gave a valid answer. */
    record Result(String chunkId, List<Link> links, int ruWords, int enWords,
                  int ruSentences, int enSentences, boolean failed) {
    }

    private final SentenceAligner aligner;
    private final Map<String, Inputs.RuParagraph> ruById;
    private final Map<String, Inputs.EnParagraph> enById;

    ChunkLinker(SentenceAligner aligner, Map<String, Inputs.RuParagraph> ruById, Map<String, Inputs.EnParagraph> enById) {
        this.aligner = aligner;
        this.ruById = ruById;
        this.enById = enById;
    }

    List<Sentence> russianSentences(Inputs.ChunkEntry chunk) {
        List<Sentence> sentences = new ArrayList<>();
        for (String id : chunk.ru()) {
            Inputs.RuParagraph p = ruById.get(id);
            if (p == null) {
                throw new IllegalStateException("Chunk " + chunk.id() + " refers to unknown Russian paragraph " + id);
            }
            sentences.addAll(SentenceSplitter.split(id, p.cyr()));
        }
        return sentences;
    }

    List<Sentence> englishSentences(Inputs.ChunkEntry chunk) {
        List<Sentence> sentences = new ArrayList<>();
        for (String id : chunk.en()) {
            Inputs.EnParagraph p = enById.get(id);
            if (p == null) {
                throw new IllegalStateException("Chunk " + chunk.id() + " refers to unknown English paragraph " + id);
            }
            sentences.addAll(SentenceSplitter.split(id, p.text()));
        }
        return sentences;
    }

    Result link(Inputs.ChunkEntry chunk) throws IOException, InterruptedException {
        List<Sentence> ru = russianSentences(chunk);
        List<Sentence> en = englishSentences(chunk);
        int ruWords = ru.stream().mapToInt(Sentence::wordCount).sum();
        int enWords = en.stream().mapToInt(Sentence::wordCount).sum();
        if (ru.isEmpty() || en.isEmpty()) {
            return new Result(chunk.id(), List.of(), ruWords, enWords, ru.size(), en.size(), false);
        }
        List<Group> groups;
        if (ru.size() == 1 && en.size() == 1) {
            // Nothing to decide: one sentence on each side.
            groups = List.of(new Group(List.of(0), List.of(0), "high"));
        } else {
            try {
                groups = aligner.align(ru, en);
            } catch (IllegalArgumentException e) {
                System.err.println("Chunk " + chunk.id() + ": no valid answer, no links (" + e.getMessage() + ")");
                return new Result(chunk.id(), List.of(), ruWords, enWords, ru.size(), en.size(), true);
            }
        }
        return new Result(chunk.id(), LinkBuilder.build(chunk.id(), ru, en, groups),
                ruWords, enWords, ru.size(), en.size(), false);
    }
}
