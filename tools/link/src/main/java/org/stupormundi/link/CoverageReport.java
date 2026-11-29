package org.stupormundi.link;

import java.util.List;

/** A short summary of a run: how much of the text the links cover at various score thresholds. */
final class CoverageReport {

    private static final double[] THRESHOLDS = {0.0, 0.5, 0.7, 0.85};

    private CoverageReport() {
    }

    static String format(List<ChunkLinker.Result> results) {
        int chunks = results.size();
        int failed = (int) results.stream().filter(ChunkLinker.Result::failed).count();
        int ruWords = results.stream().mapToInt(ChunkLinker.Result::ruWords).sum();
        int enWords = results.stream().mapToInt(ChunkLinker.Result::enWords).sum();
        int ruSentences = results.stream().mapToInt(ChunkLinker.Result::ruSentences).sum();
        int enSentences = results.stream().mapToInt(ChunkLinker.Result::enSentences).sum();
        List<Link> links = results.stream().flatMap(r -> r.links().stream()).toList();

        StringBuilder sb = new StringBuilder();
        sb.append(String.format("Chunks: %d (%d without a valid answer)%n", chunks, failed));
        sb.append(String.format("Sentences: %d Russian, %d English; words: %d Russian, %d English%n",
                ruSentences, enSentences, ruWords, enWords));
        sb.append(String.format("Links: %d (high %d, medium %d, low %d)%n", links.size(),
                count(links, "high"), count(links, "medium"), count(links, "low")));
        sb.append("Words covered by links with score at least:\n");
        for (double threshold : THRESHOLDS) {
            int ru = 0;
            int en = 0;
            for (Link link : links) {
                if (link.score() >= threshold) {
                    ru += link.ru().stream().mapToInt(Link.Range::wordCount).sum();
                    en += link.en().stream().mapToInt(Link.Range::wordCount).sum();
                }
            }
            sb.append(String.format("  %.2f: Russian %5.1f%%, English %5.1f%%%n", threshold,
                    percent(ru, ruWords), percent(en, enWords)));
        }
        return sb.toString();
    }

    private static long count(List<Link> links, String confidence) {
        return links.stream().filter(l -> l.confidence().equals(confidence)).count();
    }

    private static double percent(int part, int whole) {
        return whole == 0 ? 0 : 100.0 * part / whole;
    }
}
