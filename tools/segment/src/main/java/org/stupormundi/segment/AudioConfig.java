package org.stupormundi.segment;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.exc.UnrecognizedPropertyException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Collectors;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Optional per-book settings for the audio files, read from {@code <bookId>/audio.json}:
 *
 * <pre>
 * { "order": { "pattern": "chast-(\\d+)-glava-(\\d+)" }, "unmatched": "error" }
 * </pre>
 *
 * <p>With {@code order.pattern}, the files are sorted by the whole numbers captured by the pattern's groups
 * (compared one group after the other, as numbers, so {@code glava-2} comes before {@code glava-10}). The
 * pattern is searched in the file name (not anchored). {@code unmatched} says what to do with an mp3 the
 * pattern does not match: {@code "error"} (the default) or {@code "ignore"}. Without a config, or without
 * {@code order}, files are sorted by file name.
 */
public class AudioConfig {

    public Order order;
    public String unmatched = "error";

    public static class Order {
        public String pattern;
    }

    /** The settings used when there is no {@code audio.json}: sort by file name. */
    static AudioConfig none() {
        return new AudioConfig();
    }

    /** Reads the file, or returns {@link #none()} if it does not exist. */
    static AudioConfig readOrNone(Path path) throws IOException {
        if (!Files.isRegularFile(path)) {
            return none();
        }
        ObjectMapper mapper = new ObjectMapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, true);
        AudioConfig config;
        try {
            config = mapper.readValue(path.toFile(), AudioConfig.class);
        } catch (UnrecognizedPropertyException e) {
            // A misspelt setting would otherwise be ignored, and the files sorted by name without a word of warning.
            String name = e.getPath().stream().map(r -> r.getFieldName()).collect(Collectors.joining("."));
            String allowed = e.getKnownPropertyIds().stream().map(Object::toString).sorted()
                    .map(k -> "\"" + k + "\"").collect(Collectors.joining(", "));
            throw new IllegalStateException(path + ": unknown setting \"" + name + "\". Allowed here: " + allowed, e);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read " + path + ": " + e.getMessage(), e);
        }
        config.validate(path);
        return config;
    }

    /** The compiled order pattern, or null if the files are sorted by name. */
    Pattern orderPattern() {
        return order == null || order.pattern == null ? null : Pattern.compile(order.pattern);
    }

    private void validate(Path path) {
        if (!"error".equals(unmatched) && !"ignore".equals(unmatched)) {
            throw new IllegalStateException(path + ": unmatched must be \"error\" or \"ignore\", not \"" + unmatched + "\"");
        }
        if (order != null && order.pattern != null) {
            Pattern p;
            try {
                p = Pattern.compile(order.pattern);
            } catch (PatternSyntaxException e) {
                throw new IllegalStateException(path + ": order.pattern is not a valid regular expression: "
                        + e.getMessage(), e);
            }
            if (p.matcher("").groupCount() < 1) {
                throw new IllegalStateException(path + ": order.pattern needs at least one capture group, "
                        + "for example \"chapter-(\\\\d+)\"");
            }
        }
    }
}
