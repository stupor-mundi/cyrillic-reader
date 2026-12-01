package org.stupormundi.chapmap;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Finds, for every Russian chapter, the English paragraph where it starts.
 *
 * <p>Translators re-cut chapters, so the English headings cannot be used. Instead the Russian chapter start is
 * placed in the English text by (1) length: the English is about 1.1 times as long as the Russian, which gives a
 * rough position, and (2) content: the names and years (see {@link NameKeys}) in the text just before and just
 * after a candidate boundary must resemble those around the Russian chapter start. A dynamic program picks one
 * boundary per chapter, in increasing order, preferring boundaries whose chapter lengths keep the length ratio.
 * A chapter whose best boundary scores too low is reported as not found (English that covers only part of the
 * Russian ends that way).
 */
final class ChapterMatcher {

    /** How much text on each side of a boundary is compared (Russian characters). */
    static final int WINDOW_CHARS = 3000;
    /** Weight of the length-ratio penalty against the content score (which is 0 to 2). */
    static final double LENGTH_WEIGHT = 0.4;
    /** A start with a lower content score than this is reported as not found. */
    static final double MIN_SCORE = 0.25;
    /** Added to the content score of a boundary right after an English heading: translators mostly keep breaks. */
    static final double HEADING_BONUS = 0.3;
    /** The fine step needs similar paragraphing: the paragraph counts may differ by this factor at most. */
    static final double COMPARABLE_COUNT_RATIO = 1.4;
    /** Paragraphs on each side of a boundary compared by the fine step. */
    static final int FINE_PARAGRAPHS = 8;
    /** How many paragraphs the fine step may move a boundary in either direction. */
    static final int FINE_REACH = 12;
    /** A refined boundary within this many body paragraphs of an English heading moves onto the heading. */
    static final int SNAP_PARAGRAPHS = 3;
    /** Trailing chapters whose fit is below this are reported as not found (the English has ended). */
    static final double MIN_FIT = -0.55;
    /** Default English/Russian length ratio when it cannot be taken from the totals. */
    static final double DEFAULT_RATIO = 1.10;

    /**
     * One Russian chapter and where it starts in the English.
     *
     * @param ruIndex index of the Russian chapter heading paragraph
     * @param enIndex index of the English paragraph where the chapter starts, or -1 if not found
     * @param score content similarity of the two sides of the boundary, 0 to 2
     * @param margin score minus the best score of any boundary at least 1,500 characters away; small or
     *               negative means the choice is not clear
     * @param snapped whether the boundary was moved onto a nearby English heading
     * @param fit how well the paragraphs around the final boundary match in length and dialogue shape: the mean
     *            over the compared paragraph pairs of {@link #pairFit}; 0 is perfect, about -0.5 or lower is poor;
     *            NaN if the two texts are not paragraphed alike (then it says nothing)
     */
    record Match(int ruIndex, int enIndex, double score, double margin, double fit, boolean snapped) {
        boolean found() {
            return enIndex >= 0;
        }
    }

    record Result(double ratio, List<Match> matches) {
    }

    private static final double NEG = Double.NEGATIVE_INFINITY;

    private final List<Para> ru;
    private final List<Para> en;
    private final long[] ruCum;
    private final long[] enCum;
    private final List<Map<String, Integer>> ruKeys;
    private final List<Map<String, Integer>> enKeys;
    private final Map<String, Double> ruIdf;
    private final Map<String, Double> enIdf;
    private final int[] starts;
    private final List<Map<String, Integer>> ruBefore = new ArrayList<>();
    private final List<Map<String, Integer>> ruAfter = new ArrayList<>();

    private ChapterMatcher(List<Para> ru, List<Para> en, String level) {
        this.ru = ru;
        this.en = en;
        this.ruCum = cumulative(ru);
        this.enCum = cumulative(en);
        this.ruKeys = keysOf(ru);
        this.enKeys = keysOf(en);
        this.ruIdf = idf(ruKeys);
        this.enIdf = idf(enKeys);
        List<Integer> found = new ArrayList<>();
        for (int i = 0; i < ru.size(); i++) {
            if (level.equals(ru.get(i).headingLevel())) {
                found.add(i);
            }
        }
        if (found.isEmpty()) {
            throw new IllegalStateException("No Russian headings of level '" + level + "'");
        }
        this.starts = found.stream().mapToInt(Integer::intValue).toArray();
        for (int s : starts) {
            ruBefore.add(window(ruKeys, ruCum, s - 1, -1, WINDOW_CHARS));
            ruAfter.add(window(ruKeys, ruCum, s + 1, 1, WINDOW_CHARS));
        }
    }

    /**
     * @param level heading level of the Russian chapters, e.g. "chapter"
     * @param ratio English/Russian length ratio, or 0 to estimate it
     */
    static Result match(List<Para> ru, List<Para> en, String level, double ratio) {
        return new ChapterMatcher(ru, en, level).run(ratio);
    }

    private Result run(double ratioOption) {
        double ratio = ratioOption > 0 ? ratioOption : initialRatio();
        List<Match> matches = solve(ratio);
        if (ratioOption <= 0) {
            // Re-estimate the ratio from the chapters that were found, and solve again with it.
            for (int round = 0; round < 3; round++) {
                double better = measuredRatio(matches);
                if (better <= 0 || Math.abs(better - ratio) < 0.01) {
                    break;
                }
                ratio = better;
                matches = solve(ratio);
            }
        }
        return new Result(ratio, matches);
    }

    /** The ratio of the totals if that is plausible (the English covers the whole Russian), else the default. */
    private double initialRatio() {
        long ruSpan = ruCum[ru.size()] - ruCum[starts[0]];
        double fromTotals = ruSpan > 0 ? (double) enCum[en.size()] / ruSpan : 0;
        return fromTotals >= 0.85 && fromTotals <= 1.4 ? fromTotals : DEFAULT_RATIO;
    }

    private double measuredRatio(List<Match> matches) {
        Match first = null;
        Match last = null;
        for (Match m : matches) {
            if (m.found()) {
                if (first == null) {
                    first = m;
                }
                last = m;
            }
        }
        if (first == null || first == last) {
            return 0;
        }
        long ruLen = ruCum[last.ruIndex()] - ruCum[first.ruIndex()];
        long enLen = enCum[last.enIndex()] - enCum[first.enIndex()];
        return ruLen > 0 && enLen > 0 ? (double) enLen / ruLen : 0;
    }

    private List<Match> solve(double ratio) {
        int n = starts.length;
        long enWindow = Math.round(ratio * WINDOW_CHARS);
        long reach = Math.min(20000, Math.max(3000, Math.round(0.08 * enCum[en.size()])));
        // A start needs some English after it; in a short book that is less than half a window.
        long minTail = Math.min(enWindow / 2, enCum[en.size()] / 20);

        int[][] cand = new int[n][];
        double[][] score = new double[n][];
        double[][] bonus = new double[n][];
        for (int k = 0; k < n; k++) {
            double predicted = ratio * (ruCum[starts[k]] - ruCum[starts[0]]);
            List<Integer> list = new ArrayList<>();
            for (int b = 0; b < en.size(); b++) {
                if (!en.get(b).isHeading()
                        && Math.abs(enCum[b] - predicted) <= reach
                        && enCum[en.size()] - enCum[b] >= minTail) {
                    list.add(b);
                }
            }
            cand[k] = list.stream().mapToInt(Integer::intValue).toArray();
            score[k] = new double[cand[k].length];
            bonus[k] = new double[cand[k].length];
            for (int j = 0; j < cand[k].length; j++) {
                int b = cand[k][j];
                bonus[k][j] = b > 0 && en.get(b - 1).isHeading() ? HEADING_BONUS : 0;
                double after = cosine(ruAfter.get(k), ruIdf, window(enKeys, enCum, b, 1, enWindow), enIdf);
                double before = cosine(ruBefore.get(k), ruIdf, window(enKeys, enCum, b - 1, -1, enWindow), enIdf);
                score[k][j] = after + before;
            }
        }

        // dp[k][j]: best total for chapters 0..k with chapter k at candidate j; index cand[k].length is "not found".
        double[][] dp = new double[n][];
        int[][] back = new int[n][];
        for (int k = 0; k < n; k++) {
            int c = cand[k].length;
            dp[k] = new double[c + 1];
            back[k] = new int[c + 1];
            Arrays.fill(dp[k], NEG);
            Arrays.fill(back[k], -1);
            for (int j = 0; j < c; j++) {
                if (k == 0) {
                    dp[k][j] = score[k][j] + bonus[k][j];
                    continue;
                }
                long expected = Math.round(ratio * (ruCum[starts[k]] - ruCum[starts[k - 1]]));
                for (int p = 0; p < cand[k - 1].length; p++) {
                    if (dp[k - 1][p] == NEG || enCum[cand[k][j]] <= enCum[cand[k - 1][p]]) {
                        continue;
                    }
                    long enLen = enCum[cand[k][j]] - enCum[cand[k - 1][p]];
                    double penalty = Math.min(2.0, Math.abs(Math.log((enLen + 500.0) / (expected + 500.0))));
                    double total = dp[k - 1][p] + score[k][j] + bonus[k][j] - LENGTH_WEIGHT * penalty;
                    if (total > dp[k][j]) {
                        dp[k][j] = total;
                        back[k][j] = p;
                    }
                }
            }
            // "Not found" can follow anything, and only "not found" follows it.
            double bestBefore = NEG;
            int bestState = -1;
            if (k == 0) {
                bestBefore = 0;
            } else {
                for (int p = 0; p < dp[k - 1].length; p++) {
                    if (dp[k - 1][p] > bestBefore) {
                        bestBefore = dp[k - 1][p];
                        bestState = p;
                    }
                }
            }
            if (bestBefore > NEG) {
                dp[k][c] = bestBefore + MIN_SCORE;
                back[k][c] = bestState;
            }
        }

        int[] state = new int[n];
        int best = 0;
        for (int s = 1; s < dp[n - 1].length; s++) {
            if (dp[n - 1][s] > dp[n - 1][best]) {
                best = s;
            }
        }
        for (int k = n - 1; k >= 0; k--) {
            state[k] = best;
            best = back[k][best];
        }

        int[] coarse = new int[n];
        for (int k = 0; k < n; k++) {
            coarse[k] = state[k] >= cand[k].length ? -1 : cand[k][state[k]];
        }
        boolean comparable = comparableParagraphing(coarse);

        List<Match> matches = new ArrayList<>();
        for (int k = 0; k < n; k++) {
            if (coarse[k] < 0) {
                matches.add(new Match(starts[k], -1, 0, 0, 0, false));
                continue;
            }
            int b = coarse[k];
            double chosen = score[k][state[k]];
            double other = 0;
            for (int j = 0; j < cand[k].length; j++) {
                if (Math.abs(enCum[cand[k][j]] - enCum[b]) >= 1500) {
                    other = Math.max(other, score[k][j]);
                }
            }
            int previous = -1;
            for (Match m : matches) {
                if (m.found()) {
                    previous = m.enIndex();
                }
            }
            boolean atHeading = bonus[k][state[k]] > 0;
            double[] fit = new double[1];
            int refined = b;
            if (comparable) {
                // A boundary at a heading is trusted; only others are moved by the paragraph shapes.
                refined = refine(starts[k], b, ratio, fit, atHeading ? 0 : FINE_REACH);
                if (refined <= previous) {
                    refined = b;
                    refine(starts[k], b, ratio, fit, 0);
                }
            } else {
                fit[0] = Double.NaN;
            }
            int snappedTo = atHeading ? headingBefore(b) : nearbyHeading(refined, previous);
            // A chapter heading just before the boundary belongs to the chapter.
            int start = snappedTo >= 0 ? snappedTo : refined;
            while (start > 0 && en.get(start - 1).isHeading()) {
                start--;
            }
            matches.add(new Match(starts[k], start, chosen, chosen - other, fit[0], snappedTo >= 0));
        }
        return dropFailedTail(matches);
    }

    /** Whether the Russian and English between the first and last chapter found have similar paragraph counts. */
    private boolean comparableParagraphing(int[] coarse) {
        int first = -1;
        int last = -1;
        for (int k = 0; k < coarse.length; k++) {
            if (coarse[k] >= 0) {
                if (first < 0) {
                    first = k;
                }
                last = k;
            }
        }
        if (first < 0 || first == last) {
            return false;
        }
        double ruCount = bodyCount(ru, starts[first], starts[last]);
        double enCount = bodyCount(en, coarse[first], coarse[last]);
        if (ruCount == 0 || enCount == 0) {
            return false;
        }
        double factor = Math.max(ruCount / enCount, enCount / ruCount);
        return factor <= COMPARABLE_COUNT_RATIO;
    }

    private static int bodyCount(List<Para> paragraphs, int from, int to) {
        int count = 0;
        for (int i = from; i < to; i++) {
            if (!paragraphs.get(i).isHeading()) {
                count++;
            }
        }
        return count;
    }

    /** The heading right before body paragraph {@code b} (the first of several in a row), or -1 if none. */
    private int headingBefore(int b) {
        int h = b - 1;
        return h >= 0 && en.get(h).isHeading() ? h : -1;
    }

    /**
     * Marks the last chapters as not found while their paragraph fit is poor (or, if the paragraphing is not
     * comparable, their score is low): the English has ended there.
     */
    private static List<Match> dropFailedTail(List<Match> matches) {
        List<Match> result = new ArrayList<>(matches);
        for (int k = result.size() - 1; k >= 0; k--) {
            Match m = result.get(k);
            boolean fits = Double.isNaN(m.fit()) ? m.score() >= 2 * MIN_SCORE : m.fit() >= MIN_FIT;
            if (m.found() && fits) {
                break;
            }
            result.set(k, new Match(m.ruIndex(), -1, 0, 0, 0, false));
        }
        return result;
    }

    /**
     * The index of the English heading whose first body paragraph is within {@link #SNAP_PARAGRAPHS} body
     * paragraphs of {@code boundary} (the nearest such heading), or -1. Headings at or before
     * {@code previousStart} are not considered.
     */
    private int nearbyHeading(int boundary, int previousStart) {
        int[] enBody = bodyIndexes(en);
        int boundaryPos = firstAfter(enBody, boundary - 1);
        int best = -1;
        int bestDistance = Integer.MAX_VALUE;
        for (int h = 0; h < en.size(); h++) {
            if (!en.get(h).isHeading() || h <= previousStart || h >= en.size() - 1) {
                continue;
            }
            int distance = Math.abs(firstAfter(enBody, h) - boundaryPos);
            if (distance <= SNAP_PARAGRAPHS && distance < bestDistance) {
                best = h;
                bestDistance = distance;
            }
        }
        return best;
    }

    /**
     * The fine step: moves the boundary {@code b} by up to {@link #FINE_REACH} body paragraphs to where the
     * paragraphs after and before the Russian chapter start fit best (pairwise, in order).
     *
     * @param fit receives the mean pair fit at the returned boundary
     */
    private int refine(int ruHeading, int b, double ratio, double[] fit) {
        return refine(ruHeading, b, ratio, fit, FINE_REACH);
    }

    private int refine(int ruHeading, int b, double ratio, double[] fit, int reach) {
        int[] ruBody = bodyIndexes(ru);
        int[] enBody = bodyIndexes(en);
        int rp = firstAfter(ruBody, ruHeading);
        int center = firstAfter(enBody, b - 1);
        double bestFit = Double.NEGATIVE_INFINITY;
        int bestPos = center;
        for (int q = Math.max(0, center - reach); q <= Math.min(enBody.length - 1, center + reach); q++) {
            double total = 0;
            int pairs = 0;
            for (int i = 0; i < FINE_PARAGRAPHS; i++) {
                if (rp + i < ruBody.length && q + i < enBody.length) {
                    total += pairFit(ru.get(ruBody[rp + i]).text(), en.get(enBody[q + i]).text(), ratio);
                    pairs++;
                }
                if (rp - 1 - i >= 0 && q - 1 - i >= 0) {
                    total += pairFit(ru.get(ruBody[rp - 1 - i]).text(), en.get(enBody[q - 1 - i]).text(), ratio);
                    pairs++;
                }
            }
            double mean = pairs == 0 ? Double.NEGATIVE_INFINITY : total / pairs;
            // On a tie keep the position nearest to the original one.
            if (mean > bestFit + 1e-9 || (Math.abs(mean - bestFit) <= 1e-9
                    && Math.abs(q - center) < Math.abs(bestPos - center))) {
                bestFit = mean;
                bestPos = q;
            }
        }
        fit[0] = bestFit == Double.NEGATIVE_INFINITY ? 0 : bestFit;
        return enBody[bestPos];
    }

    /**
     * How well a Russian and an English paragraph fit as a pair: minus the absolute log of the length ratio
     * relative to the expected one, and plus or minus 0.3 for both or only one starting with dialogue.
     */
    static double pairFit(String russian, String english, double ratio) {
        double lengths = -Math.abs(Math.log((english.length() + 30.0) / (ratio * russian.length() + 30.0)));
        boolean ruDialogue = russian.stripLeading().startsWith("—") || russian.stripLeading().startsWith("«");
        boolean enDialogue = english.stripLeading().startsWith("“") || english.stripLeading().startsWith("\"")
                || english.stripLeading().startsWith("‘");
        return lengths + (ruDialogue == enDialogue ? 0.3 : -0.3);
    }

    private static int[] bodyIndexes(List<Para> paragraphs) {
        return java.util.stream.IntStream.range(0, paragraphs.size())
                .filter(i -> !paragraphs.get(i).isHeading()).toArray();
    }

    /** The position in {@code body} of the first paragraph with an index greater than {@code index}. */
    private static int firstAfter(int[] body, int index) {
        int pos = Arrays.binarySearch(body, index);
        int p = pos >= 0 ? pos + 1 : -pos - 1;
        return Math.min(p, body.length - 1);
    }

    private static long[] cumulative(List<Para> paragraphs) {
        long[] cum = new long[paragraphs.size() + 1];
        for (int i = 0; i < paragraphs.size(); i++) {
            Para p = paragraphs.get(i);
            cum[i + 1] = cum[i] + (p.isHeading() ? 0 : p.text().length());
        }
        return cum;
    }

    private static List<Map<String, Integer>> keysOf(List<Para> paragraphs) {
        List<Map<String, Integer>> all = new ArrayList<>();
        for (Para p : paragraphs) {
            all.add(p.isHeading() ? Map.of() : NameKeys.keys(p.text()));
        }
        return all;
    }

    private static Map<String, Double> idf(List<Map<String, Integer>> keys) {
        Map<String, Integer> df = new HashMap<>();
        int n = 0;
        for (Map<String, Integer> k : keys) {
            n++;
            for (String key : k.keySet()) {
                df.merge(key, 1, Integer::sum);
            }
        }
        Map<String, Double> idf = new HashMap<>();
        for (Map.Entry<String, Integer> e : df.entrySet()) {
            idf.put(e.getKey(), Math.log(1.0 + (double) n / e.getValue()));
        }
        return idf;
    }

    /**
     * The summed keys of the paragraphs from {@code from} in direction {@code dir} (1 or -1), until at least
     * {@code chars} characters of text are covered.
     */
    private static Map<String, Integer> window(
            List<Map<String, Integer>> keys, long[] cum, int from, int dir, long chars) {
        Map<String, Integer> sum = new HashMap<>();
        long covered = 0;
        for (int i = from; i >= 0 && i < keys.size() && covered < chars; i += dir) {
            keys.get(i).forEach((key, count) -> sum.merge(key, count, Integer::sum));
            covered += cum[i + 1] - cum[i];
        }
        return sum;
    }

    private static double cosine(
            Map<String, Integer> a, Map<String, Double> idfA, Map<String, Integer> b, Map<String, Double> idfB) {
        double dot = 0;
        double normA = 0;
        double normB = 0;
        for (Map.Entry<String, Integer> e : a.entrySet()) {
            double wa = (1 + Math.log(e.getValue())) * idfA.get(e.getKey());
            normA += wa * wa;
            Integer countB = b.get(e.getKey());
            if (countB != null) {
                dot += wa * (1 + Math.log(countB)) * idfB.get(e.getKey());
            }
        }
        for (Map.Entry<String, Integer> e : b.entrySet()) {
            double wb = (1 + Math.log(e.getValue())) * idfB.get(e.getKey());
            normB += wb * wb;
        }
        return normA == 0 || normB == 0 ? 0 : dot / Math.sqrt(normA * normB);
    }
}
