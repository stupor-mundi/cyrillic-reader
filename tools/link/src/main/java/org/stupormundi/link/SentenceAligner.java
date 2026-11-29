package org.stupormundi.link;

import java.io.IOException;
import java.util.List;

/** Asks the model to group the sentences of one chunk, validating the answer. */
final class SentenceAligner {

    private static final int MAX_ATTEMPTS = 4;

    /** Appended to the prompt on the 2nd, 3rd and 4th attempt. */
    private static final String[] RETRY_MESSAGES = {
            "Your previous output was invalid. Output JSON only and obey all rules.",
            "INVALID OUTPUT. Every Russian number and every English number must appear exactly once, in increasing order across the groups. JSON only.",
            "CRITICAL: Output a single valid JSON object. List the Russian numbers 1..N and the English numbers 1..M each exactly once, in order. No exceptions."
    };

    private final LlmClient llm;

    SentenceAligner(LlmClient llm) {
        this.llm = llm;
    }

    /**
     * Returns the validated groups. A reply that fails to parse or validate is requested again with a
     * stricter message appended, up to {@value #MAX_ATTEMPTS} attempts in total; the last error is then thrown.
     */
    List<Group> align(List<Sentence> ru, List<Sentence> en) throws IOException, InterruptedException {
        String basePrompt = PromptBuilder.build(ru, en);
        IllegalArgumentException last = null;
        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            String prompt = attempt == 0 ? basePrompt : basePrompt + "\n\n" + RETRY_MESSAGES[attempt - 1] + "\n";
            try {
                return GroupValidator.validate(ResponseParser.parse(llm.complete(prompt)), ru.size(), en.size());
            } catch (IllegalArgumentException e) {
                System.err.println("  attempt " + (attempt + 1) + " rejected: " + e.getMessage());
                last = e;
            }
        }
        throw last;
    }
}
