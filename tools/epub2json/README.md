# epub2json

Java 21 / Maven tool (jsoup). Reads one or more EPUB files (for example from Wikisource or Gutenberg), or plain
`.txt` files, and writes the book as a flat list of paragraphs in document order, with the evidence the markup gave about each one. It
also prints a report and sanity checks, so a wrong profile or an odd EPUB shows up before anything else runs.

It is an optional step before `textprep`: write the output as `<dataDir>/<bookId>/ru.src.json` (or `en.src.json`)
and `textprep` uses it instead of `ru.txt` / `en.txt`, keeping only the paragraphs labelled body or heading.

## Usage

    java -jar target/epub2json-0.1.0.jar [options] <book.epub|book.txt> [<more files> ...]

    --out <file.json>    write the paragraph JSON here (without it only the report is printed)
    --profile <file>     heading rules for this book (see below); default: only headings the markup marks
    --labels <file>      overlay of paragraph ranges and kinds that overrides the automatic labels (see Labels)
    --lang <code>        language to store (default: from the EPUB; text files have none, so give it)
    --inspect            also print the census (markup signals, heading candidates, notes ...)
    --strict             exit with status 2 if the checks gave warnings

Several files are joined in the order given (volume 1, 2, 3, 4 ...). A file name ending in `.txt` is read as
plain text, anything else as an EPUB; the two can be mixed.

Example:

    java -jar target/epub2json-0.1.0.jar --profile profiles/ru-part-roman.json --inspect \
        --out ../../temp/out/ru.json "../../temp/Война_и_мир_(Толстой)_Том_1.epub"

Typical way to work with a new EPUB: run it with `--inspect` and no profile, look at the census, write a profile,
run again until the outline and the checks look right.

## What it does

- Reads `META-INF/container.xml`, the package file (`content.opf`), the spine (reading order), the table of
  contents titles (`nav.xhtml` or `toc.ncx`) and the landmarks (for example `copyright-page`).
- Cuts every content document into blocks: the text of the lowest block element (`p`, `div`, `li`, `h1`..`h6`,
  `td` ...), stray text between blocks, and one block per line when the markup uses `<br>`.
- Collapses whitespace (non-breaking and thin spaces too). Everything else about the text is left alone.
- Removes footnote markers (`<sup class="mw-ref">`, `epub:type="noteref"`, a superscript with a link to `#...`)
  and counts them in `refs`. The notes themselves stay as paragraphs (they start with `↑` in Wikisource files).
  Each marker is also recorded in `noteRefs` (`at`: it stood after that many characters of `text`; `to`: its link
  target such as `#cite_note-1`; `note`: index in `paragraphs` of the paragraph that has that id, in the same
  document or in the file the link names; left out when no paragraph has it). Nothing is specific to one book; the
  summary reports how many markers were linked.
- **Keeps everything.** Front matter, the table of contents, notes, "About this edition" are paragraphs too, so a
  later step can label them instead of cutting them. Their document carries the EPUB's own `landmark` when it has one.
- Marks headings with a level and a number following the profile (below); Roman numerals typed with Cyrillic
  look-alike letters are read correctly (`Х.` is 10). Number words ("ЧАСТЬ ТРЕТЬЯ", "Book One") are read too.
- Checks that numbered headings count 1, 2, 3 ... inside their parent (chapters inside a part) and warns about
  gaps and repeats. A repeat usually means two editions in one file (the Russian *Captain's Daughter* EPUB has a
  1960 and a 1978 edition: "14 is followed by 1").

## Plain text input

A `.txt` file (a Wikisource TXT export, a Gutenberg file, a hand-made `ru.txt`) becomes one document. Paragraphs
are separated by empty lines. The cleaning is the same as in `textprep`: `[12]` markers are removed (and counted in
`refs`), invisible format characters and the BOM are removed, Unicode spaces become plain spaces. Long paragraphs
are not split here (`textprep` does that). A text file has no markup, so the paragraphs have no `tag` or `class`,
and headings are found only by the profile rules; the checks and the census work as for EPUB.

A single line break inside a paragraph is a space by default (hard-wrapped files). For verse, set
`"txtLines": "split"` in the profile and every line becomes its own paragraph.

Checked on 2026-12-01: `ru.txt` and `en.txt` of `pushkin_kd` give 583 and 872 paragraphs with 14 chapters each, and
the paragraphs of the existing `ru.json` / `en.json` (made by `textprep`) regroup into them exactly, apart from the
long paragraphs that `textprep` splits at 1200 characters.

## Labels (`kind`)

Every paragraph gets a `kind`: `body`, `heading`, `note`, `front`, `back` or `other`. Nothing is cut; `textprep`
later keeps only `body` and `heading`. Rules, strongest first:

1. the labels file (`--labels`), a JSON list of paragraph index ranges (inclusive, the indexes printed in the report and
   used in the output), for what the rules miss: `[ { "from": 700, "to": 760, "kind": "other" } ]`;
2. a `documents` rule of the profile: `{ "path": "1960", "kind": "other" }` gives all paragraphs of the documents whose
   path matches the regular expression that kind (the first matching rule wins);
3. an EPUB landmark that says the document is not the text (`titlepage`, `cover`, `copyright-page`, `toc`,
   `colophon`, `frontmatter`, `backmatter` ...): `front` when it comes before the first ordinary document, else `back`;
4. a note-like paragraph (starts with `↑`, `^` or `↩`, or is declared a footnote by the EPUB) is a `note`;
5. everything before the first heading that a profile rule names is `front` (title page, a contents list inside the
   text file, the "exported from Wikisource" stamp); not applied when the profile names no headings;
6. a heading is a `heading` (so are headings the markup marks but the profile does not name; look for them in the
   census and label them `other` or `back` if they are not read, for example "Примечания");
7. the rest is `body`.

The report shows the count per kind, and `--inspect` lists every range that is not `body`.

## Output

    {
      "format": "epub2json/1",
      "language": "ru", "title": "...", "creator": "...",
      "sources": ["book.epub"],
      "documents": [ { "index": 1, "source": 0, "path": "OPS/c1.xhtml", "title": "...", "landmark": "bodymatter" } ],
      "paragraphs": [
        { "text": "ЧАСТЬ ПЕРВАЯ.", "doc": 1, "tag": "div", "class": "header3", "role": "heading", "ariaLevel": 3,
          "heading": { "level": "part", "number": 1 } },
        { "text": "Ну, князь, ...", "doc": 1, "tag": "p", "refs": 1,
          "noteRefs": [ { "at": 120, "to": "#cite_note-n1-1", "note": 3070 } ] }
      ]
    }

Every paragraph also has a `kind` (see Labels). Fields that do not apply are left out. `tag`, `class`, `role`, `ariaLevel`, `epubType`, `centered` are the
signals of the block element the text came from. `heading.joined` is true when a separate title block was merged.

## Profile

A JSON file; everything is optional. Without one, only headings that the markup marks (`h1`..`h6`,
`role="heading"`) are recognised, all with the level `heading`.

    {
      "levels": ["volume", "part", "chapter"],
      "dropNoteRefs": true,
      "headings": [
        { "level": "part", "pattern": "^ЧАСТЬ\\s+(?<n>[^\\s.]+)\\.?$", "ignoreCase": true },
        { "level": "chapter", "roman": true }
      ]
    }

- `levels`: names from the outermost to the innermost; used for the checks and the outline (default: the order
  of the rules).
- `headings`: rules, tried in order; the first match decides. A rule has a `level` and exactly one of
  `pattern` (a regular expression searched in the block text; a named group `n` holds the number as digits, a
  Roman numeral or a number word) or `roman: true` (the whole block is a Roman numeral, with an optional dot).
  Blocks longer than `maxChars` (default 80) never match.
- `documents`: kinds for whole documents (see Labels).
- `txtLines`: `"join"` (default) or `"split"`, for plain text input only (see above).
- `joinNext`: merge the following block into the heading when it is in the same document, is not itself a
  heading and matches `joinNextPattern` (default: no lowercase letters, as in "THE GUIDE."), for example
  "CHAPTER I." + "THE GUIDE." becomes "CHAPTER I. THE GUIDE.".

Rules match any block, not only marked headings, because some EPUBs leave a chapter number as a plain `div`
(the first chapter of the Russian *War and Peace* volume). Unknown keys in a profile are an error, so typos are caught.

Ready-made profiles in `profiles/`: `ru-part-roman.json` (volume, part, bare Roman chapter numbers: Tolstoy),
`ru-glava.json` ("Глава I. Title"), `en-book-chapter.json` ("Book One", "CHAPTER I" with an optional uppercase title).

## The census (`--inspect`)

Documents with block and character counts; the most common tag/class/role combinations; the headings found;
short Roman-looking blocks that are not headings (a chapter heading the profile missed); runs of note-like blocks;
first blocks that repeat in several documents (a running title); separator lines.

## Tried on (2026-12-01, files in the gitignored `temp/`, all downloaded from Wikisource)

| File | Result |
|---|---|
| *Война и мир*, Том 1 (one 1.2 MB XHTML, 3 parts) | 25 + 21 + 19 chapters, numbers 1..n, 394 notes after the text |
| *War and Peace*, Book One (Maude; 28 chapter files) | 28 chapters, notes after the chapter text |
| *Капитанская дочка* (two editions in one EPUB) | 14 + 14 chapters; the check reports the restart |
| *Russian Romance*, *The Captain's Daughter* | all 872 paragraphs of the hand-prepared `en.txt` found verbatim; 581 of the 583 of `ru.txt` (the other two differ slightly; in one, the hand edit dropped a French phrase that the EPUB has) |

## Build

    mvn package
