# cyrillic-reader

A pipeline for reading Russian literary texts with synchronized audio playback,
bilingual display, and transliteration. The reader highlights the active paragraph
and active word as the audiobook plays.

---

## Introduction

This project is for people who read Russian literature and want to follow the text while listening to it, with an
English translation next to it.

**What is freely available.** The great Russian classics are in the public domain. Their Russian texts can be found
as e-books (EPUB) or plain text, free to download. For most of them there are also English translations in the
public domain. A good audiobook of the same work is usually available as well, read by a professional narrator.
But audiobooks are recordings, and the recordings are copyrighted even when the book is not.

**How the application follows from that.** The project is built in two halves, which are kept apart on purpose:

- *The text side* uses only freely available material: the Russian text and the English translation. The tools
  clean them up, match the Russian passages with the English passages that say the same thing (down to sentences,
  phrases and single words), and add a transliteration in Latin letters.
- *The audio side* uses an audiobook that you provide. The tools listen to it (speech recognition) and work out
  when each word is spoken. The result is stored next to the text, so the reader can highlight the word being
  spoken in step with the voice, and light up the English words that correspond to it.

The finished reader is a web page: the Russian, the transliteration and the English side by side, the audio on
top, the current word highlighted, and a strip at the bottom that glides along with the voice.

![The reader showing War and Peace, chapter 1: Russian, transliteration and English side by side, the spoken word highlighted, and the ticker at the bottom](docs/screenshot.png)

**Using it yourself.** You can clone this repository and make your own books with it: pick a classic, download
its texts, get an audiobook you are entitled to use (bought, borrowed, or otherwise legitimately obtained), run
the tools in the order given below, and open the result in your browser. Everything runs on your own computer; no
server or account is needed (the English matching uses an LLM service, which needs an API key).

**What this repository does not contain.** The audiobooks cannot be redistributed, and the timings and other data
made from them are derived from the recordings, so none of that is published here. The texts and the generated
data are not committed either: `data/` is excluded from the repository. That is also why there is **no example
site** in the repository or online: a working demonstration would have to ship the audio. If you make a book
with it, keep it for yourself, or share it only if you hold the rights to the audio.

The data folder is only the `<dataDir>` argument of the tools (and `VITE_DATA_DIR` of the web reader), so it can sit
anywhere: `data/` next to the sources is the default, but you can keep it in a folder of its own, for example one that
is its own private git repository for backing up the files that cost effort or API money to make.

---

## Pipeline Overview

The tools pass JSON files to each other in `<dataDir>/<bookId>/`. They are not one straight line: there are two
branches that do not depend on each other (the text branch and the audio branch), and most steps can be done chapter
by chapter, in any order of chapters.

  (optional: EPUB / txt files → [0. epub2json] → ru.src.json, en.src.json — read by textprep when present)

  ru.txt + en.txt
       ↓
  [1. textprep] → ru.json, en.json
       │
       ├── text branch ─────────────────────────────────────────────────────────────
       │     [chapmap] → en_chapters.json   (only needed for chunk --chapter N)
       │     [2. chunk] → chunks.json       (the whole book, or one chapter at a time)
       │          ↓
       │     [6. link] → links.json         (level 1 sentences → level 2 phrases → level 3 words;
       │                                     per chapter, needs no audio)
       │
       └── audio branch (needs audio/*.mp3 as well) ────────────────────────────────
             [3. segment] → audio_index.json          (one segment per audio file, a segment is a chapter)
                  ↓
             [4. transcribe] → words/<segmentId>.json  (per audio file, slow)
                  ↓
             [5. align] → cues/<segmentId>.json        (per audio file; also reads ru.json, audio_index.json)

  [web reader] ← ru.json + en.json + chunks.json + audio_index.json
                 + cues/<segmentId>.json + audio/<file>.mp3 (+ links.json)

| Step | Needs | Writes | Scope | Order |
|---|---|---|---|---|
| textprep | `ru.txt`, `en.txt` (or `*.src.json` from epub2json) | `ru.json`, `en.json` | book | first |
| chapmap | `ru.json`, `en.json` | `en_chapters.json` | book | only for `chunk --chapter` |
| chunk | `ru.json`, `en.json` (+ `en_chapters.json` for `--chapter`) | `chunks.json` | book or chapter | any order of chapters; a re-run replaces that chapter |
| segment | `ru.json`, `audio/*.mp3` | `audio_index.json` | book | only for audio |
| transcribe | the segment's audio file | `words/<seg>.json` | segment | any order |
| align | `words/<seg>.json`, `ru.json`, `audio_index.json` | `cues/<seg>.json` | segment | after transcribe of the same segment |
| link level 1 | `chunks.json` (and `audio_index.json` to run one segment) | `links.json` | chapter | after chunk of that chapter |
| link level 2 (`--phrases`) | level 1 links | `links.json` | chapter | after level 1 of that chapter |
| link level 3 (`--words`) | level 2 links | `links.json` | chapter | after level 2 of that chapter |
| validate | whatever is there | nothing (reads only) | book | any time, after every step |

Chunking and linking need no audio, and the audio steps need no chunks or links, so a book can be read with either, or
both. To see where a book stands and which steps can be run next, per chapter:

  java -jar tools/validate/target/validate-0.1.0.jar <dataDir> <bookId> --status

---

## Tools

The Java tools are built with `mvn package` in their own folder (`tools/<tool>/`); the runnable jar is
`target/<tool>-0.1.0.jar`, and the examples below are run from that folder.

### 0. epub2json (optional)
Java / Maven (jsoup). Reads EPUB files (for example from Wikisource) and writes the book as a flat list of
paragraphs with their markup signals and marked headings (volume, part, chapter), keeping front matter and notes
as paragraphs and labels each paragraph (body, heading, note, front, back, other). Prints a census and checks that
chapter numbers are consecutive. `textprep` reads its output (`ru.src.json` / `en.src.json`) and keeps only body and
heading. See tools/epub2json/README.md.

  java -jar target/epub2json-0.1.0.jar --profile profiles/ru-part-roman.json --out <dataDir>/<bookId>/ru.src.json book.epub

---

### 1. textprep
Java / Maven. Splits Russian and English source texts into paragraphs,
assigns stable IDs, and generates transliteration for Russian.
Strips footnote markers, invisible Unicode characters, and splits
paragraphs longer than 1200 characters at natural sentence boundaries.

  java -jar target/textprep-0.1.0.jar <dataDir> <bookId>

Example:
  java -jar target/textprep-0.1.0.jar ../../data pushkin_kd

Input:
  <dataDir>/<bookId>/ru.txt
  <dataDir>/<bookId>/en.txt

Output:
  <dataDir>/<bookId>/ru.json
  <dataDir>/<bookId>/en.json

---

### 2. chunk
Java / Maven. Uses an LLM to align Russian and English paragraphs into
display chunks. Each chunk is one row in the reader. Processes the book
in windows of approximately 60 Russian paragraphs, allowing the LLM to
choose a natural semantic boundary between 55 and 65 paragraphs per window.
Each request also includes a Russian overlap of 10 paragraphs and an English
window with a 15-paragraph start overlap and a 120-paragraph lookahead.
The response is strictly validated; on failure the window is retried with
stricter instructions (up to 4 attempts). HTTP 429 responses are retried
with backoff.

  java -jar target/chunk-0.1.0.jar <dataDir> <bookId> [--chapter <N|sNNN>] [--dry-run]

Example:
  java -jar target/chunk-0.1.0.jar ../../data pushkin_kd

--chapter chunks only chapter N (entry N of en_chapters.json from chapmap) and merges the
result into chunks.json; nothing is cut from ru.json / en.json. --dry-run prints the ranges.

Input:  ru.json, en.json
Output: chunks.json

Requires: ANTHROPIC_API_KEY environment variable
          (bash: `export ANTHROPIC_API_KEY=...`; PowerShell: `$env:ANTHROPIC_API_KEY="..."`)
Model:    claude-sonnet-4-6 (constant in AnthropicClient.java; window sizes in ChunkSettings.java)

---

### 3. segment
Java / Maven. Scans ru.json for chapter heading paragraphs (headings of
level "chapter" when ru.json has heading data, else paragraphs starting with
"Глава", case-insensitive; see tools/segment/README.md) and pairs them with MP3 files in the
audio directory (sorted by file name, or as set in the optional audio.json, e.g. by the numbers in
downloaded names), to generate audio_index.json. Sets
id (s001, s002, ...), title, audioFile, startParagraph, contentStartParagraph,
and endParagraph for each segment automatically. Warns if the number of
chapters differs from the number of MP3 files.
Run once per book, and re-run if audio files or source text change.

  java -jar target/segment-0.1.0.jar <dataDir> <bookId> [--level <headingLevel>]

Example:
  java -jar target/segment-0.1.0.jar ../../data pushkin_kd

Input:  ru.json, audio/*.mp3, optional audio.json (file order)
Output: audio_index.json

### 3b. chapmap (optional)
Java / Maven. Finds where each Russian chapter starts in the English text (translators re-cut chapters, so the
English headings do not match one to one) and writes en_chapters.json with a confidence per chapter. Needs heading
data in ru.json (made through epub2json). `chunk --chapter` reads its output. See tools/chapmap/README.md.

  java -jar target/chapmap-0.1.0.jar <dataDir> <bookId> [--level <headingLevel>] [--ratio <enPerRu>]

Input:  ru.json, en.json
Output: en_chapters.json

---

### 4. transcribe
Python / WhisperX. Transcribes one audio file and writes a flat word list
with timestamps. Run once per audio segment. This is the slow step (CPU,
model "medium", int8, language "ru"), so keep the output.
Use a Python 3.12 virtualenv; WhisperX/torch did not work on Python 3.14.

  python transcribe.py <audioFile> <outWordsJson>

Example:
  python transcribe.py ../../data/pushkin_kd/audio/01_glava-1.mp3 \
                       ../../data/pushkin_kd/words/s001.json

Output:
  words/s001.json

To transcribe all segments in a batch, run transcribe.py once per audio
file and write each output to words/s001.json through words/s014.json.

---

### 5. align
Java / Maven. Matches word timestamps to Russian paragraphs and writes cue
files for the web reader. Run once per segment. It first finds where the body text starts in the
transcript (the first 100 words of the text against the first 300 spoken words, so it does not
matter how the chapter heading or a spoken preamble sounds), then aligns all words
of the paragraphs from contentStartParagraph to endParagraph to the transcript
words in one order-preserving pass (so a wrong match cannot jump ahead and
swallow the paragraphs after it), and derives one cue per paragraph plus a start
time for every displayed word (`wordStarts`). If the narrator reads footnotes aloud (for example the Russian
translation of French passages), an optional `align.json` (`{"notes": "spoken"}`) tells it to match them. See
tools/align/README.md.
Diagnostics (unmatched paragraphs, match counts) are printed to stderr.

  java -jar target/align-0.1.0.jar <dataDir> <bookId> <segmentId>

Example:
  java -jar target/align-0.1.0.jar ../../data pushkin_kd s001

Input:  words/s001.json, ru.json, audio_index.json
Output: cues/s001.json

To align all segments in a batch:

  # bash (Linux, macOS, Git Bash)
  for i in $(seq -f "%03g" 1 14); do
    java -jar target/align-0.1.0.jar ../../data pushkin_kd s$i
  done

  # PowerShell (Windows)
  1..14 | ForEach-Object { java -jar target/align-0.1.0.jar ../../data pushkin_kd ("s{0:d3}" -f $_) }

---

### 6. link
Java / Maven. Optional. Uses an LLM to link the Russian text of each chunk to the English text that
says the same thing, at sentence level, with --phrases at phrase level inside the sentence links, and with --words at word level
inside the phrase links. The web reader uses the
links to light up the English while the Russian is spoken, and nothing where no link is confident.
Can be run for one segment (its chunks) or for the whole book; `--dry-run` only prints counts.
Run the levels in order; each reads the output of the one before.
See tools/link/README.md.

  java -jar target/link-0.1.0.jar <dataDir> <bookId> [segmentId] [--phrases | --words] [--dry-run]
  java -jar target/link-0.1.0.jar <dataDir> <bookId> --status

`--status` makes no model calls: it prints, per segment and level, what is done, what is still to run and what
looks wrong in the chunks.

Example:
  java -jar target/link-0.1.0.jar ../../data pushkin_kd s001
  java -jar target/link-0.1.0.jar ../../data pushkin_kd s001 --phrases
  java -jar target/link-0.1.0.jar ../../data pushkin_kd s001 --words

Input:  ru.json, en.json, chunks.json (audio_index.json for a segment)
Output: links.json

Requires: ANTHROPIC_API_KEY environment variable
Model:    claude-sonnet-4-6 (constant in AnthropicClient.java)

### 7. validate (optional)
Java / Maven. Checks the JSON files of a book against JSON Schemas and checks the references between them (chunks
name paragraphs that exist, link ranges lie inside their paragraphs, cues have one time per word, and so on). Changes
nothing, so run it after any step. See tools/validate/README.md.

  java -jar target/validate-0.1.0.jar <dataDir> <bookId>

---

## Data Directory Layout

  data/<bookId>/
    ru.txt                          source Russian text (or ru.src.json from epub2json, which wins)
    en.txt                          source English translation (or en.src.json)
    ru.json                         Russian paragraphs with transliteration
    en.json                         English paragraphs
    chunks.json                     RU/EN paragraph alignment
    en_chapters.json                optional: where each Russian chapter starts in the English (chapmap)
    links.json                      optional: RU-EN links inside chunks (sentence, phrase, word level)
    audio_index.json                segment metadata (generated by segment tool)
    audio.json                      optional: order of the audio files (segment)
    align.json                      optional: {"notes": "spoken" | "ignored" | "auto"} (align)
    audio/
      01_glava-1.mp3                one file per chapter
    words/
      s001.json                     WhisperX word list per segment
    cues/
      s001.json                     timed paragraph cues per segment

---

## JSON Formats

### ru.json
  {
    "lang": "ru",
    "paragraphs": [
      { "id": "ru-000001", "cyr": "...", "lat": "..." }
    ]
  }

  Made from a `.src.json`, a paragraph also has `src`, a chapter heading has `heading: {level, number?}`, and a
  paragraph with linked footnotes has `notes: [{at, text, src}]` (see tools/textprep/README.md).

### en.json
  {
    "lang": "en",
    "paragraphs": [
      { "id": "en-000001", "text": "..." }
    ]
  }

### chunks.json
  {
    "bookId": "pushkin_kd",
    "chunks": [
      { "id": "c000001", "ru": ["ru-000001"], "en": ["en-000001"] }
    ]
  }

### links.json
  {
    "bookId": "pushkin_kd",
    "links": [
      {
        "chunk": "c000002",
        "level": "sentence",
        "score": 0.897,
        "confidence": "high",
        "lengthRatio": 1.2,
        "ru": [ { "paragraphId": "ru-000003", "from": 12, "to": 24 } ],
        "en": [ { "paragraphId": "en-000003", "from": 10, "to": 29 } ]
      }
    ]
  }

  ru / en: words from..to (inclusive, 0-based, whitespace-separated) of a paragraph; one range per
  paragraph the link touches. level: "sentence", "phrase" or "word"; a phrase link lies inside a
  sentence link of the same chunk, a word link inside a phrase link. score (0..1) is a heuristic
  the reader compares with a threshold; confidence and lengthRatio are informational.
  See tools/link/README.md.

### audio_index.json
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

  startParagraph: chapter heading used as anchor for audio matching
  contentStartParagraph: first story paragraph, matching starts here
  endParagraph: last paragraph in this audio segment

### words/s001.json
  [
    { "word": "Отец", "start": 34.402, "end": 34.822 }
  ]

### cues/s001.json
  {
    "bookId": "pushkin_kd",
    "audioFile": "audio/01_glava-1.mp3",
    "cues": [
      {
        "paragraphId": "ru-000002",
        "start": 34.402,
        "end": 47.836,
        "wordOffset": 0,
        "words": [
          { "text": "Отец", "start": 34.402, "end": 34.822 }
        ],
        "wordStarts": [34.402, 34.822, 35.31]
      }
    ]
  }

  wordStarts: one start time per whitespace-separated word of the paragraph's
  Cyrillic text (the same split the web reader uses for its spans, so standalone
  dashes count), non-decreasing. Words the transcript did not contain are
  interpolated. The web reader highlights span k from wordStarts[k].
  wordOffset (legacy, only used when wordStarts is missing): number of leading
  paragraph tokens the transcript did not contain; the reader highlights span
  (i + wordOffset) for words[i].
  Paragraphs with no match are omitted. The web app renders all
  paragraphs but only highlights matched ones.

---

## Web Reader

Static TypeScript/Vite application. No backend required at runtime.

The reader reads the books straight from the `data/` folder the tools write to (`data/<bookId>/`): nothing
is copied into `web/` and no symlinks are needed, so it works the same on Linux, macOS and Windows, with
any number of books side by side. Re-running a tool is picked up by reloading the page.
Copy web/.env.example to web/.env.local and set VITE_BOOK_ID to the book ID (or set it per command:
bash `VITE_BOOK_ID=<bookId> npm run dev`, PowerShell `$env:VITE_BOOK_ID="<bookId>"; npm run dev`).
Run with: npm run dev
(If the data folder is somewhere else, set `VITE_DATA_DIR`, relative to `web/` or absolute.)

The production build (`npm run build` with `VITE_BOOK_ID` set) produces a standalone dist/ folder for that one book
(other books in data/ are left out) that can be opened directly from the filesystem via file:// without a server.
`VITE_SEGMENTS=1-4` (chapters 1 to 4; ids like `s001`, lists like `1-3,7`) cuts the build down to those chapters, with
their text, links, cues and audio only, so you can make a zip of a handy size while a book is still in progress.
See web/README.md for details.

Behavior:
- Loads ru.json, en.json, chunks.json, audio_index.json on startup
- Renders the full book as a scrollable list of chunk rows
- Each row shows Russian (Cyrillic), transliteration, and English side by side
- Audio controls, chapter selector and playback speed (0.5x to 1.5x) are fixed at the top of the page
- When audio plays, the active paragraph is highlighted and scrolled into view
- The active word within the paragraph is highlighted in the Cyrillic and transliteration columns
- Cues for each segment are loaded on demand when that segment is selected
- Paragraphs with no cue are rendered normally but not highlighted
- A "ticker" bar fixed at the bottom shows a strip of words (Cyrillic with transliteration) that glides
  sideways in step with the audio; the current word is filled with a colour as it is spoken. It can be
  switched off with the "Ticker" checkbox next to the speed selector
- If links.json exists, the English words linked to the Russian word being spoken are lit on the
  grey English column (30% grey) in steps towards white: the sentence, inside it the phrase, and the word (white),
  where there is one;
  nothing if no link of sufficient score covers the word. Switch off with the "English link"
  checkbox; `?conf=0.8` in the URL changes the minimum score (default 0.6)

---

## License

MIT