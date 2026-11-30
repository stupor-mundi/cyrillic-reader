package org.stupormundi.link;

import java.util.List;
import java.util.Map;

/** Produces the word-level links of one chunk from its phrase-level links. */
final class WordLinker extends LevelLinker<WordResponse> {

    /** Phrase links scoring below this are not looked into (the reader would not show them anyway). */
    static final double MIN_PARENT_SCORE = 0.6;

    /** Phrase links with fewer words than this on either side get no word links: the phrase is the anchor. */
    static final int MIN_WORDS = 3;

    /** A batch (one model call) holds phrase links up to about this many Russian words. */
    static final int MAX_BATCH_RU_WORDS = 120;

    WordLinker(LlmClient llm, Map<String, Inputs.RuParagraph> ruById, Map<String, Inputs.EnParagraph> enById) {
        super(llm, ruById, enById);
    }

    @Override
    String parentLevel() {
        return PhraseResolver.LEVEL_PHRASE;
    }

    @Override
    String level() {
        return WordResolver.LEVEL_WORD;
    }

    @Override
    boolean eligible(Link parent, int ruWords, int enWords) {
        return parent.score() >= MIN_PARENT_SCORE && ruWords >= MIN_WORDS && enWords >= MIN_WORDS;
    }

    @Override
    int maxBatchRuWords() {
        return MAX_BATCH_RU_WORDS;
    }

    @Override
    String prompt(List<PhraseUnit> batch) {
        return WordPromptBuilder.build(batch);
    }

    @Override
    Class<WordResponse> responseType() {
        return WordResponse.class;
    }

    @Override
    List<Link> resolve(String chunkId, WordResponse response, List<PhraseUnit> batch, PhraseResolver.Stats stats) {
        return WordResolver.resolve(chunkId, response, batch, stats);
    }
}
