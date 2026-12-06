# segment

Java 21 / Maven tool. Finds chapter headings in `ru.json` and pairs them with
the MP3 files, producing `audio_index.json`.

## Usage

    java -jar target/segment-0.1.0.jar <dataDir> <bookId> [--level <headingLevel>]

Example:

    java -jar target/segment-0.1.0.jar ../../data pushkin_kd

## Input

    <dataDir>/<bookId>/ru.json
    <dataDir>/<bookId>/audio/*.mp3     (sorted by file name, or as set in audio.json)
    <dataDir>/<bookId>/audio.json      (optional: how to order the files)

## Output

    <dataDir>/<bookId>/audio_index.json

    {
      "bookId": "pushkin_kd",
      "segments": [
        {
          "id": "s001",
          "title": "Глава I",
          "audioFile": "audio/01_glava-1.mp3",
          "startParagraph": "ru-000001",
          "contentStartParagraph": "ru-000002",
          "endParagraph": "ru-000034"
        }
      ]
    }

How chapters are found:

- If `ru.json` has `heading` data (made by `textprep` from an `epub2json` file), a chapter starts at every
  heading of level `chapter`, or of the level given with `--level`. A chapter ends before the next heading of that
  level, of an outer level (a level that appears earlier in the book, such as `part`) or of the unspecific level
  `heading`; those headings belong to no chapter. `title` is the heading text, preceded by the nearest heading
  of each outer level, e.g. `ЧАСТЬ ПЕРВАЯ, I.` (bare numerals repeat in every part, so the title needs it). If the
  level does not exist the tool stops and lists the levels in the file.
- Otherwise (`ru.json` from `ru.txt`, no `heading` data) a chapter starts at every paragraph whose `cyr` text
  starts with "Глава" (case-insensitive, leading whitespace ignored). `title` is that paragraph's text.
  `--level` is an error then.

Either way:

- `startParagraph` is the chapter heading, `contentStartParagraph` is the
  paragraph after it, and `endParagraph` is the last paragraph before the end of the chapter.
  An outer heading such as "ЧАСТЬ ВТОРАЯ." before a chapter is not inside any segment.
- The Nth chapter is paired with the Nth MP3. Without `audio.json` that is file-name order, so names must sort in
  chapter order (e.g. `01_...`, `02_...`); a warning is printed if the names have numbers that do not sort
  numerically (`glava-10` before `glava-2`). Files can be used as downloaded: describe their naming in `audio.json`.
- If the counts differ, a warning is printed and chapters without a file get no `audioFile`.

## audio.json (optional)

Says how to order the files, so downloads can be used with their original names:

    { "order": { "pattern": "chast-(\\d+)-glava-(\\d+)" }, "unmatched": "error" }

- `order.pattern`: a regular expression searched in each file name (not anchored). The whole numbers captured by
  its groups are the sort key, compared group by group as numbers: `chast-1-glava-10` comes after `chast-1-glava-2`
  and before `chast-2-glava-1`. It needs at least one group, and every group must capture digits. Remember to
  double the backslashes in JSON.
- `unmatched`: what to do with an mp3 the pattern does not match: `"error"` (default, stops and names the file) or
  `"ignore"` (leaves it out, e.g. a trailer or cover track).
- Two files with the same numbers are an error.
- Without `audio.json`, or without `order`, files are sorted by file name.
- A setting that is not listed here (for example a misspelt `unmached`) is an error that names it, not silently ignored.

Example for *War and Peace* Tom 1 from deti-online (file names `deti-online.com_-_tom-1-chast-2-glava-8.mp3`) is
the one above.

## Build

    mvn package
