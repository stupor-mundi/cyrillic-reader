# segment

Java 21 / Maven tool. Finds chapter headings in `ru.json` and pairs them with
the MP3 files, producing `audio_index.json`.

## Usage

    java -jar target/segment-0.1.0.jar <dataDir> <bookId> [--level <headingLevel>]

Example:

    java -jar target/segment-0.1.0.jar ../../data pushkin_kd

## Input

    <dataDir>/<bookId>/ru.json
    <dataDir>/<bookId>/audio/*.mp3     (sorted by file name)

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
- The Nth chapter is paired with the Nth MP3 in file-name order, so name the
  files so that they sort in chapter order (e.g. `01_...`, `02_...`).
- If the counts differ, a warning is printed and chapters without a file get no `audioFile`.

## Build

    mvn package
