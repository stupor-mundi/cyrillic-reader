package org.stupormundi.validate;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Each test starts from a small book that is valid, breaks one thing in it, and expects exactly that to be reported.
 * The valid book must give no findings at all, so a check that fires on good data is caught too.
 */
class BookValidatorTest {

    @TempDir
    Path dataDir;

    private Path book;

    @BeforeEach
    void writeValidBook() throws IOException {
        book = dataDir.resolve("tiny");
        Files.createDirectories(book.resolve("cues"));
        Files.createDirectories(book.resolve("audio"));
        write("ru.json", """
            {"lang":"ru","paragraphs":[
              {"id":"ru-000001","cyr":"Один два три","lat":"Odin dva tri"},
              {"id":"ru-000002","cyr":"Четыре пять","lat":"Chetyre pyat"}]}""");
        write("en.json", """
            {"lang":"en","paragraphs":[
              {"id":"en-000001","text":"One two three"},
              {"id":"en-000002","text":"Four five"}]}""");
        write("chunks.json", """
            {"bookId":"tiny","chunks":[
              {"id":"c000001","ru":["ru-000001"],"en":["en-000001"]},
              {"id":"c000002","ru":["ru-000002"],"en":["en-000002"]}]}""");
        write("audio_index.json", """
            {"bookId":"tiny","segments":[
              {"id":"s001","title":"One","audioFile":"audio/s001.mp3","startParagraph":"ru-000001","contentStartParagraph":"ru-000001","endParagraph":"ru-000001"},
              {"id":"s002","title":"Two","audioFile":"audio/s002.mp3","startParagraph":"ru-000002","contentStartParagraph":"ru-000002","endParagraph":"ru-000002"}]}""");
        write("links.json", """
            {"bookId":"tiny","links":[
              {"chunk":"c000001","level":"sentence","score":0.9,"confidence":"high","lengthRatio":1.0,
               "ru":[{"paragraphId":"ru-000001","from":0,"to":2}],"en":[{"paragraphId":"en-000001","from":0,"to":2}]}]}""");
        write("cues/s001.json", """
            {"bookId":"tiny","audioFile":"audio/s001.mp3","cues":[
              {"paragraphId":"ru-000001","start":0.0,"end":3.0,"wordStarts":[0.0,1.0,2.0]}]}""");
        write("cues/s002.json", """
            {"bookId":"tiny","audioFile":"audio/s002.mp3","cues":[
              {"paragraphId":"ru-000002","start":0.0,"end":2.0,"wordStarts":[0.0,1.0]}]}""");
        Files.writeString(book.resolve("audio/s001.mp3"), "x");
        Files.writeString(book.resolve("audio/s002.mp3"), "x");
    }

    private void write(String name, String json) throws IOException {
        Files.writeString(book.resolve(name), json, StandardCharsets.UTF_8);
    }

    /** Replaces `from` by `to` in a file of the book; fails if `from` is not there, so a test cannot silently do nothing. */
    private void edit(String name, String from, String to) throws IOException {
        String text = Files.readString(book.resolve(name), StandardCharsets.UTF_8);
        assertTrue(text.contains(from), name + " does not contain " + from);
        write(name, text.replace(from, to));
    }

    private Findings validate() {
        return BookValidator.validate(book, "tiny");
    }

    private static void assertRule(Findings findings, Findings.Severity severity, String rule) {
        assertTrue(findings.of(rule).stream().anyMatch(f -> f.severity() == severity),
            "expected " + severity + " " + rule + " but got:\n" + findings.format(20));
    }

    private static void assertOnlyRule(Findings findings, Findings.Severity severity, String rule) {
        assertRule(findings, severity, rule);
        assertTrue(findings.all().stream().allMatch(f -> f.rule().equals(rule) || f.severity() == Findings.Severity.NOTE),
            "expected only " + rule + " but got:\n" + findings.format(20));
    }

    @Test
    void aValidBookHasNoFindings() {
        Findings findings = validate();
        assertEquals(0, findings.all().size(), findings.format(20));
    }

    @Test
    void aMissingBookFolderIsAnError() {
        Findings findings = BookValidator.validate(dataDir.resolve("nope"), "nope");
        assertRule(findings, Findings.Severity.ERROR, "file");
    }

    @Test
    void aMissingRequiredFileIsAnError() throws IOException {
        Files.delete(book.resolve("en.json"));
        assertRule(validate(), Findings.Severity.ERROR, "file");
    }

    @Test
    void aMissingOptionalFileIsOnlyANote() throws IOException {
        Files.delete(book.resolve("links.json"));
        Findings findings = validate();
        assertFalse(findings.hasErrors());
        assertRule(findings, Findings.Severity.NOTE, "file");
    }

    @Test
    void invalidJsonIsAnError() throws IOException {
        write("chunks.json", "{ not json");
        assertRule(validate(), Findings.Severity.ERROR, "file");
    }

    @Test
    void aWrongLanguageFieldBreaksTheSchema() throws IOException {
        edit("ru.json", "\"lang\":\"ru\"", "\"lang\":\"en\"");
        assertRule(validate(), Findings.Severity.ERROR, "schema ru");
    }

    @Test
    void anUnknownFieldBreaksTheSchema() throws IOException {
        edit("en.json", "\"id\":\"en-000001\",", "\"id\":\"en-000001\",\"extra\":1,");
        assertRule(validate(), Findings.Severity.ERROR, "schema en");
    }

    @Test
    void aLinkScoreAboveOneBreaksTheSchema() throws IOException {
        edit("links.json", "\"score\":0.9", "\"score\":1.5");
        assertRule(validate(), Findings.Severity.ERROR, "schema links");
    }

    @Test
    void aWrongLevelBreaksTheSchema() throws IOException {
        edit("links.json", "\"sentence\"", "\"clause\"");
        assertRule(validate(), Findings.Severity.ERROR, "schema links");
    }

    @Test
    void aSchemaFailureInOneFileDoesNotFloodTheOthersWithErrors() throws IOException {
        edit("ru.json", "\"lang\":\"ru\"", "\"lang\":\"xx\"");
        Findings findings = validate();
        assertTrue(findings.all().stream().allMatch(f -> f.rule().equals("schema ru") || f.severity() == Findings.Severity.NOTE),
            findings.format(20));
    }

    @Test
    void duplicateParagraphIdsAreAnError() throws IOException {
        edit("en.json", "en-000002", "en-000001");
        assertRule(validate(), Findings.Severity.ERROR, "duplicate id");
    }

    @Test
    void paragraphsOutOfOrderAreAnError() throws IOException {
        edit("ru.json", "ru-000002", "ru-000000");
        assertRule(validate(), Findings.Severity.ERROR, "paragraph order");
    }

    @Test
    void aNonBreakingSpaceIsCountedDifferentlyByToolsAndWebPage() throws IOException {
        edit("ru.json", "Один два три", "Один\u00a0два три");
        Findings findings = validate();
        assertRule(findings, Findings.Severity.WARNING, "whitespace");
    }

    @Test
    void aChunkNamingAnUnknownParagraphIsAnError() throws IOException {
        edit("chunks.json", "\"ru\":[\"ru-000001\"]", "\"ru\":[\"ru-000009\"]");
        assertRule(validate(), Findings.Severity.ERROR, "unknown paragraph");
    }

    @Test
    void aParagraphInTwoChunksIsAnError() throws IOException {
        edit("chunks.json", "\"ru\":[\"ru-000002\"]", "\"ru\":[\"ru-000001\",\"ru-000002\"]");
        assertRule(validate(), Findings.Severity.ERROR, "paragraph in two chunks");
    }

    @Test
    void chunksOutOfOrderAreAWarning() throws IOException {
        edit("chunks.json", "\"en\":[\"en-000001\"]", "\"en\":[\"en-000002\"]");
        edit("chunks.json", "\"en\":[\"en-000002\"]}]", "\"en\":[\"en-000001\"]}]");
        assertRule(validate(), Findings.Severity.WARNING, "chunk order");
    }

    @Test
    void paragraphsInNoChunkAreOnlyANote() throws IOException {
        write("chunks.json", "{\"bookId\":\"tiny\",\"chunks\":[{\"id\":\"c000001\",\"ru\":[\"ru-000001\"],\"en\":[\"en-000001\"]}]}");
        Findings findings = validate();
        assertFalse(findings.hasErrors(), findings.format(20));
        assertRule(findings, Findings.Severity.NOTE, "chunk coverage");
    }

    @Test
    void aChunksFileOfAnotherBookIsAnError() throws IOException {
        edit("chunks.json", "\"bookId\":\"tiny\"", "\"bookId\":\"other\"");
        assertOnlyRule(validate(), Findings.Severity.ERROR, "bookId");
    }

    @Test
    void aSegmentWithItsRangeBackwardsIsAnError() throws IOException {
        edit("audio_index.json", "\"startParagraph\":\"ru-000002\",\"contentStartParagraph\":\"ru-000002\",\"endParagraph\":\"ru-000002\"",
            "\"startParagraph\":\"ru-000002\",\"contentStartParagraph\":\"ru-000002\",\"endParagraph\":\"ru-000001\"");
        assertRule(validate(), Findings.Severity.ERROR, "segment range");
    }

    @Test
    void overlappingSegmentsAreAnError() throws IOException {
        edit("audio_index.json", "\"startParagraph\":\"ru-000002\",\"contentStartParagraph\":\"ru-000002\"",
            "\"startParagraph\":\"ru-000001\",\"contentStartParagraph\":\"ru-000001\"");
        assertRule(validate(), Findings.Severity.ERROR, "segment overlap");
    }

    @Test
    void aSegmentNamingAnUnknownParagraphIsAnError() throws IOException {
        edit("audio_index.json", "\"endParagraph\":\"ru-000001\"", "\"endParagraph\":\"ru-000077\"");
        assertRule(validate(), Findings.Severity.ERROR, "unknown paragraph");
    }

    @Test
    void aMissingAudioFileIsAWarning() throws IOException {
        Files.delete(book.resolve("audio/s002.mp3"));
        Findings findings = validate();
        assertFalse(findings.hasErrors());
        assertOnlyRule(findings, Findings.Severity.WARNING, "audio file");
    }

    @Test
    void anAudioFileGivenAsUrlIsNotLookedFor() throws IOException {
        edit("audio_index.json", "audio/s002.mp3", "https://example.org/s002.mp3");
        edit("cues/s002.json", "audio/s002.mp3", "https://example.org/s002.mp3");
        assertEquals(0, validate().all().size());
    }

    @Test
    void aLinkToAnUnknownChunkIsAnError() throws IOException {
        edit("links.json", "\"chunk\":\"c000001\"", "\"chunk\":\"c000099\"");
        assertRule(validate(), Findings.Severity.ERROR, "unknown chunk");
    }

    @Test
    void aLinkRangePastTheLastWordIsAnError() throws IOException {
        edit("links.json", "\"from\":0,\"to\":2}],\"en\"", "\"from\":0,\"to\":3}],\"en\"");
        assertRule(validate(), Findings.Severity.ERROR, "link range");
    }

    @Test
    void aLinkRangeRunningBackwardsIsAnError() throws IOException {
        edit("links.json", "\"from\":0,\"to\":2}],\"en\"", "\"from\":2,\"to\":1}],\"en\"");
        assertRule(validate(), Findings.Severity.ERROR, "link range");
    }

    @Test
    void aLinkRangeInAParagraphOfAnotherChunkIsAnError() throws IOException {
        edit("links.json", "\"paragraphId\":\"en-000001\"", "\"paragraphId\":\"en-000002\"");
        assertRule(validate(), Findings.Severity.ERROR, "link paragraph");
    }

    @Test
    void aRussianSideNamingAnEnglishParagraphIsAnError() throws IOException {
        edit("links.json", "\"paragraphId\":\"ru-000001\"", "\"paragraphId\":\"en-000001\"");
        assertRule(validate(), Findings.Severity.ERROR, "link language");
    }

    @Test
    void aCueFileForNoSegmentIsAnError() throws IOException {
        Files.move(book.resolve("cues/s002.json"), book.resolve("cues/s009.json"));
        assertRule(validate(), Findings.Severity.ERROR, "orphan cues");
    }

    @Test
    void segmentsWithoutCuesAreOnlyANote() throws IOException {
        Files.delete(book.resolve("cues/s002.json"));
        Findings findings = validate();
        assertFalse(findings.hasErrors());
        assertRule(findings, Findings.Severity.NOTE, "segments without cues");
    }

    @Test
    void aCueOutsideItsSegmentIsAnError() throws IOException {
        edit("cues/s001.json", "ru-000001", "ru-000002");
        assertRule(validate(), Findings.Severity.ERROR, "cue outside segment");
    }

    @Test
    void aCueForAnUnknownParagraphIsAnError() throws IOException {
        edit("cues/s001.json", "ru-000001", "ru-000050");
        assertRule(validate(), Findings.Severity.ERROR, "unknown paragraph");
    }

    @Test
    void aCueEndingBeforeItStartsIsAnError() throws IOException {
        edit("cues/s001.json", "\"start\":0.0,\"end\":3.0", "\"start\":4.0,\"end\":3.0");
        assertRule(validate(), Findings.Severity.ERROR, "cue time");
    }

    @Test
    void wordStartsOfTheWrongLengthAreAnError() throws IOException {
        edit("cues/s001.json", "[0.0,1.0,2.0]", "[0.0,1.0]");
        assertRule(validate(), Findings.Severity.ERROR, "word starts");
    }

    @Test
    void wordStartsGoingBackwardsAreAWarning() throws IOException {
        edit("cues/s001.json", "[0.0,1.0,2.0]", "[0.0,2.0,1.0]");
        assertOnlyRule(validate(), Findings.Severity.WARNING, "word starts order");
    }

    @Test
    void aCueFileOfAnotherAudioFileIsAWarning() throws IOException {
        edit("cues/s001.json", "audio/s001.mp3", "audio/other.mp3");
        assertOnlyRule(validate(), Findings.Severity.WARNING, "audio file");
    }

    // ---- audio.json and align.json (written by hand)

    @Test
    void validAudioAndAlignSettingsHaveNoFindings() throws IOException {
        write("audio.json", "{\"order\":{\"pattern\":\"chast-(\\\\d+)-glava-(\\\\d+)\"},\"unmatched\":\"ignore\"}");
        write("align.json", "{\"notes\":\"spoken\"}");
        Findings findings = validate();
        assertEquals(0, findings.all().size(), findings.format(20));
    }

    @Test
    void emptySettingsAreValid() throws IOException {
        write("audio.json", "{}");
        write("align.json", "{}");
        Findings findings = validate();
        assertEquals(0, findings.all().size(), findings.format(20));
    }

    @Test
    void aMisspeltAudioSettingBreaksTheSchema() throws IOException {
        write("audio.json", "{\"unmached\":\"ignore\"}");
        assertOnlyRule(validate(), Findings.Severity.ERROR, "schema audio");
    }

    @Test
    void anUnknownValueOfUnmatchedBreaksTheSchema() throws IOException {
        write("audio.json", "{\"unmatched\":\"skip\"}");
        assertOnlyRule(validate(), Findings.Severity.ERROR, "schema audio");
    }

    @Test
    void anOrderThatIsNotAnObjectBreaksTheSchema() throws IOException {
        write("audio.json", "{\"order\":\"chast-(\\\\d+)\"}");
        assertOnlyRule(validate(), Findings.Severity.ERROR, "schema audio");
    }

    @Test
    void anOrderPatternThatIsNotARegularExpressionIsAnError() throws IOException {
        write("audio.json", "{\"order\":{\"pattern\":\"chast-(\\\\d+\"}}");
        assertOnlyRule(validate(), Findings.Severity.ERROR, "order pattern");
    }

    @Test
    void anOrderPatternWithoutACaptureGroupIsAnError() throws IOException {
        write("audio.json", "{\"order\":{\"pattern\":\"chast-\\\\d+\"}}");
        assertOnlyRule(validate(), Findings.Severity.ERROR, "order pattern");
    }

    @Test
    void anUnknownNotesModeBreaksTheSchema() throws IOException {
        write("align.json", "{\"notes\":\"read\"}");
        assertOnlyRule(validate(), Findings.Severity.ERROR, "schema align");
    }

    @Test
    void anUnknownAlignSettingBreaksTheSchema() throws IOException {
        write("align.json", "{\"note\":\"spoken\"}");
        assertOnlyRule(validate(), Findings.Severity.ERROR, "schema align");
    }

    @Test
    void settingsThatAreNotJsonAreAnError() throws IOException {
        write("align.json", "{ not json");
        assertOnlyRule(validate(), Findings.Severity.ERROR, "file");
        write("align.json", "{}");
        write("audio.json", "[1,2]");
        assertOnlyRule(validate(), Findings.Severity.ERROR, "schema audio");
    }

    @Test
    void theReportLimitsHowManyFindingsOfOneRuleItShows() {
        Findings findings = new Findings();
        for (int i = 0; i < 12; i++) {
            findings.error("rule", "file", "problem " + i);
        }
        String report = findings.format(3);
        assertTrue(report.contains("ERROR rule (12)"));
        assertTrue(report.contains("problem 2"));
        assertFalse(report.contains("problem 3"));
        assertTrue(report.contains("... and 9 more"));
        assertTrue(report.contains("12 errors, 0 warnings, 0 notes"));
    }

    @Test
    void theCommandLineGivesExitCodesForCleanBrokenAndWrongUsage() throws IOException {
        assertEquals(0, run(dataDir.toString(), "tiny"));
        edit("ru.json", "\"lang\":\"ru\"", "\"lang\":\"en\"");
        assertEquals(1, run(dataDir.toString(), "tiny"));
        assertEquals(2, run(dataDir.toString()));
    }

    private static int run(String... args) {
        PrintStream sink = new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8);
        return Main.run(args, sink, sink);
    }
}
