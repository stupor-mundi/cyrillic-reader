package org.stupormundi.validate;

import java.io.PrintStream;
import java.nio.file.Path;

/**
 * `java -jar validate.jar <dataDir> <bookId>`: checks the JSON files of a book and says what is wrong.
 * With `--status`: shows where the book stands in the pipeline instead.
 */
public final class Main {

    private static final int PER_RULE = 8;

    private Main() {}

    public static void main(String[] args) {
        System.exit(run(args, System.out, System.err));
    }

    /** Returns the exit code: 0 no errors (warnings and notes are fine), 1 errors found, 2 wrong usage. */
    static int run(String[] args, PrintStream out, PrintStream err) {
        boolean status = args.length == 3 && args[2].equals("--status");
        if (args.length != 2 && !status) {
            err.println("""
                Usage: java -jar validate.jar <dataDir> <bookId> [--status]

                Checks data/<bookId>/: ru.json, en.json, chunks.json, audio_index.json, links.json and cues/*.json,
                each against its JSON Schema, and the references between them. Changes nothing.
                With --status it checks nothing and instead shows where the book stands in the pipeline and which
                steps can be run next.
                Exit code: 0 no errors, 1 errors found, 2 wrong usage.""");
            return 2;
        }
        Path bookDir = Path.of(args[0]).resolve(args[1]);
        if (status) {
            out.print(StatusReport.format(bookDir, args[1]));
            return 0;
        }
        Findings findings = BookValidator.validate(bookDir, args[1]);
        out.println("Book " + args[1] + " (" + bookDir + ")");
        out.print(findings.format(PER_RULE));
        return findings.hasErrors() ? 1 : 0;
    }
}
