package org.stupormundi.textprep;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Command line entry point: turns {@code ru.txt} and {@code en.txt} into {@code ru.json} and {@code en.json}. For a
 * language that has a {@code <lang>.src.json} (written by {@code epub2json}), that file is used instead of the
 * text file.
 */
public class Main {

    /** Paragraphs longer than this are split at natural boundaries. */
    private static final int MAX_PARAGRAPH_CHARS = 1200;

    private static final String USAGE = """
        Usage: java -jar textprep.jar <dataDir> <bookId>
        Reads ru.src.json / en.src.json (from epub2json) when present, else ru.txt / en.txt.
        Example: java -jar textprep.jar ../../data pushkin_kd
        """;

    public static void main(String[] args) {
        if (args.length != 2) {
            System.err.println(USAGE);
            System.exit(1);
        }
        String dataDir = args[0];
        String bookId = args[1];

        Path baseDir = Path.of(dataDir, bookId);
        processLanguage(Language.RU, baseDir);
        processLanguage(Language.EN, baseDir);
    }

    private static void processLanguage(Language language, Path baseDir) {
        String code = language.code();
        Path sourceJson = baseDir.resolve(code + ".src.json");
        Path outputPath = baseDir.resolve(code + ".json");
        Map<String, Object> output;
        if (Files.exists(sourceJson)) {
            output = fromSourceJson(language, sourceJson);
        } else {
            String content = readInput(baseDir.resolve(code + ".txt"));
            String cleaned = TextCleaner.clean(content);
            List<String> paragraphs = ParagraphSplitter.splitIntoParagraphs(cleaned, MAX_PARAGRAPH_CHARS);
            output = ParagraphJson.build(language, paragraphs);
        }
        writeOutput(outputPath, output);
    }

    /** Builds the output from an epub2json file: only body and heading paragraphs, long ones split. */
    private static Map<String, Object> fromSourceJson(Language language, Path sourceJson) {
        SourceJson.Selection selection;
        try {
            selection = SourceJson.read(sourceJson);
        } catch (IOException e) {
            System.err.println("Error: cannot read " + sourceJson.toAbsolutePath() + ": " + e.getMessage());
            System.exit(1);
            return null; // unreachable
        }
        String declared = selection.language();
        if (declared != null && !declared.toLowerCase(Locale.ROOT).startsWith(language.code())) {
            System.err.println("Error: " + sourceJson.getFileName() + " says language \"" + declared
                    + "\", expected \"" + language.code() + "\"");
            System.exit(1);
        }

        List<String> paragraphs = new ArrayList<>();
        List<SourceJson.SourceRef> sources = new ArrayList<>();
        for (int i = 0; i < selection.texts().size(); i++) {
            String cleaned = TextCleaner.clean(selection.texts().get(i)).trim();
            if (cleaned.isEmpty()) {
                continue;
            }
            SourceJson.SourceRef ref = selection.sources().get(i);
            List<String> parts = ParagraphSplitter.splitLongParagraph(cleaned, MAX_PARAGRAPH_CHARS);
            List<List<NoteMapper.Note>> notes = NoteMapper.map(selection.texts().get(i), ref.notes(), parts);
            for (int k = 0; k < parts.size(); k++) {
                paragraphs.add(parts.get(k));
                sources.add((k == 0 ? ref : ref.withoutHeading()).withNotes(notes.get(k)));
            }
        }
        System.out.println(language.code() + ": " + sourceJson.getFileName() + " -> " + paragraphs.size()
                + " paragraphs (from " + selection.texts().size() + " of " + selection.total()
                + " source paragraphs; left out: " + (selection.leftOut().isEmpty() ? "none" : selection.leftOut()) + ")");
        return ParagraphJson.build(language, paragraphs, sources);
    }

    private static String readInput(Path inputPath) {
        if (!Files.exists(inputPath)) {
            System.err.println("Error: input file not found: " + inputPath.toAbsolutePath());
            System.exit(1);
        }
        try {
            return Files.readString(inputPath, StandardCharsets.UTF_8);
        } catch (IOException e) {
            System.err.println("Error: cannot read input file " + inputPath.toAbsolutePath() + ": " + e.getMessage());
            System.exit(1);
            return null; // unreachable
        }
    }

    private static void writeOutput(Path outputPath, Map<String, Object> output) {
        ObjectMapper mapper = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);
        try {
            mapper.writeValue(Files.newBufferedWriter(outputPath, StandardCharsets.UTF_8), output);
        } catch (IOException e) {
            System.err.println("Error: cannot write output file " + outputPath.toAbsolutePath() + ": " + e.getMessage());
            System.exit(1);
        }
    }
}
