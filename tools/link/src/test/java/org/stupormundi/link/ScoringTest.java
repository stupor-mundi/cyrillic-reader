package org.stupormundi.link;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ScoringTest {

    @Test
    void expectedLengthIsFullyPlausible() {
        assertEquals(1.0, Scoring.lengthPlausibility(100, 127), 0.001);
    }

    @Test
    void plausibilityFallsAsLengthsDiffer() {
        double near = Scoring.lengthPlausibility(20, 28);
        double far = Scoring.lengthPlausibility(20, 60);
        double veryFar = Scoring.lengthPlausibility(20, 5);
        assertTrue(near > far && far > 0);
        assertTrue(near > veryFar && veryFar >= 0);
    }

    @Test
    void shortLinksAreJudgedMoreLeniently() {
        // The same 3x length ratio is less damning for 2 Russian words than for 40.
        assertTrue(Scoring.lengthPlausibility(2, 6) > Scoring.lengthPlausibility(40, 120));
    }

    @Test
    void emptySideHasNoPlausibility() {
        assertEquals(0, Scoring.lengthPlausibility(0, 5));
        assertEquals(0, Scoring.lengthPlausibility(5, 0));
    }

    @Test
    void scoreOrdersByConfidenceThenLength() {
        double high = Scoring.score("high", 20, 25);
        double medium = Scoring.score("medium", 20, 25);
        double low = Scoring.score("low", 20, 25);
        assertTrue(high > medium && medium > low);
        assertTrue(Scoring.score("high", 20, 25) > Scoring.score("high", 20, 80));
        assertTrue(high <= 0.9 && Scoring.score("high", 20, 80) >= 0.45 * 0.9 - 1e-9);
    }
}
