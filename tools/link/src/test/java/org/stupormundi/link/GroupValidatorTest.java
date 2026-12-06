package org.stupormundi.link;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import org.junit.jupiter.api.Test;

class GroupValidatorTest {

    private static AlignResponse.RawGroup g(List<Integer> ru, List<Integer> en, String conf) {
        return new AlignResponse.RawGroup(ru, en, conf);
    }

    private static AlignResponse resp(AlignResponse.RawGroup... groups) {
        return new AlignResponse(List.of(groups));
    }

    @Test
    void acceptsAValidAnswerAndConvertsToZeroBased() {
        List<Group> groups = GroupValidator.validate(
                resp(g(List.of(1), List.of(1, 2), "high"), g(List.of(2, 3), List.of(3), "medium"), g(List.of(4), List.of(), "low")),
                4, 3);
        assertEquals(3, groups.size());
        assertEquals(List.of(0), groups.get(0).ru());
        assertEquals(List.of(0, 1), groups.get(0).en());
        assertEquals(List.of(1, 2), groups.get(1).ru());
        assertEquals(List.of(2), groups.get(1).en());
        assertEquals(List.of(), groups.get(2).en());
    }

    @Test
    void rejectsMissingSentences() {
        assertThrows(IllegalArgumentException.class, () -> GroupValidator.validate(
                resp(g(List.of(1), List.of(1), "high")), 2, 1));
        assertThrows(IllegalArgumentException.class, () -> GroupValidator.validate(
                resp(g(List.of(1), List.of(1), "high")), 1, 2));
    }

    @Test
    void rejectsDuplicatesGapsAndWrongOrder() {
        assertThrows(IllegalArgumentException.class, () -> GroupValidator.validate(
                resp(g(List.of(1), List.of(1), "high"), g(List.of(1), List.of(2), "high")), 2, 2));
        assertThrows(IllegalArgumentException.class, () -> GroupValidator.validate(
                resp(g(List.of(1), List.of(1), "high"), g(List.of(3), List.of(2), "high")), 3, 2));
        assertThrows(IllegalArgumentException.class, () -> GroupValidator.validate(
                resp(g(List.of(2), List.of(1), "high"), g(List.of(1), List.of(2), "high")), 2, 2));
        assertThrows(IllegalArgumentException.class, () -> GroupValidator.validate(
                resp(g(List.of(1, 3, 2), List.of(1), "high")), 3, 1));
    }

    @Test
    void rejectsEmptyGroupsAndBadConfidence() {
        assertThrows(IllegalArgumentException.class, () -> GroupValidator.validate(
                resp(g(List.of(), List.of(), "high"), g(List.of(1), List.of(1), "high")), 1, 1));
        assertThrows(IllegalArgumentException.class, () -> GroupValidator.validate(
                resp(g(List.of(1), List.of(1), "certain")), 1, 1));
        assertThrows(IllegalArgumentException.class, () -> GroupValidator.validate(
                resp(g(List.of(1), List.of(1), null)), 1, 1));
    }

    private static String problem(AlignResponse response, int ruCount, int enCount) {
        return assertThrows(IllegalArgumentException.class,
                () -> GroupValidator.validate(response, ruCount, enCount)).getMessage();
    }

    @Test
    void theMessageNamesTheGroupAndWhatWasWrongWithIt() {
        // The message goes back to the model in the retry prompt, so the numbers in it must be right.
        assertEquals("Group 2 is empty.", problem(
                resp(g(List.of(1), List.of(1), "high"), g(List.of(), List.of(), "high")), 1, 1));
        assertEquals("Group 3 has confidence 'certain', expected high, medium or low.", problem(
                resp(g(List.of(1), List.of(1), "high"), g(List.of(2), List.of(2), "low"), g(List.of(3), List.of(3), "certain")), 3, 3));
        assertEquals("Group 2: expected Russian sentence 2 next but found 3. Each Russian sentence must appear exactly once, in order.",
                problem(resp(g(List.of(1), List.of(1), "high"), g(List.of(3), List.of(2), "high")), 3, 2));
        assertEquals("Group 2: expected English sentence 2 next but found 5. Each English sentence must appear exactly once, in order.",
                problem(resp(g(List.of(1), List.of(1), "high"), g(List.of(2), List.of(5), "high")), 2, 5));
    }

    @Test
    void theMessageSaysWhereAnIncompleteAnswerStops() {
        assertEquals("Russian sentences 1..4 must all appear, but the answer stops at 2.",
                problem(resp(g(List.of(1, 2), List.of(1), "high")), 4, 1));
        assertEquals("English sentences 1..5 must all appear, but the answer stops at 3.",
                problem(resp(g(List.of(1), List.of(1, 2, 3), "high")), 1, 5));
    }

    @Test
    void aNullNumberInAGroupIsRejected() {
        List<Integer> withNull = new java.util.ArrayList<>();
        withNull.add(null);
        problem(resp(g(withNull, List.of(1), "high")), 1, 1);
    }

    @Test
    void rejectsNoGroups() {
        assertThrows(IllegalArgumentException.class, () -> GroupValidator.validate(new AlignResponse(List.of()), 1, 1));
        assertThrows(IllegalArgumentException.class, () -> GroupValidator.validate(new AlignResponse(null), 1, 1));
        assertThrows(IllegalArgumentException.class, () -> GroupValidator.validate(null, 1, 1));
    }

    @Test
    void treatsMissingSideAsEmpty() {
        List<Group> groups = GroupValidator.validate(
                resp(g(List.of(1), null, "low"), g(null, List.of(1), "low")), 1, 1);
        assertEquals(List.of(), groups.get(0).en());
        assertEquals(List.of(), groups.get(1).ru());
    }
}
