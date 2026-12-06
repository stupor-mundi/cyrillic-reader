package org.stupormundi.validate;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** What the checks found: errors (the data is wrong), warnings (probably wrong) and notes (just so you know). */
final class Findings {

    enum Severity { ERROR, WARNING, NOTE }

    /** `rule` names the kind of problem (many findings share one), `where` is the file and, if useful, the place in it. */
    record Finding(Severity severity, String rule, String where, String message) {}

    private final List<Finding> findings = new ArrayList<>();

    void error(String rule, String where, String message) {
        findings.add(new Finding(Severity.ERROR, rule, where, message));
    }

    void warning(String rule, String where, String message) {
        findings.add(new Finding(Severity.WARNING, rule, where, message));
    }

    void note(String rule, String where, String message) {
        findings.add(new Finding(Severity.NOTE, rule, where, message));
    }

    List<Finding> all() {
        return List.copyOf(findings);
    }

    long count(Severity severity) {
        return findings.stream().filter(f -> f.severity() == severity).count();
    }

    boolean hasErrors() {
        return count(Severity.ERROR) > 0;
    }

    /** The findings of one rule with the given severity, in order. */
    List<Finding> of(String rule) {
        return findings.stream().filter(f -> f.rule().equals(rule)).toList();
    }

    /**
     * A report grouped by rule, errors first. Each rule shows at most `perRule` findings and says how many more there
     * are, so a systematic problem does not bury the others.
     */
    String format(int perRule) {
        Map<String, List<Finding>> byRule = new LinkedHashMap<>();
        for (Severity severity : Severity.values()) {
            for (Finding f : findings) {
                if (f.severity() == severity) {
                    byRule.computeIfAbsent(severity + " " + f.rule(), k -> new ArrayList<>()).add(f);
                }
            }
        }
        StringBuilder out = new StringBuilder();
        for (Map.Entry<String, List<Finding>> entry : byRule.entrySet()) {
            List<Finding> group = entry.getValue();
            out.append(entry.getKey()).append(" (").append(group.size()).append(")\n");
            for (Finding f : group.subList(0, Math.min(perRule, group.size()))) {
                out.append("  ").append(f.where()).append(": ").append(f.message()).append('\n');
            }
            if (group.size() > perRule) {
                out.append("  ... and ").append(group.size() - perRule).append(" more\n");
            }
        }
        out.append(count(Severity.ERROR)).append(" errors, ")
            .append(count(Severity.WARNING)).append(" warnings, ")
            .append(count(Severity.NOTE)).append(" notes\n");
        return out.toString();
    }
}
