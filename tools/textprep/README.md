# textprep

Java 21 / Maven tool. Splits the Russian and English source texts into
paragraphs, assigns stable IDs, and transliterates the Russian
(ICU4J `Cyrillic-Latin`).

## Usage

    java -jar target/textprep-0.1.0.jar <dataDir> <bookId>

Example:

    java -jar target/textprep-0.1.0.jar ../../data pushkin_kd

## Input

    <dataDir>/<bookId>/ru.txt
    <dataDir>/<bookId>/en.txt

or, for a language that has one (checked per language, and it wins over the `.txt`):

    <dataDir>/<bookId>/ru.src.json
    <dataDir>/<bookId>/en.src.json

The `.src.json` files are written by `epub2json` (`--out <dataDir>/<bookId>/ru.src.json`). Only paragraphs of kind
`body` and `heading` are used (a paragraph without a kind counts as body); notes, front matter, back matter and
"other" stay in the source file but do not go into `ru.json` / `en.json`. The program prints which input it used
and how many paragraphs it left out per kind. If the file declares a language that does not match, it stops.

## Output

    <dataDir>/<bookId>/ru.json   { "lang": "ru", "paragraphs": [ { "id": "ru-000001", "cyr": "...", "lat": "..." } ] }
    <dataDir>/<bookId>/en.json   { "lang": "en", "paragraphs": [ { "id": "en-000001", "text": "..." } ] }

When made from a `.src.json`, every paragraph also has `"src": N`, the index of its paragraph in that file (a
long paragraph that is split keeps the same `src` in all its parts). A heading also has
`"heading": { "level": "chapter", "number": 3 }` (`number` only when the source knows it; `level` is
`"heading"` for a heading that matched no rule). `segment` reads this. On a split heading only the first part has it.

A paragraph whose source has footnote markers linked to their notes (`noteRefs` with a `note` index, see
`epub2json`) also has `"notes": [ { "at": 120, "text": "...", "src": 3470 } ]`: the marker stood after `at`
characters of that paragraph's text (`cyr` / `text`), `text` is the note without its leading `↑`, `src` is the note's
index in the source file. Positions are corrected for cleaning and for the splitting of long paragraphs (a note goes
to the part that holds its marker). The notes themselves stay out of the paragraph list.

## Processing

- Removes footnote markers of the form `[123]`.
- Removes invisible format characters (Unicode category Cf, BOM) and
  normalizes Unicode space separators to a plain space.
- Normalizes line endings.
- Splits paragraphs on one or more empty lines.
- Splits paragraphs longer than 1200 characters, recursively, at the sentence
  boundary (`. ` `? ` `! `) closest to the middle. If none exists it falls
  back to `; ` / `: `, then `, `, then the nearest space, then the midpoint.

## Build

    mvn package
