package org.stupormundi.link;

import java.util.List;

/** A short summary of a phrase-level or word-level run. */
final class PhraseReport {

    private PhraseReport() {
    }

    static String format(List<LevelLinker.Result> results, String parentLevel, String level) {
        PhraseResolver.Stats stats = new PhraseResolver.Stats();
        int units = 0;
        int unitRuWords = 0;
        int batches = 0;
        int failedBatches = 0;
        int ruCovered = 0;
        int enCovered = 0;
        int phrases = 0;
        for (LevelLinker.Result r : results) {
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
        sb.append(String.format("Chunks: %d; %s links looked into: %d (%d Russian words); batches: %d (%d failed)%n",
                results.size(), parentLevel, units, unitRuWords, batches, failedBatches));
        sb.append(String.format("%s links: %d proposed, %d kept (%d of them repaired from the echoed text), %d dropped%n",
                level, stats.proposed, stats.kept, stats.repaired, stats.dropped));
        sb.append(String.format("%s links cover %.1f%% of the Russian words of those %s links (average %.1f Russian words each)%n",
                level, unitRuWords == 0 ? 0 : 100.0 * ruCovered / unitRuWords, parentLevel,
                phrases == 0 ? 0 : (double) ruCovered / phrases));
        sb.append(String.format("English words covered: %d%n", enCovered));
        return sb.toString();
    }
}
