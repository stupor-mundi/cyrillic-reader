package org.stupormundi.segment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Characterization tests for {@link AudioFiles}. */
class AudioFilesTest {

    @TempDir
    Path audio;

    @Test
    void returnsOnlyMp3FilesSortedByName() throws IOException {
        Files.writeString(audio.resolve("02_b.MP3"), "");
        Files.writeString(audio.resolve("01_a.mp3"), "");
        Files.writeString(audio.resolve("notes.txt"), "");
        Files.createDirectories(audio.resolve("nested.mp3"));

        List<String> names = AudioFiles.list(audio).stream()
                .map(p -> p.getFileName().toString())
                .toList();

        assertEquals(List.of("01_a.mp3", "02_b.MP3"), names);
    }

    @Test
    void returnsAnEmptyListForAnEmptyDirectory() throws IOException {
        assertEquals(List.of(), AudioFiles.list(audio));
    }

    private void touch(String... names) throws IOException {
        for (String name : names) {
            Files.writeString(audio.resolve(name), "");
        }
    }

    private static AudioConfig config(String pattern, String unmatched) {
        AudioConfig c = new AudioConfig();
        c.order = new AudioConfig.Order();
        c.order.pattern = pattern;
        if (unmatched != null) {
            c.unmatched = unmatched;
        }
        return c;
    }

    private List<String> names(AudioConfig config) throws IOException {
        return AudioFiles.list(audio, config).stream().map(p -> p.getFileName().toString()).toList();
    }

    @Test
    void anOrderPatternSortsByTheCapturedNumbersOneGroupAfterTheOther() throws IOException {
        touch("x-tom-1-chast-1-glava-10.mp3", "x-tom-1-chast-1-glava-2.mp3", "x-tom-1-chast-2-glava-1.mp3",
                "x-tom-1-chast-1-glava-1.mp3");

        assertEquals(
                List.of("x-tom-1-chast-1-glava-1.mp3", "x-tom-1-chast-1-glava-2.mp3",
                        "x-tom-1-chast-1-glava-10.mp3", "x-tom-1-chast-2-glava-1.mp3"),
                names(config("chast-(\\d+)-glava-(\\d+)", null)));
    }

    @Test
    void aFileThatDoesNotMatchThePatternIsAnErrorByDefault() throws IOException {
        touch("ch-1.mp3", "cover.mp3");

        assertThrows(IllegalStateException.class, () -> names(config("ch-(\\d+)", null)));
    }

    @Test
    void unmatchedFilesCanBeIgnored() throws IOException {
        touch("ch-2.mp3", "ch-1.mp3", "cover.mp3");

        assertEquals(List.of("ch-1.mp3", "ch-2.mp3"), names(config("ch-(\\d+)", "ignore")));
    }

    @Test
    void twoFilesWithTheSameNumbersAreAnError() throws IOException {
        touch("ch-1.mp3", "ch-01.mp3");

        assertThrows(IllegalStateException.class, () -> names(config("ch-(\\d+)", null)));
    }

    @Test
    void withoutAPatternTheOrderIsStillByFileName() throws IOException {
        touch("ch-10.mp3", "ch-2.mp3");

        assertEquals(List.of("ch-10.mp3", "ch-2.mp3"), names(AudioConfig.none()));
    }

    @Test
    void aConfigFileIsReadAndCheckedAndMissingMeansNone() throws IOException {
        Path file = audio.resolve("audio.json");
        assertEquals(null, AudioConfig.readOrNone(file).order);

        Files.writeString(file, "{\"order\": {\"pattern\": \"ch-(\\\\d+)\"}}");
        assertEquals("ch-(\\d+)", AudioConfig.readOrNone(file).order.pattern);

        Files.writeString(file, "{\"order\": {\"pattern\": \"chapter\"}}");
        assertThrows(IllegalStateException.class, () -> AudioConfig.readOrNone(file));   // no capture group

        Files.writeString(file, "{\"order\": {\"pattern\": \"(\"}}");
        assertThrows(IllegalStateException.class, () -> AudioConfig.readOrNone(file));   // invalid regex

        Files.writeString(file, "{\"unmatched\": \"skip\"}");
        assertThrows(IllegalStateException.class, () -> AudioConfig.readOrNone(file));
    }

    @Test
    void aMisspeltSettingIsAnErrorThatNamesItAndTheAllowedOnes() throws IOException {
        Path file = audio.resolve("audio.json");

        Files.writeString(file, "{\"unmached\": \"ignore\"}");
        IllegalStateException top = assertThrows(IllegalStateException.class, () -> AudioConfig.readOrNone(file));
        assertTrue(top.getMessage().contains("unknown setting \"unmached\""), top.getMessage());
        assertTrue(top.getMessage().contains("\"order\", \"unmatched\""), top.getMessage());
        assertTrue(top.getMessage().contains("audio.json"), top.getMessage());

        Files.writeString(file, "{\"order\": {\"patern\": \"ch-(\\\\d+)\"}}");
        IllegalStateException nested = assertThrows(IllegalStateException.class, () -> AudioConfig.readOrNone(file));
        assertTrue(nested.getMessage().contains("unknown setting \"order.patern\""), nested.getMessage());
        assertTrue(nested.getMessage().contains("\"pattern\""), nested.getMessage());
    }
}
