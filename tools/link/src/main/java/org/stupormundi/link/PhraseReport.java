package org.stupormundi.link;

import java.util.List;

/** A short summary of a phrase-level run. */
final class PhraseReport {

    private PhraseReport() {
    }

    static String format(List<PhraseLinker.Result> results) {
        PhraseResolver.Stats stats = new PhraseResolver.Stats();
        int units = 0;
        int unitRuWords = 0;
        int batches = 0;
        int failedBatches = 0;
        int ruCovered = 0;
        int enCovered = 0;
        int phrases = 0;
        for (PhraseLinker.Result r : results) {
            stats.add(r.stats());
            units += r.units();
            unitRuWords += r.unitRuWords();
            batches += r.batches();
            failedBatches += r.failedBatches();
            for (Link link : r.links()) {
                phrases++;
                ruCovered += link.ru().stream().mapToInt(Link.Range::wordCount).sum();
                enCovered += link.en().stream().mapToInt(Link.Range::wordCount).sum();
            }
        }
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("Chunks: %d; sentence links looked into: %d (%d Russian words); batches: %d (%d failed)%n",
                results.size(), units, unitRuWords, batches, failedBatches));
        sb.append(String.format("Phrase pairs: %d proposed, %d kept (%d of them repaired from the echoed text), %d dropped%n",
                stats.proposed, stats.kept, stats.repaired, stats.dropped));
        sb.append(String.format("Phrases cover %.1f%% of the Russian words of those sentence links (average %.1f Russian words per phrase)%n",
                unitRuWords == 0 ? 0 : 100.0 * ruCovered / unitRuWords, phrases == 0 ? 0 : (double) ruCovered / phrases));
        sb.append(String.format("English words covered by phrases: %d%n", enCovered));
        return sb.toString();
    }
}
