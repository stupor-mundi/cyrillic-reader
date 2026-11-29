package org.stupormundi.link;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Checks the model's answer for one chunk and converts it to 0-based {@link Group}s. */
final class GroupValidator {

    static final Set<String> CONFIDENCES = Set.of("high", "medium", "low");

    private GroupValidator() {
    }

    /**
     * The groups, taken in order, must list every Russian sentence number 1..ruCount exactly once in
     * increasing order, and likewise every English number 1..enCount. That also makes each group a run of
     * consecutive sentences. A group may have an empty side but not both, and its confidence must be one
     * of "high", "medium", "low".
     *
     * @throws IllegalArgumentException describing the first problem found
     */
    static List<Group> validate(AlignResponse response, int ruCount, int enCount) {
        if (response == null || response.groups() == null || response.groups().isEmpty()) {
            throw new IllegalArgumentException("No groups in the answer.");
        }
        List<Group> groups = new ArrayList<>();
        int nextRu = 1;
        int nextEn = 1;
        int number = 0;
        for (AlignResponse.RawGroup raw : response.groups()) {
            number++;
            List<Integer> ru = raw.ru() == null ? List.of() : raw.ru();
            List<Integer> en = raw.en() == null ? List.of() : raw.en();
            if (ru.isEmpty() && en.isEmpty()) {
                throw new IllegalArgumentException("Group " + number + " is empty.");
            }
            if (raw.confidence() == null || !CONFIDENCES.contains(raw.confidence())) {
                throw new IllegalArgumentException(
                        "Group " + number + " has confidence '" + raw.confidence() + "', expected high, medium or low.");
            }
            List<Integer> ru0 = new ArrayList<>();
            for (Integer n : ru) {
                if (n == null || n != nextRu) {
                    throw new IllegalArgumentException("Group " + number + ": expected Russian sentence " + nextRu
                            + " next but found " + n + ". Each Russian sentence must appear exactly once, in order.");
                }
                ru0.add(nextRu - 1);
                nextRu++;
            }
            List<Integer> en0 = new ArrayList<>();
            for (Integer n : en) {
                if (n == null || n != nextEn) {
                    throw new IllegalArgumentException("Group " + number + ": expected English sentence " + nextEn
                            + " next but found " + n + ". Each English sentence must appear exactly once, in order.");
                }
                en0.add(nextEn - 1);
                nextEn++;
            }
            groups.add(new Group(ru0, en0, raw.confidence()));
        }
        if (nextRu - 1 != ruCount) {
            throw new IllegalArgumentException("Russian sentences 1.." + ruCount + " must all appear, but the answer stops at "
                    + (nextRu - 1) + ".");
        }
        if (nextEn - 1 != enCount) {
            throw new IllegalArgumentException("English sentences 1.." + enCount + " must all appear, but the answer stops at "
                    + (nextEn - 1) + ".");
        }
        return groups;
    }
}
