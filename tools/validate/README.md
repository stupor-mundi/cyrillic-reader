# validate

Java / Maven. Checks the JSON files of a book (`data/<bookId>/`) and says what is wrong. It reads only and never changes a file, so it is safe to run at any point of the pipeline, and a good habit after each step.

## Usage

    mvn package
    java -jar target/validate-0.1.0.jar <dataDir> <bookId>

Example:

    java -jar target/validate-0.1.0.jar ../../data pushkin_kd

Exit code: 0 no errors (warnings and notes are fine), 1 errors found, 2 wrong usage.

## Status: where the book stands

    java -jar target/validate-0.1.0.jar <dataDir> <bookId> --status

Checks nothing; shows which steps of the pipeline are done and which can be run next. It only looks at which files exist
and what they cover, so run it without `--status` to know whether they are right. First the three steps done once per book
(`textprep`, `segment`, `chapmap`), then one line per chapter (an audio segment) with the steps that are done per chapter:

    chapter    chunk  words  cues          sentence      phrase           word
    s001       done   done   done          done          started          started
    s002-s007  done   done   done          done          started          todo
    s008-s025  done   done   done          todo          waits: sentence  waits: sentence
    s026-s065  todo   todo   waits: words  waits: chunk  waits: chunk     waits: chunk

`done`, `N/M ... part`, `todo` (can be run now), `waits: X` (needs X first), `started` (phrase and word links exist for some
chunks; `link --status` says which chunks are long enough to have them) and `-` (nothing to do). Neighbouring chapters that
say the same are one line. The "Can be run now" list below the table names the command for each step. A book without
`audio_index.json` is one line, `book`. The order of the steps is the table in the main README, and in the code the
comment of `StatusReport`; if a tool's inputs change, change them in both.

## What is checked

1. **Each file against its JSON Schema**: `ru.json`, `en.json`, `chunks.json`, `audio_index.json`, `links.json`, every `cues/*.json`, and the two optional files that are written by hand, `audio.json` and `align.json` (absent is fine, and not even a note). The schemas are in `src/main/resources/schemas/` and are the machine-readable form of the formats described in the main README and in `web/src/types.ts`. They reject unknown fields, so a format that drifts shows up here first. If you change a format, change the schema in the same commit.
2. **The references between the files**, which a schema cannot express:
   - paragraph ids are unique and in order; chunk ids are unique;
   - every paragraph a chunk names exists, and no paragraph is in two chunks (chunks out of order: warning);
   - audio segments name existing paragraphs, are in order and do not overlap; their audio files exist (warning if not);
   - every link names a chunk that exists, its Russian ranges lie in the Russian paragraphs of that chunk and its English ranges in the English ones, and no range runs backwards or past the last word of its paragraph;
   - every cue file belongs to a segment, and its cues lie within the segment's paragraphs, start before they end, and have one `wordStarts` time per word of the paragraph (the number the reader relies on to highlight a word);
   - `audio.json`: `order.pattern` must be a valid regular expression with at least one capture group (as `segment` demands);
   - a paragraph that has a different number of words for the tools (`\s`) and for the web page (JavaScript `\s`, which also splits at non-breaking spaces) is a warning, because links and cues would then point at different words.
3. **Notes** say what is not there yet and is not an error: paragraphs not in any chunk, segments without cues, an absent `links.json`.

The report groups findings by rule and shows the first 8 of each, with the number of the rest.

## Tests

`mvn test` runs `BookValidatorTest`: a small valid book must give no findings, and each test breaks one thing in it and expects exactly that finding.
