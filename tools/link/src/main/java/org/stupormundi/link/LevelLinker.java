package org.stupormundi.link;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Produces the links of one finer level (phrases, words) of one chunk, from the links of the level above
 * (the "parents", whose words are the units that are looked into). The levels differ in which parents are
 * worth looking into, the prompt and how the answer is checked; the rest is shared here.
 *
 * @param <R> the type the model's answer is parsed into
 */
abstract class LevelLinker<R> {

    private static final int MAX_ATTEMPTS = 4;

    private static final String[] RETRY_MESSAGES = {
            "Your previous output was invalid. Output JSON only and obey all rules.",
            "INVALID OUTPUT. Output a single JSON object as in the example. JSON only.",
            "CRITICAL: Output a single valid JSON object as in the example. No exceptions."
    };

    /** What happened to one chunk. {@code failedBatches} counts batches the model never answered validly. */
    record Result(String chunkId, List<Link> links, int units, int unitRuWords, int batches, int failedBatches,
                  PhraseResolver.Stats stats) {
    }

    private final LlmClient llm;
    private final Map<String, Inputs.RuParagraph> ruById;
    private final Map<String, Inputs.EnParagraph> enById;

    LevelLinker(LlmClient llm, Map<String, Inputs.RuParagraph> ruById, Map<String, Inputs.EnParagraph> enById) {
        this.llm = llm;
        this.ruById = ruById;
        this.enById = enById;
    }

    /** The level of the links that are looked into. */
    abstract String parentLevel();

    /** The level of the links made. */
    abstract String level();

    /** Whether a parent link with this many words on each side is worth looking into. */
    abstract boolean eligible(Link parent, int ruWords, int enWords);

    /** A batch (one model call) holds parents up to about this many Russian words. */
    abstract int maxBatchRuWords();

    abstract String prompt(List<PhraseUnit> batch);

    abstract Class<R> responseType();

    /** @throws IllegalArgumentException if the answer is unusable as a whole (the batch is then asked again) */
    abstract List<Link> resolve(String chunkId, R response, List<PhraseUnit> batch, PhraseResolver.Stats stats);

    /** The parent links worth looking into, with their words. */
    List<PhraseUnit> units(List<Link> parents) {
        List<PhraseUnit> units = new ArrayList<>();
        for (Link link : parents) {
            if (!parentLevel().equals(link.level())) {
                continue;
            }
            List<PhraseUnit.Word> ru = words(link.ru(), true);
            List<PhraseUnit.Word> en = words(link.en(), false);
            if (eligible(link, ru.size(), en.size())) {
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

    /** The batches (calls) the units are asked in. */
    List<List<PhraseUnit>> batchesOf(List<PhraseUnit> units) {
        return batches(units, maxBatchRuWords());
    }

    static List<List<PhraseUnit>> batches(List<PhraseUnit> units, int maxRuWords) {
        List<List<PhraseUnit>> batches = new ArrayList<>();
        List<PhraseUnit> current = new ArrayList<>();
        int words = 0;
        for (PhraseUnit unit : units) {
            if (!current.isEmpty() && words + unit.ru().size() > maxRuWords) {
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

    Result link(String chunkId, List<Link> parents) throws IOException, InterruptedException {
        List<PhraseUnit> units = units(parents);
        List<List<PhraseUnit>> batches = batchesOf(units);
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
        String basePrompt = prompt(batch);
        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            String prompt = attempt == 0 ? basePrompt : basePrompt + "\n\n" + RETRY_MESSAGES[attempt - 1] + "\n";
            try {
                R response = ResponseParser.parse(llm.complete(prompt), responseType());
                PhraseResolver.Stats attemptStats = new PhraseResolver.Stats();
                List<Link> links = resolve(chunkId, response, batch, attemptStats);
                stats.add(attemptStats);
                return links;
            } catch (IllegalArgumentException e) {
                System.err.println("  attempt " + (attempt + 1) + " rejected: " + e.getMessage());
            }
        }
        System.err.println("Chunk " + chunkId + ": a batch got no valid answer, no " + level() + " links for it");
        return null;
    }
}
