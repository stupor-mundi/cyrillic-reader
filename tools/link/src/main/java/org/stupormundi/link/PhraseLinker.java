package org.stupormundi.link;

import java.util.List;
import java.util.Map;

/** Produces the phrase-level links of one chunk from its sentence-level links. */
final class PhraseLinker extends LevelLinker<PhraseResponse> {

    /** Sentence links with fewer words than this on either side get no phrases: nothing to gain. */
    static final int MIN_WORDS = 8;

    /** A batch (one model call) holds sentence links up to about this many Russian words. */
    static final int MAX_BATCH_RU_WORDS = 220;

    PhraseLinker(LlmClient llm, Map<String, Inputs.RuParagraph> ruById, Map<String, Inputs.EnParagraph> enById) {
        super(llm, ruById, enById);
    }

    @Override
    String parentLevel() {
        return LinkBuilder.LEVEL_SENTENCE;
    }

    @Override
    String level() {
        return PhraseResolver.LEVEL_PHRASE;
    }

    @Override
    boolean eligible(Link parent, int ruWords, int enWords) {
        return ruWords >= MIN_WORDS && enWords >= MIN_WORDS;
    }

    @Override
    int maxBatchRuWords() {
        return MAX_BATCH_RU_WORDS;
    }

    @Override
    String prompt(List<PhraseUnit> batch) {
        return PhrasePromptBuilder.build(batch);
    }

    @Override
    Class<PhraseResponse> responseType() {
        return PhraseResponse.class;
    }

    @Override
    List<Link> resolve(String chunkId, PhraseResponse response, List<PhraseUnit> batch, PhraseResolver.Stats stats) {
        return PhraseResolver.resolve(chunkId, response, batch, stats);
    }

    static List<List<PhraseUnit>> batches(List<PhraseUnit> units) {
        return batches(units, MAX_BATCH_RU_WORDS);
    }
}
