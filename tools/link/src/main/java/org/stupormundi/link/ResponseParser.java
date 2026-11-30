package org.stupormundi.link;

import java.io.IOException;

/** Turns the model's reply text into an {@link AlignResponse}. */
final class ResponseParser {

    private ResponseParser() {
    }

    /**
     * Extracts the JSON object from the reply (from the first '{' to the last '}', which also drops any
     * code fences or prose around it) and parses it.
     *
     * @throws IllegalArgumentException if the reply is null or the JSON cannot be parsed
     */
    static AlignResponse parse(String text) {
        return parse(text, AlignResponse.class);
    }

    /** As {@link #parse(String)}, for any answer type. */
    static <T> T parse(String text, Class<T> type) {
        if (text == null) {
            throw new IllegalArgumentException("The model returned no text.");
        }
        String trimmed = text.trim();
        int start = trimmed.indexOf('{');
        int end = trimmed.lastIndexOf('}');
        String payload = start >= 0 && end > start ? trimmed.substring(start, end + 1) : trimmed;
        try {
            return Json.MAPPER.readValue(payload, type);
        } catch (IOException e) {
            throw new IllegalArgumentException("The reply is not valid JSON of the expected shape: " + e.getMessage(), e);
        }
    }
}
