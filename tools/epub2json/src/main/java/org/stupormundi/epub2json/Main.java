package org.stupormundi.epub2json;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Command line entry point: turns EPUB files into the paragraph JSON and reports what it found. */
public class Main {

    private static final String USAGE = """
        Usage: java -jar epub2json.jar [options] <book.epub|book.txt> [<more files> ...]

        Options:
          --out <file.json>    write the paragraph JSON here
          --profile <file>     heading rules for this book (see README); default: only markup headings
          --labels <file>      overlay of paragraph ranges and kinds that overrides the automatic labels (see README)
          --lang <code>        language to store (default: from the EPUB; text files have none)
          --inspect            also print the census (markup signals, heading candidates, notes ...)
          --strict             exit with status 2 if the checks gave warnings

        Several files are joined in the order given (for example volume 1, 2, 3, 4). A file ending in .txt is read as
        plain text (paragraphs separated by empty lines); anything else as an EPUB.
        Without --out nothing is written; the report is printed to standard output.

        Example:
          java -jar epub2json.jar --profile profiles/ru-part-roman.json --out ../../temp/ru.json vol1.epub
        """;

    public static void main(String[] args) {
        System.exit(run(args));
    }

    static int run(String[] args) {
        try {
            return runChecked(args);
        } catch (IOException | IllegalArgumentException e) {
            return fail(e.getMessage());
        }
    }

    private static int runChecked(String[] args) throws IOException {
        PrintStream stdout = new PrintStream(System.out, true, StandardCharsets.UTF_8);
        Path out = null;
        Path profilePath = null;
        Path labelsPath = null;
        String lang = null;
        boolean inspect = false;
        boolean strict = false;
        List<Path> epubs = new ArrayList<>();

        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--out" -> out = Path.of(requireValue(args, ++i));
                case "--profile" -> profilePath = Path.of(requireValue(args, ++i));
                case "--labels" -> labelsPath = Path.of(requireValue(args, ++i));
                case "--lang" -> lang = requireValue(args, ++i);
                case "--inspect" -> inspect = true;
                case "--strict" -> strict = true;
                case "-h", "--help" -> {
                    stdout.println(USAGE);
                    return 0;
                }
                default -> {
                    if (args[i].startsWith("--")) {
                        return fail("Unknown option " + args[i]);
                    }
                    epubs.add(Path.of(args[i]));
                }
            }
        }
        if (epubs.isEmpty()) {
            System.err.println(USAGE);
            return 1;
        }
        for (Path epub : epubs) {
            if (!Files.isRegularFile(epub)) {
                return fail("Input file not found: " + epub.toAbsolutePath());
            }
        }

        Profile profile = profilePath != null ? Profile.load(profilePath) : Profile.empty();
        List<LabelRange> labels = labelsPath != null ? Labeler.loadRanges(labelsPath) : List.of();
        BookSource book = Converter.convert(epubs, profile, lang, labels);
        List<String> warnings = SequenceChecker.check(book.paragraphs, profile.effectiveLevels());

        Report.summary(book, profile, warnings, stdout);
        if (inspect) {
            Report.census(book, stdout);
        }
        if (out != null) {
            write(out, book);
            stdout.println();
            stdout.println("Wrote " + out.toAbsolutePath());
        }
        return strict && !warnings.isEmpty() ? 2 : 0;
    }

    private static void write(Path out, BookSource book) throws IOException {
        ObjectMapper mapper = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);
        if (out.getParent() != null) {
            Files.createDirectories(out.getParent());
        }
        mapper.writeValue(Files.newBufferedWriter(out), book);
    }

    private static String requireValue(String[] args, int i) {
        if (i >= args.length) {
            throw new IllegalArgumentException("Missing value after " + args[i - 1]);
        }
        return args[i];
    }

    private static int fail(String message) {
        System.err.println("Error: " + message);
        return 1;
    }
}
