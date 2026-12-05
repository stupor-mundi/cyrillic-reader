# web

Static client-side reader. It loads the JSON files produced by the tools and
controls audio playback, highlighting and scrolling entirely in the browser.
There is no backend at runtime.

## Technology decisions

- **Vite** is the dev server and build tool. It gives fast reload in development
  and a static build.
- **TypeScript** enforces the JSON data contracts (`ru.json`, `en.json`,
  `chunks.json`, `cues`), so field-name mismatches are caught early.
- **No UI framework.** The app renders directly to the DOM; the UI is simple
  (chunk rows, an active chunk, scrolling).
- **Native `<audio>`** provides play, pause and seek. While it plays, a
  `requestAnimationFrame` loop reads `audio.currentTime` to find the active cue and word; `seeked`,
  `play`, `pause` and `ended` keep the highlight right otherwise (see "How sync works").

## Data

The reader uses the book folders the tools write, in the top-level `data/` folder (`data/<bookId>/`). Nothing is
copied into `web/` and no symlinks are needed (they do not work for everyone on Windows), so any number of books
can sit side by side. The data folder is `../data` relative to `web/`; set `VITE_DATA_DIR` (relative to `web/`, or
absolute) if yours is elsewhere. What the app reads from a book:

    data/<bookId>/
      ru.json
      en.json
      chunks.json
      audio_index.json
      links.json                  (optional, from tools/link)
      audio/<file>.mp3            (paths come from audio_index.json)
      cues/<segmentId>.json       (one per segment, e.g. s001.json)

`ru.json`, `en.json`, `chunks.json` and `audio_index.json` are loaded at startup (and `links.json` if there is
one; without it the English column is plain text and no English highlighting happens).
The cues of a segment are loaded when that segment is selected. Paragraph IDs are
global and stable across the book. Cue files reference Russian paragraph IDs
only; the app builds a paragraph ID to chunk ID index at runtime.

The book to load is set by `VITE_BOOK_ID`: copy `.env.example` to `.env.local`
(gitignored) and set it, or set it for one command (bash: `VITE_BOOK_ID=<bookId> npm run dev`; PowerShell:
`$env:VITE_BOOK_ID="<bookId>"; npm run dev`; cmd: `set VITE_BOOK_ID=<bookId> && npm run dev`). Nothing
book-specific is hardcoded.

## Source files

    src/main.ts         bootstrap, audio element, chapter and speed selectors
    src/types.ts        interfaces for the JSON files
    src/dataLoader.ts   fetches JSON (dev) or reads bundled JSON (file://)
    src/staticData.ts   the book bundled into a static build (virtual module `virtual:book`), used for file://
    src/audioSync.ts    audio events, active cue/word lookup, highlighting, scrolling
    src/ticker.ts       the ticker: fixed bottom bar with a gliding strip of words
    src/links.ts        lights up the English text linked to the spoken Russian word
    src/renderer.ts     renders chunk rows (Cyrillic / transliteration / English)
    src/styles.css      layout and styling

## How sync works

- While the audio plays, a `requestAnimationFrame` loop reads `audio.currentTime` every frame and
  adds a lead (`DEFAULT_LEAD_SECONDS` = 0.12 s of wall-clock time, scaled by the playback speed) so the
  highlight appears when the word is heard. Override it with `?lead=0.2` in the page URL to tune by ear.
  The DOM is only touched when the active word changes. `seeked` updates at once; `timeupdate` (about
  4 times per second) is only a fallback while the loop is not running (paused). A binary search finds
  the active cue, then the active word.
- The Cyrillic and transliteration columns are rendered as one `<span class="word">`
  per whitespace-separated word, with `data-paragraph-id` and `data-word-index`.
  The cue's `wordStarts[k]` is the start time of span `k`; the active span is found by binary
  search and highlighted in both columns. Cues without `wordStarts` (older data) fall back to
  span `i + wordOffset` for the transcript word `i`, which drifts.
- Scrolling follows the active word with a smoothed (lerp, factor 0.008)
  `requestAnimationFrame` loop; seeks scroll instantly.
- Paragraphs without a cue are rendered but never highlighted.

## Ticker

A bar fixed at the bottom of the page (`src/ticker.ts`, on by default; the "Ticker" checkbox next to the speed
selector turns it off, and the choice is kept in `localStorage`, key `ticker`).

- It shows a horizontal strip of words, each as Cyrillic with the transliteration below. The word being spoken sits
  at a fixed point (a third of the bar width from the left) and the strip glides to the left in step with the audio,
  so the next words are visible ahead. Words other than the current one are dimmed (all alike, for now).
- The current word is filled with a colour from left to right as it is spoken.
- The strip flows across paragraph boundaries. Only a window of about 60 words around the current one is in
  the DOM; it is rebuilt when the current word gets near its edge.
- The position is computed from the audio time on every frame (the same clock and `?lead=` as the highlight, in the
  same `requestAnimationFrame` style), from `wordStarts`: it moves from the left edge of the current word to the left
  edge of the next one, so changing word causes no jump. The glide over one word lasts until the next word starts,
  but at most 0.25 s + 0.12 s per letter, so a pause is spent resting on the next word. Seeking jumps at once.
- It only uses cues that have `wordStarts` (older cues are skipped) and takes the words from `ru.json`
  (same whitespace split as the page, so standalone dashes appear and pass quickly).
- While it is on, `body.ticker-on` adds bottom padding to the page so the last row is not hidden.

## English links

If `links.json` exists (made by `tools/link`, see its README for the format), the English text that corresponds
to the Russian word being spoken is highlighted (`src/links.ts`). Each level is lit on its own: the English column is a 30% grey (`.col.en`), and the
levels are lit in steps towards white: the sentence (`.ew-sentence`), inside it the phrase (`.ew-phrase`), and white for
the word (`.ew-word`), so the contrast with the text grows as the level gets finer.

- The renderer makes one `<span class="ew">` per English word, with `data-paragraph-id` and `data-word-index`, but
  only in English paragraphs that some link points into (other paragraphs stay plain text). Each span includes the
  whitespace after the word, so a highlighted range has no gaps. Words are counted as runs of non-whitespace, the
  same split the tool used.
- `audioSync.ts` calls `onActiveWord(paragraphId, wordIndex)` whenever the spoken word changes (and
  `(null, -1)` on detach); `links.ts` looks up the link that covers that Russian word and lights its English ranges,
  clearing the previous ones. If no link covers the word, nothing is lit. If several links cover it, the finest
  level wins, then the higher score.
- Links with `score` below the minimum are ignored: 0.6 by default, `?conf=0.8` in the page URL to change it
  (0 to 1). The "English link" checkbox in the audio bar switches the feature off (kept in `localStorage`, key
  `enLinks`; on by default). The checkbox only appears when the book has links.
- Only the chapters that `tools/link` was run for have links; elsewhere nothing is highlighted.

## Development

    npm install
    npm run dev

Vite serves the app with hot reload. The JSON and audio of `data/<bookId>/` are served from the data folder by a
middleware in `vite.config.ts` (`/data/<bookId>/...`, with range requests so the audio can seek); nothing is
copied. Pick the book with `VITE_BOOK_ID` (see Data), switch books by restarting with another id.

## Building a static bundle

The static build works from `file://` without a server.

A static build holds **exactly one book**: the one named by `VITE_BOOK_ID`. Other books in `data/` are
neither bundled nor copied.

1. Choose the book: `VITE_BOOK_ID=<bookId> npm run build` (PowerShell: `$env:VITE_BOOK_ID="<bookId>"; npm run build`),
   or set it in `.env.local` (the environment wins). The build stops with a message if it is not set or
   `data/<bookId>/` does not exist.
2. The book is read straight from `data/<bookId>/` (no copy, no symlink). It needs `ru.json`, `en.json`,
   `chunks.json`, `audio_index.json`, all `cues/*.json`, the audio, and optionally `links.json`.
3. Run the build. The `books` plugin in `vite.config.ts` provides the virtual module `virtual:book`, which holds
   that book's JSON; `src/staticData.ts` imports it (for `file://`, which cannot fetch), so the bundle holds only
   that book's JSON.
4. `dist/data/<bookId>/` gets only what the app loads: `ru.json`, `en.json`, `chunks.json`, `links.json`,
   `audio_index.json`, `cues/` and `audio/` (not `words/`, backups or source files). Files in `public/` (if any)
   are copied as they are. Open `dist/index.html` in a browser (from `file://`, or serve `dist/` over http).
   The audio is loaded from `./data/<bookId>/<audioFile>` in the static build (`/data/...` in dev).
   Note: the audio is not redistributable unless you have the rights to it.

### Only some chapters (for a zip of a handy size)

A book of many chapters has hours of audio; the build of the whole of *War and Peace* Tom 1 is about 400 MB. Set
`VITE_SEGMENTS` to build only the chapters you want, for example the ones `link` has been run on in full:

    VITE_BOOK_ID=wp VITE_SEGMENTS=1 npm run build          # chapter 1 only (6.6 MB)
    VITE_BOOK_ID=wp VITE_SEGMENTS=s001-s004 npm run build  # chapters 1 to 4
    VITE_BOOK_ID=wp VITE_SEGMENTS="1-3,7" npm run build    # lists and ranges; ids (`s003`) or plain numbers (`3`)

(PowerShell: `$env:VITE_BOOK_ID="wp"; $env:VITE_SEGMENTS="1-4"; npm run build`.) Unset or empty means the whole book.
Segments are the entries of `audio_index.json`, in its order. `build-tools/bookSubset.ts` (tests: `npm test`) keeps:

- the chosen segments (so the chapter selector lists only them), their cue files and their audio files only;
- the Russian paragraphs they span, every chunk that touches one of them (whole, so a chapter heading that sits in
  the chunk comes along), the English paragraphs of those chunks, and the links of those chunks.

Ids are not renumbered. The build stops if a segment is not in the book or the chosen chapters have no chunks
(chunks are made per chapter, so a chapter that `chunk` has not run for cannot be built); a chapter without a cue
file gives a warning (it plays but does not highlight). `dist/` is overwritten by each build, so zip it before the
next one: `cd dist && zip -r ../wp-ch1-4.zip .` (Linux, macOS, Git Bash) or
`Compress-Archive -Path dist\* -DestinationPath wp-ch1-4.zip` (PowerShell). The audio is not redistributable.

In dev (`npm run dev`) nothing is bundled: `virtual:book` is empty and the app fetches the JSON over http.

`vite.config.ts` sets `base: './'` and strips `crossorigin` and `type="module"`
from the built `index.html`, which `file://` needs.
