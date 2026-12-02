package org.stupormundi.segment;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Lists the audio files of a book. */
final class AudioFiles {

    private AudioFiles() {
    }

    /** Returns the regular {@code .mp3} files (case-insensitive) in the directory, sorted by file name. */
    static List<Path> list(Path audioDir) throws IOException {
        return list(audioDir, AudioConfig.none());
    }

    /**
     * Returns the regular {@code .mp3} files in the order given by the config: by the numbers captured by
     * {@code order.pattern}, or by file name if there is no pattern.
     *
     * @throws IllegalStateException if a file does not match the pattern (and {@code unmatched} is
     *                               {@code "error"}), or two files get the same numbers
     */
    static List<Path> list(Path audioDir, AudioConfig config) throws IOException {
        List<Path> files;
        try (Stream<Path> stream = Files.list(audioDir)) {
            files = stream
                    .filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().toLowerCase().endsWith(".mp3"))
                    .sorted(Comparator.comparing(p -> p.getFileName().toString()))
                    .toList();
        }
        Pattern pattern = config.orderPattern();
        if (pattern == null) {
            warnIfNotNumericOrder(files);
            return files;
        }

        Map<Path, long[]> keys = new HashMap<>();
        List<Path> unmatched = new ArrayList<>();
        for (Path file : files) {
            Matcher m = pattern.matcher(file.getFileName().toString());
            if (!m.find()) {
                unmatched.add(file);
                continue;
            }
            long[] key = new long[m.groupCount()];
            for (int g = 1; g <= m.groupCount(); g++) {
                String text = m.group(g);
                try {
                    key[g - 1] = Long.parseLong(text);
                } catch (NumberFormatException e) {
                    throw new IllegalStateException("audio.json order.pattern group " + g + " matched '" + text
                            + "' in " + file.getFileName() + ", which is not a whole number");
                }
            }
            keys.put(file, key);
        }
        if (!unmatched.isEmpty() && "error".equals(config.unmatched)) {
            throw new IllegalStateException(unmatched.size() + " audio file(s) do not match order.pattern '"
                    + config.order.pattern + "', for example " + unmatched.get(0).getFileName()
                    + ". Fix the pattern or set \"unmatched\": \"ignore\" in audio.json.");
        }

        List<Path> ordered = files.stream()
                .filter(keys::containsKey)
                .sorted((a, b) -> compare(keys.get(a), keys.get(b)))
                .toList();
        for (int i = 1; i < ordered.size(); i++) {
            if (compare(keys.get(ordered.get(i - 1)), keys.get(ordered.get(i))) == 0) {
                throw new IllegalStateException("Two audio files get the same order numbers: "
                        + ordered.get(i - 1).getFileName() + " and " + ordered.get(i).getFileName());
            }
        }
        return ordered;
    }

    private static int compare(long[] a, long[] b) {
        return java.util.Arrays.compare(a, b);
    }

    /**
     * Plain file-name order puts {@code ch10} before {@code ch2}. Warns if that is what would happen, so the
     * author knows to add an {@code order.pattern} to {@code audio.json}.
     */
    private static void warnIfNotNumericOrder(List<Path> files) {
        List<Path> natural = files.stream()
                .sorted((a, b) -> naturalCompare(a.getFileName().toString(), b.getFileName().toString()))
                .toList();
        if (!natural.equals(files)) {
            System.err.println("Warning: sorted by file name, the audio files are not in numeric order (" + files.get(0)
                    .getFileName() + ", ... ). Add \"order\": {\"pattern\": ...} to audio.json to sort by the "
                    + "numbers in the names.");
        }
    }

    /** Compares names token by token: runs of digits as numbers, everything else as text. */
    private static int naturalCompare(String a, String b) {
        Matcher ma = TOKEN.matcher(a);
        Matcher mb = TOKEN.matcher(b);
        while (ma.find() && mb.find()) {
            String ta = ma.group();
            String tb = mb.group();
            boolean da = Character.isDigit(ta.charAt(0));
            boolean db = Character.isDigit(tb.charAt(0));
            int c;
            if (da && db) {
                c = new java.math.BigInteger(ta).compareTo(new java.math.BigInteger(tb));
            } else {
                c = ta.compareTo(tb);
            }
            if (c != 0) {
                return c;
            }
        }
        return a.compareTo(b);
    }

    private static final Pattern TOKEN = Pattern.compile("\\d+|\\D+");
}
