package org.stupormundi.link;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Produces the phrase-level links of one chunk from its sentence-level links. */
final class PhraseLinker {

    /** Sentence links with fewer words than this on either side get no phrases: nothing to gain. */
    static final int MIN_WORDS = 8;

    /** A batch (one model call) holds sentence links up to about this many Russian words. */
    static final int MAX_BATCH_RU_WORDS = 220;

    private static final int MAX_ATTEMPTS = 4;

    private static final String[] RETRY_MESSAGES = {
            "Your previous output was invalid. Output JSON only and obey all rules.",
            "INVALID OUTPUT. Output a single JSON object with a \"links\" list as in the example. JSON only.",
            "CRITICAL: Output a single valid JSON object with a \"links\" list. No exceptions."
    };

    /** What happened to one chunk. {@code failedBatches} counts batches the model never answered validly. */
    record Result(String chunkId, List<Link> links, int units, int unitRuWords, int batches, int failedBatches,
                  PhraseResolver.Stats stats) {
    }

    private final LlmClient llm;
    private final Map<String, Inputs.RuParagraph> ruById;
    private final Map<String, Inputs.EnParagraph> enById;

    PhraseLinker(LlmClient llm, Map<String, Inputs.RuParagraph> ruById, Map<String, Inputs.EnParagraph> enById) {
        this.llm = llm;
        this.ruById = ruById;
        this.enById = enById;
    }

    /** The sentence links that are long enough to look inside, with their words. */
    List<PhraseUnit> units(List<Link> sentenceLinks) {
        List<PhraseUnit> units = new ArrayList<>();
        for (Link link : sentenceLinks) {
            if (!LinkBuilder.LEVEL_SENTENCE.equals(link.level())) {
                continue;
            }
            List<PhraseUnit.Word> ru = words(link.ru(), true);
            List<PhraseUnit.Word> en = words(link.en(), false);
            if (ru.size() >= MIN_WORDS && en.size() >= MIN_WORDS) {
                units.add(new PhraseUnit(link, ru, en));
            }
        }
        return units;
    }

    private List<PhraseUnit.Word> words(List<Link.Range> ranges, boolean russian) {
        List<PhraseUnit.Word> words = new ArrayList<>();
        for (Link.Range range : ranges) {
            String text = russian ? ruById.get(range.paragraphId()).cyr() : enById.get(range.paragraphId()).text();
            List<String> all = SentenceSplitter.words(text);
            for (int i = range.from(); i <= range.to(); i++) {
                words.add(new PhraseUnit.Word(range.paragraphId(), i, all.get(i)));
            }
        }
        return words;
    }

    static List<List<PhraseUnit>> batches(List<PhraseUnit> units) {
        List<List<PhraseUnit>> batches = new ArrayList<>();
        List<PhraseUnit> current = new ArrayList<>();
        int words = 0;
        for (PhraseUnit unit : units) {
            if (!current.isEmpty() && words + unit.ru().size() > MAX_BATCH_RU_WORDS) {
                batches.add(current);
                current = new ArrayList<>();
                words = 0;
            }
            current.add(unit);
            words += unit.ru().size();
        }
        if (!current.isEmpty()) {
            batches.add(current);
        }
        return batches;
    }

    Result link(String chunkId, List<Link> sentenceLinks) throws IOException, InterruptedException {
        List<PhraseUnit> units = units(sentenceLinks);
        List<List<PhraseUnit>> batches = batches(units);
        List<Link> links = new ArrayList<>();
        PhraseResolver.Stats stats = new PhraseResolver.Stats();
        int failed = 0;
        for (List<PhraseUnit> batch : batches) {
            PhraseResolver.Stats batchStats = new PhraseResolver.Stats();
            List<Link> batchLinks = request(chunkId, batch, batchStats);
            if (batchLinks == null) {
                failed++;
            } else {
                links.addAll(batchLinks);
                stats.add(batchStats);
            }
        }
        int unitRuWords = units.stream().mapToInt(u -> u.ru().size()).sum();
        return new Result(chunkId, links, units.size(), unitRuWords, batches.size(), failed, stats);
    }

    /** The links of one batch, or null if the model never gave a usable answer. */
    private List<Link> request(String chunkId, List<PhraseUnit> batch, PhraseResolver.Stats stats)
            throws IOException, InterruptedException {
        String basePrompt = PhrasePromptBuilder.build(batch);
        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            String prompt = attempt == 0 ? basePrompt : basePrompt + "\n\n" + RETRY_MESSAGES[attempt - 1] + "\n";
            try {
                PhraseResponse response = ResponseParser.parse(llm.complete(prompt), PhraseResponse.class);
                PhraseResolver.Stats attemptStats = new PhraseResolver.Stats();
                List<Link> links = PhraseResolver.resolve(chunkId, response, batch, attemptStats);
                stats.add(attemptStats);
                return links;
            } catch (IllegalArgumentException e) {
                System.err.println("  attempt " + (attempt + 1) + " rejected: " + e.getMessage());
            }
        }
        System.err.println("Chunk " + chunkId + ": a batch got no valid answer, no phrases for it");
        return null;
    }
}
