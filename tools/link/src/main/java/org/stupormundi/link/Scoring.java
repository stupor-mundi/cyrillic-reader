package org.stupormundi.link;

/**
 * The heuristic score of a link. It combines what the model said with a check of the lengths: a good
 * translation of a Russian passage is usually about as long as the Russian (English has more, shorter
 * words), so a very different length makes a link less trustworthy. The score is a ranking for the
 * reader's threshold, not a probability, and the constants are to be tuned by looking at the result.
 */
final class Scoring {

    /** Typical English words per Russian word in this book (median over its chunks). */
    static final double EXPECTED_RATIO = 1.27;

    private Scoring() {
    }

    static double confidenceValue(String confidence) {
        return switch (confidence) {
            case "high" -> 0.9;
            case "medium" -> 0.6;
            default -> 0.3;
        };
    }

    /** 1 when the lengths are as expected, falling towards 0 as they differ; short links are judged more leniently. */
    static double lengthPlausibility(int ruWords, int enWords) {
        if (ruWords <= 0 || enWords <= 0) {
            return 0;
        }
        double logRatio = Math.log(((double) enWords / ruWords) / EXPECTED_RATIO);
        double sigma = 0.3 + 1.0 / Math.sqrt(ruWords + enWords);
        return Math.exp(-0.5 * (logRatio / sigma) * (logRatio / sigma));
    }

    static double score(String confidence, int ruWords, int enWords) {
        return confidenceValue(confidence) * (0.5 + 0.5 * lengthPlausibility(ruWords, enWords));
    }
}
