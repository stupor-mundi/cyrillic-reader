# Progress log

Newest entries first. Tag each entry with the machine: `[laptop]` (personal laptop, main dev
machine with data, audio and test runs) or `[idle]` (the secondary machine, low-risk work only).
Each entry: what changed, which files, what is still open. Read `PROJECT.md` first.

## Next / blocked on the other machine

- `[laptop]` Windows check (planned, on a Windows work laptop, with a few small books): fresh clone, JDK + Maven +
  Node (+ Python for `transcribe`), then the whole route for two small books (`epub2json` ... `link`), `npm run dev`
  for each book (`$env:VITE_BOOK_ID="<id>"`), and `npm run build` for each, opened via `file://`. The web part was only
  tested on Linux (2026-12-05 entry); look for path, line-ending and shell-syntax problems in the tools and READMEs.

- `[laptop]` Next book (War and Peace, whole text from EPUBs): `epub2json` and the `textprep` bridge exist (2026-12-01
  entries). Next, in order: (1) (done 2026-12-02) `segment` takes chapters from `heading` data in `ru.json`; (2) (done 2026-12-02, `chapmap`, used by `chunk --chapter`) find the English chapter starts for each Russian chapter; (3) footnotes: (step 1 done 2026-12-05: `epub2json` links markers to notes and `ru.json` has `notes`; the earlier
  decision of 2026-12-02 to leave them out is superseded because the narrator reads them). They stay in `.src.json` as kind `note`. In the Russian volume they are Tolstoy's own Russian translations
  of his French passages (394, one list at the end; every marker links to its note by id, which `epub2json`
  currently drops, so adding the id would give an exact mapping); in Maude's English there are 22, after each
  chapter, mixed with translator notes. Idea for later: a `notes` list on the Russian paragraph in `ru.json`,
  shown on tap in the reader. Answered 2026-12-03 (sample transcripts): the narrator does not read the French; he reads
  the Russian translation of it (the footnote text) in its place, so the footnotes matter for `align` (see the entry of that date).
  (Part 1 transcribed and `align` rebuilt on 2026-12-05, see that entry.) (4) `align`: the chapter anchor was the heading text ("I."), which will not
  match how it is spoken, and spoken headings differ between books. Design to build, not tied to one convention:
  anchor on the first ~30 body words (search the start of the transcript), keep the transcript words before it as
  `preamble` in the cues for diagnostics, give the heading paragraph a cue only if the preamble plausibly matches
  it (optional hints from `heading.level` / `number`: "первая", "один", part before chapter, never deciding),
  per-chapter confidence report that flags outliers; optional explicit chapter-to-MP3 mapping for audio that does
  not have one file per chapter; outros handled at the end the same way. Look at real spoken headings first.
  Known case to test against: in the *Captain's Daughter* audio the preamble differs per chapter (chapter 1: author,
  title, proverb, "Глава первая", chapter title, epigraph; chapter 2: only the chapter title), so no fixed pattern
  per book works. Epigraphs are kept as body paragraphs by the EPUB route (they were cut by hand from `ru.txt`);
  spoken ones should get cues, unspoken ones stay unmatched; watch for an epigraph confusing the body anchor.
  Not done yet: a profile for the Russian *Captain's Daughter* 1978 edition with a `documents` rule for the 1960 one
  and a labels file for its appendix and notes; label corrections by LLM.
- `[laptop]` Plan for progress (the author's order): find another book and audiobook, then (1) work out the
  workflow first: run Whisper on the chosen audio, then clean the text with an LLM using the transcript (see
  "Next book" in the Todo list); (2) depending on the size of that book, try to cut the LLM cost (see "reduce LLM
  cost"). Blocked on the author choosing the book and audio.
- Sort the "Todo (not yet prioritized)" list below into priorities.

- `[laptop]` English links: all three levels are done for the whole book (words: 8,641 links, run 2026-11-30).
  Judge the words of other chapters by eye and ear in the reader (`?conf=` to try thresholds). A run prints its
  real token usage at the end; `--dry-run` shows the number of calls. Later: a verification signal for the score. Chunk `c000031` has no links (see the 2026-11-30 entries). Phrase size is
  set by the prompt ("about 2 to 10 words", median 4 Russian words); change it in `PhrasePromptBuilder.java`.
- `[laptop]` Listen-check the new `wordStarts` (sample about 15 words per chapter); the automated check
  agrees with the aligner by construction, so it is not independent proof.
- `[idle]` Small safe fixes (see "Open small tasks").
- Undecided: a parent pom (`tools/pom.xml`) for shared Java and plugin versions. Leaning against it for now (the four
  poms are short and were just aligned). Revisit if more tools are added or the poms drift again; the clean moment
  is after `align` gets its JUnit setup, so all four convert together. A `tools/build-all` script was suggested as a
  lighter alternative.

### Todo (not yet prioritized)

Collected 2026-11-30; add new items here, then sort them (P1/P2/P3) in one pass.

- Specification and verification tools: a list from the author (2026-12-05) to pick some from, whenever it fits;
  it does not change the order of the current tasks. Nothing is decided; the list is only recorded.
  Where it comes from: the author looked into how software written by LLMs can be specified more formally and
  validated more. Many of the tools only fit projects with APIs and services; this project is a chain of
  command line tools that pass JSON files, a Python script and a static web reader.
  First view (provisional, to be checked when picking): most likely to fit are JSON Schema (the file contracts
  between tools), property-based tests with jqwik for the Java tools (matchers, chunk merge), mutation testing
  with PIT (are the `align` tests strong enough), regenerate-and-compare (golden output of a known book such as
  `pushkin_kd`), ADRs (decisions are now spread over `PROJECT.md` and this log), and the existing AGENTS.md and Cursor
  rules. Probably not worth it here: API and service tools (OpenAPI, AsyncAPI, Protocol Buffers, Avro, Smithy,
  TypeSpec, Pact, Schemathesis, Cedar, OPA), formal models (Alloy, Quint, TLA+: nothing concurrent or distributed),
  Rust verifiers (Kani, Verus, Creusot), C4 and Structurizr (system too small), and the other property-testing
  libraries (Kotest is Kotlin, Hypothesis is Python, QuickTheories and junit-quickcheck overlap with jqwik).
  Spec-driven workflows (Spec Kit, OpenSpec, Kiro, BMAD) are a heavier process; maybe borrow ideas only.
  - Data and API contracts: JSON Schema, Avro, Open Data Contract Standard, OpenAPI, AsyncAPI, Protocol Buffers,
    TypeSpec, Smithy
  - Behaviour specs and requirements: Gherkin, EARS, Example Mapping, Specification by example
  - Property-based testing: jqwik, Kotest, QuickTheories, junit-quickcheck, Hypothesis
  - Formal models: Alloy, Quint, TLA+
  - Policy: Cedar, OPA / Rego
  - Architecture: Architecture decision records (ADRs), C4 model, Structurizr, ArchUnit
  - Spec-driven AI workflows: Spec Kit, OpenSpec, Kiro, BMAD Method, AGENTS.md, Cursor rules
  - Testing of tests and contracts: PIT, mutation testing, Pact, Schemathesis, regenerate-and-compare
  - Rust and verification: Rust, Kani, Verus, Creusot

- Read a sample of word links from chapters 2 to 14 in the reader (only chapter 1 has been checked by eye);
  decide whether the default threshold 0.6 is right for words.
- A verification signal for link scores (a second, independent check; the model's label barely tells links apart).
- Chunk `c000031` has no links; look into why and fix.
- Listen-check `wordStarts` (about 15 words per chapter).
- Transliteration show/hide toggle for the three-column text.
- Guard against two quick chapter switches overlapping.
- Decide on a parent pom (`tools/pom.xml`) or a `tools/build-all` script.
- `align`: add the JUnit setup, then simulated-ASR-error tests before touching the matcher.
- Click a word to jump the audio to it (seek by `wordStarts`). Form not decided: in the ticker, in the main
  three-column display, or both; also whether a click seeks only or also pauses/plays.
- Keep the English roughly level with the Russian being read: the English column is sometimes far above or below
  the current Russian line. Idea: pad the columns vertically (spacers) so the linked English sits at about the
  same height as the current Russian word. Links exist for all levels but not for every word (e.g. chunk
  `c000031`), so it needs a fallback (nearest link, or paragraph/chunk level). The text can't be
  compressed, so only padding (adding space) is possible. Which side gets it depends on the case, not one fixed
  rule: if the English sits above the Russian, pad the English (above the linked text, pushing it down); if the
  English sits below, pad the Russian and transliteration (above the current text, pushing them down). The
  Russian and transliteration are padded together, the English on its own.

- Research: could any of our LLM calls be faster or cheaper with a "System 1" decision model? Found
  (web search, 2026-11-30): Jev, by TypeSafe AI ([docs](https://docs.typesafe.ai/primitives/noul),
  [overview](https://www.thoughtworks.com/en-us/insights/blog/generative-ai/jev-decision-models-what-need-know-why),
  [benchmark paper](https://arxiv.org/abs/2609.37647v2)). It does not generate text: given a state and typed
  questions it returns probabilities in one pass: Noul (yes/no, probability of yes), Choice (one of up to 255
  options) and Score (a 2 to 10 level rubric). Priced at US$0.042 per million input tokens, output free; up to
  32k tokens per request. The paper reports good calibration, but weaker results on low-resource languages,
  noisy labels and rubric judgments, and binary probabilities need a tuned threshold.
  Fit for us: not for generating links or chunks (it can't return spans), but for checking them. Idea: one Noul
  per link ("is this English the translation of this Russian?") gives a real verification signal for the scores,
  mainly for the 1,175 medium and 230 low word links and the lower-scored phrases and sentences. Rough cost
  guess (not measured): about 16k links at about 100 tokens each is about 1.6M input tokens, roughly US$0.07.
  To test first: how well it handles Russian/English pairs, by comparing its answers with the chapter 1 links
  we already read by eye (the high word links are right, medium and low about half wrong). Needs an API key and
  account with TypeSafe; the data would leave the machine (the book text is public domain, the audio is not sent).

- Research: reduce LLM cost for a much longer book (for example War and Peace). This book has 30,178 Russian and
  38,662 English words; War and Peace is roughly 15 to 20 times as long (about half a million Russian words, an
  estimate), so the level 3 run alone would be about 7M input and 6M output tokens, and levels 1 and 2 and
  `chunk` come on top. Both tools use `claude-sonnet-4-6`. Ideas, none tried:
  - Output tokens dominate the price and are most of the call: the echoed `ruText`/`enText` is a big part of
    them. Try a shorter echo (first and last word of each span) and compare how many links survive the check.
  - Message Batches API (asynchronous, about half price; time does not matter to us) for all `link` and `chunk`
    calls. Prompt caching only helps if the fixed instructions are long enough to be cached; check.
  - A cheaper model (a Haiku-class one) for levels 2 and 3, judged on chapter 1 against the links already read by
    eye; keep the stronger model for `chunk` and level 1.
  - Do less: raise `WordLinker.MIN_PARENT_SCORE` or `MIN_WORDS`, skip the medium words (they are hidden by default
    anyway), or run level 3 only for the chapters being read (words are optional for the reader).
  - Cache raw model answers on disk, keyed by the prompt, so a change to the resolver or the thresholds can be
    re-applied without calling the API (chapter 1 words were run twice).
  - Larger batches where the instructions are a large part of the input (check the ratio per call).
  - A cheap non-LLM first pass for level 1 (length-based sentence alignment, or multilingual embeddings), with the
    LLM only for the uncertain stretches; Russian morphology makes a statistical word aligner a harder case.
  - First step for any of these: print the token and call counts per level (already printed per run) and a cost
    estimate in `--dry-run` so the options can be compared.

- Next book, and what a person who clones the project would do (no example book can be published, copyright).
  Assume the cloner works with an LLM, but maybe not a local agent like Cursor (not sure), so the workflow must
  not depend on one tool. Parts to design:
  - Input cleaning: for the first book the author cleaned the text by hand. For the next book, involve an LLM at
    file level (find headings, page numbers, footnotes, hyphenation and encoding damage, chapter boundaries;
    produce a cleaned file and a short report of what was changed) and keep the result checkable by a human.
  - Audio: an LLM cannot listen. Invent a workflow where the human is the audio helper: for example the tools
    produce a short list of spots to check (chapter starts, low-confidence alignment stretches, a sample of words)
    with timestamps, the human listens and answers (ok / earlier / later / wrong text), and the answers go back
    into the pipeline as a small corrections file. Only worth wrapping once it has worked on a real book.
  - Order of steps: choose the audio and run Whisper (`transcribe`) first, then let the LLM use the transcript
    when preparing the text. The transcript is the audio in text form, so the LLM can compare it with the book
    text: what the reader actually says (chapter headings, epigraphs, omitted or added passages, spelling and
    numbers as spoken) against the text on the page; where the narrator reads a different edition; what to
    cut (page numbers, footnotes, editor's notes that are not read). This also lets the LLM find chapter
    boundaries and the start paragraph (`startParagraph`) of each audio file, which `align` needs as an anchor.
    Caveat: the transcript has Whisper's own errors, so the book text stays the truth for spelling and the
    transcript is only evidence for what is read, not what to write. This turns the cleaning step into a
    comparison of text and transcript, not a read of the text alone, and reduces how much the human has to
    listen.
  - Form: unclear. Options: a README/guide (a step-by-step `docs/NEW-BOOK.md`, with prompts a person can paste
    into any LLM), another tool in `tools/` (for example `clean` or `review`), or both. Decide after trying the
    workflow on the next book by hand and noting what is repetitive.
  - Keep in mind: `data/` stays gitignored, no audio or word timestamps committed; the repo should describe the
    steps and ship no book, and it must still build and run with no data (the `file://` build).

### Open small tasks (safe for the idle machine)

- Transliteration show/hide toggle (for the three-column text; the ticker has its own on/off checkbox).
- Chapter switching has no guard against two quick switches overlapping (the slower cue load could win).

## Log

### 2026-12-05 `[laptop]` (web: static build of chosen chapters, `VITE_SEGMENTS`)

- Why: the whole-book build is about 400 MB (the audio), and only some chapters have the expensive links, so a way to
  make a zip of just those. `VITE_SEGMENTS` (ids or numbers, ranges and lists: `s001-s004`, `1-3,7`; empty = all) is read by
  the `books` plugin in `vite.config.ts`; `web/build-tools/bookSubset.ts` (pure functions, 6 tests, `npm test`,
  needs Node 22.18+) cuts the book: the chosen segments, the Russian paragraphs they span, every chunk touching one (whole),
  its English paragraphs and its links; cues and audio only of the chosen segments. Ids are not renumbered. The plugin
  now writes the JSON into `dist/data/<id>/` itself and copies only the audio files named by `audio_index.json`.
- Checked (Linux): `VITE_SEGMENTS=1` gives a 6.6 MB `dist/` (1 segment, 35 chunks, 43 RU / 45 EN paragraphs, 796 links, 1 cue
  file, 1 MP3); from `file://` in headless Chrome: 35 rows, 1 chapter in the selector. `s002-s004,7` gives exactly those
  4 cues and MP3s. Unknown, backwards and empty-result specs stop with a message. The full build is unchanged in
  content (65 MP3s, 25 cue files, 407 MB). `tsc` clean. No zip tool: zip `dist/` with `zip` or `Compress-Archive` (README).
- The data of `wp` has chunks for chapters 1-25 only (Part 1), so those are the chapters that can be built.

### 2026-12-05 `[laptop]` (web: grey page, stepped English highlight)

- `styles.css` only: page background 10% grey (`hsl(0,0%,90%)`; top bar and ticker stay white), English column 30% grey
  (`.col.en`, lightness 70%), English highlight levels stepped towards white (sentence 80%, phrase 90%, word white), so
  contrast grows with the level; active-word yellow lightened to `#f9f08e` (old `#f5e642` plus 40% white); chunk
  separator darkened to 20% grey so it stays visible. READMEs updated. Looked at in the reader by the author: good.

### 2026-12-05 `[laptop]` (web: books read from `data/`, no copies or symlinks; works the same on Windows)

- Problem: the reader needed each book copied or symlinked into `web/public/data/<bookId>/`; symlinks are unreliable
  on Windows and copies go stale. Now `vite.config.ts` has one `books` plugin and `VITE_DATA_DIR` (default `../data`,
  relative to `web/` or absolute): in dev a middleware serves `/data/<bookId>/...` straight from the data folder
  (GET/HEAD, range requests for audio, stays inside the folder; anything else falls through); in a build the virtual
  module `virtual:book` (declared in `src/virtual-book.d.ts`) holds the one book's JSON (it replaces the `@book`
  alias and `import.meta.glob` in `staticData.ts`, which also avoids glob path quirks on Windows), and only the
  app files are copied to `dist/data/<bookId>/`. `web/public/data/` is not used any more (removed the `wp` symlink
  and the stale `pushkin_kd` copy, which was a subset of `data/pushkin_kd`).
- Checked on Linux: `tsc` clean; `VITE_BOOK_ID=wp` and `pushkin_kd` builds each hold only their own text (4.4 MB bundle
  for wp; 409 MB / 209 MB `dist/`); the wp build opened from `file://` in headless Chrome: 648 rows, 76 options; dev
  server: JSON 200 `application/json`, audio 206 with the right bytes for a range request, HEAD gives length and
  `Accept-Ranges`, `..` paths do not leave `data/`. Not run on Windows itself.
- Docs: README and `web/README.md` no longer mention symlinks or copying; they give PowerShell forms for setting
  `VITE_BOOK_ID` and `ANTHROPIC_API_KEY` and for the align batch loop. Still bash-only: `tools/align/scripts/golden-check.sh`
  (a developer check; needs bash and `jq`, Git Bash works).

### 2026-12-05 `[laptop]` (web: the static build holds one book)

- Problem: `staticData.ts` globbed `public/data/*/...` eagerly, so with two books both went into the bundle (also in
  dev), and `vite build` copied all of `public/` (all books, all audio) into `dist/`. Now `vite.config.ts` sets the alias
  `@book` to `public/data/<VITE_BOOK_ID>` (build) or to nothing (dev), `staticData.ts` globs `@book/...`, and a build
  plugin copies only that book's app files (`ru/en/chunks/links/audio_index.json`, `cues/`, `audio/`; symlinks followed)
  into `dist/data/<bookId>/`. A build without `VITE_BOOK_ID` or without the folder stops with a message.
- Checked: `VITE_BOOK_ID=wp npm run build` gives a 5.5 MB bundle with only War and Peace text (409 MB `dist/`, mostly
  audio); `pushkin_kd` the same for Pushkin (210 MB). Headless Chrome opened the `wp` build from `file://`: 648 rows,
  all chapters in the selector. Dev server with `pushkin_kd`: loads, no bundled JSON. `tsc` clean.
- Switch book: `VITE_BOOK_ID=<id> npm run dev` / `npm run build`; no copying needed if `public/data/<id>` is a symlink.
  `web/README.md`, README and PROJECT.md updated.

### 2026-12-05 `[laptop]` (docs catch-up)

- Root `README.md` and `docs/PROJECT.md` were behind: they still said the align anchor is the chapter heading, that
  nothing reads the chapmap output and that `epub2json` is not wired in, and they lacked `align.json`, `notes` in
  `ru.json`, phrase/word links, `link --status`, the extra files in the data layout and the second book (`wp`). Updated.
  The tool READMEs (`align`, `chunk`, `link`, `textprep`, `epub2json`) were already current.

### 2026-12-05 `[laptop]` (link: `--status`)

- New `link <dataDir> <bookId> --status` (`StatusReport`, `StatusReportTest`; 75 tests pass): per segment and level,
  chunks with links out of chunks that could have them, plus cue files, plus checks (chunk without links in a segment where
  the level was run, ids not in `ru.json`/`en.json`, duplicate or out of order paragraphs, gaps in the Russian run). No
  model calls. `wp` now: sentences 192/640 (chapters 1 to 7 done), phrases 178/178 of those, words 29/175 (chapter 1 only);
  no problems found. `pushkin_kd`: everything done except two known chunks (`c000031`, `c000279`).
- Use it before and after each batch of chapters to see what is left; it replaces reading these notes for that.
- Output made clearer: every cell says `done`, `part`, `todo`, `waits` (level above not run) or `-`, and a "Still to run"
  section names the segments per level (`wp`: sentences `s008-s025`; phrases wait for them; words `s002-s007`).
  77 tests pass.

### 2026-12-05 `[laptop]` (link: War and Peace chapters 2 to 7, levels 1 and 2)

- Ran level 1 and level 2 for `s002`..`s007` (`data/wp/links.json`, not committed); with chapter 1 that is chapters 1 to 7.
  Chapter 1 cost about US$1 in total (user's figure). Level 2 is the slow part: about 7 s per call (long answers),
  level 1 about 1.5 s; a 44-chunk chapter takes about 5 minutes at level 2.
- Chapter 4 had one chunk without links (`c000121`, four attempts all rejected: its English side started one paragraph
  early). Hand edit in `data/wp/chunks.json`: `en-000167` moved from `c000121` to the end of `c000120` (backup
  `data/wp/chunks.bak-before-c000121-fix.json`); chapter 4 re-run, no failed chunks. Other chunks without links are
  only the ones without English (`c000107`).
- Idea: a `link` failure of this kind (a long run of English before the first matching sentence) points to a misplaced
  English paragraph at a chunk border in `chunks.json`; worth a check for other failed chunks in later chapters.
- Reader check: `web/public/data/wp` is a symlink to `data/wp` (gitignored with the data); run with
  `VITE_BOOK_ID=wp npx vite` (no need to change `.env.local`). Chapter 1 loads, audio plays, Russian, transliteration and
  English highlight in sync (a French letter paragraph shows the English phrase lit while the French word is spoken).
  The chapter selector lists 65 chapters (the audio index covers all of Tom 1), but only 1 to 25 have text and cues.
- Level 3 (words) run for `s001` only: 30 calls, 28,038 input and 16,646 output tokens, 437 word links kept (37 dropped),
  about 3 minutes. Not looked at by eye yet. Next: chapters 8 to 25 (levels 1 and 2) in groups.

### 2026-12-05 `[laptop]` (link: Part 1 of War and Peace, chapter 1 test)

- Dry run for all of Part 1 (level 1): 648 chunks, 2,844 Russian and 2,942 English sentences, about 495 model calls
  (153 chunks are 1:1 or one-sided and need none). `link` needs network access outside the sandbox.
- Ran `s001` level 1 and level 2 (`data/wp/links.json`, not committed). Level 1: 32 calls, 23,601 input and 3,307 output
  tokens; 117 sentence links (112 high, 5 medium); 98.7 % of Russian words covered. Level 2: 31 calls, 34,542 input and
  18,103 output tokens; 242 phrase links kept (18 dropped), 76.7 % of the Russian words in linked sentences covered.
  Cheap: about US$0.07 and US$0.37 at assumed Sonnet prices. Not looked at by eye yet. Level 3 (words) not run.
- Next: look at chapter 1 in the reader, then decide on more chapters (level 3 is the expensive one, optional).

### 2026-12-05 `[laptop]` (chunk: Part 1 of War and Peace, all 25 chapters)

- Ran `chunk --chapter N` for N = 1..25 in batches (dry run first). `data/wp/chunks.json` has 639 chunks: every Russian
  paragraph up to `ru-001195` appears exactly once, English ids are in order. Not committed (`data/`).
- Chapter 4 was run twice (first result had rows of up to 13 Russian paragraphs; second max 9); backup of the earlier file:
  `data/wp/chunks.bak-before-ch4-rerun.json`. Chapter 18 failed once with `IllegalArgumentException: lastRuCovered
  'ru-000902' is not in candidates` (the model named a paragraph outside the window; this is not covered by the
  retry-on-validation-failure path, so the run stops; re-running the chapter worked). Idea: treat it as a validation failure.
- Hand edit: `en-000113` was in both `c000111` and `c000112`; removed it from `c000112`. A re-run of chapter 4 may bring
  it back (the English start in `en_chapters.json` is 114 but the window looks 15 paragraphs back).
- Chapters 21 and 23 were re-run (coarse first time: avg 5.0 and 6.3 Russian paragraphs per row; now 4.1 and 3.3, max 7
  and 8); backup `data/wp/chunks.bak-before-ch21-23-rerun.json`. The file now has 648 chunks, checks still pass (every
  Russian paragraph once, no English paragraph twice).
- Granularity varies per chapter: most are 1 to 3 Russian paragraphs per row; coarser: ch 4 (4.6), 6 (2.7), 9 (3.4), 11,
  13, 21 (5.0, max 9) and 23 (6.3, max 10). Could re-run those if the reader shows the rows too long.
- Rows without English: chapter headings `V.` (`c000193`), `VIII.` (`c000392`), `c000621`, `c000914`, `c001062` (Maude's
  chapter numbering differs from the Russian) and two single paragraphs (`c000107`, `c000364`), and `c001133`.
- Next: view it in the reader (`VITE_BOOK_ID=wp`, copy `data/wp` into `web/public/data/wp`, needs `links.json`
  only for English highlighting), then decide about `link` for Part 1.

### 2026-12-05 `[laptop]` (align: body anchor, spoken footnotes; Part 1 aligned)

- `tools/align` no longer looks for the heading. All words of the content range are aligned to the whole transcript;
  `Aligner.bodyStart` first finds where the body begins (the first 100 book words against a sliding window of the
  first 300 transcript words, latest position among equally good ones, so a preamble that repeats the first words,
  like the *Captain's Daughter* epigraph "Да кто его отец?", is not taken for the text; 0 when no position fits).
  A lone chance pairing right before the text is dropped (`dropLonePairsAtStart`). The spoken words before the first
  matched paragraph are printed as `preamble:` on stderr (warning above 60 words). `startParagraph` is now only
  checked for existence. `FuzzyMatcher` is no longer used by `Aligner` (its tests remain).
- Footnotes: `ru.json` `notes` are read (`Note`, `Paragraph.notes`). Setting `notes` in the new optional
  `<dataDir>/<bookId>/align.json` (`"spoken"`, `"ignored"`, `"auto"`; default `auto`) controls whether the note text
  is matched at its marker (`BookWords`), both for the chapter alignment and for `wordStarts` (so words after a note
  are not paired with a similar word inside it). The French text itself stays in the book words and simply stays
  unpaired, so it is spread over the time the translation is read. `auto` runs both and takes the notes if they pair at
  least max(10, 2% of transcript) more transcript words. `data/wp/align.json` is `{"notes": "spoken"}` (auto flipped
  between chapters with few notes). Output JSON is unchanged.
- Tests: `NotesAndStartTest` (new), two renamed in `MainEndToEndTest`; 93 pass. `golden-check.sh data pushkin_kd`:
  13 of 14 identical; `s001` differs on purpose: the first cue used to start at 30.23 ("отец?" of the epigraph), now at
  34.402 ("Отец мой Андрей...", which is what the README example already showed).
- Ran all 25 chapters of Part 1 (`data/wp/cues/s001`-`s025.json`, not committed): 1,146 of 1,168 paragraphs have a cue,
  every chapter's preamble is just the spoken title ("Глава третья."; chapter 1: author, title, part, chapter).
  Unmatched: the `————` scene breaks (7), one French phrase (ru-000535), and the French letters of `s022`
  (ru-000992...ru-001007, 14 paragraphs).
- Known limitation: a footnote that translates several paragraphs (the letters in chapter 22, one note on the first
  paragraph of each letter) gives one long cue on that first paragraph; the following French paragraphs get none.
  Idea: split the note's words over the next foreign-script paragraphs.
- Open: listen-check some cues (start of chapters, a few French dialogue paragraphs); decide about the long-note case.
  The main reader cannot show `wp` yet (no `chunks.json`), so there is a throwaway check page in `temp/listencheck/`
  (not committed): `python3 temp/listencheck/serve.py`, then `http://localhost:8765/temp/listencheck/index.html?seg=s001`
  (word highlight from `wordStarts`, click a paragraph to play it, jump buttons for notes; red = no cue).

### 2026-12-05 `[laptop]` (footnote links, step 1)

- `epub2json`: every removed footnote marker is now recorded on its paragraph as `noteRefs` (`at`, `to`, `note`).
  `at` is the position in `text`; `note` is the index of the paragraph holding the id the marker links to (same
  document, or the file named in the link; ids are looked up per document, so volumes that reuse `cite_note-1` do
  not mix). New `NoteRef`, `NoteLinker`; `BlockExtractor` collects the ids of blocks and inline elements as link
  targets. The summary prints how many markers were linked. Text and `refs` are unchanged.
- `textprep`: a paragraph with linked notes gets `notes: [{at, text, src}]` in `ru.json` / `en.json` (`↑` removed from
  the note; `at` corrected for cleaning and for splitting of long paragraphs, new `NoteMapper`). `web/src/types.ts`
  has `ParagraphNote` and the optional `notes`; READMEs of both tools updated. The contract change is additive.
- Checked on *War and Peace* Tom 1: 398 of 398 markers linked, 394 of them to the 394 notes (one each, no note
  unused; the other 4 are in the "about this edition" page). Regenerated `data/wp/ru.src.json` and `ru.json`: the
  paragraphs are identical to before, plus 394 notes on 330 paragraphs; `en.json` identical. The markers sit
  right after the French passages.
- Transcribed Part 1 (WhisperX, CPU): `data/wp/words/s001.json`..`s025.json`, 38,585 words in total (not committed).
  A laptop suspend froze the last file mid-run; it was rerun. Use `systemd-inhibit` for long runs.
- Not done yet: `align` anchoring on body text and the `notes` option
  (`"spoken" | "ignored" | "auto"`), which is the reason for this work.

### 2026-12-03 `[laptop]` (War and Peace Tom 1: sample transcripts, what the narrator says)

- Moved the data to `data/wp/` (ru/en json, `en_chapters.json`, `audio.json`, 65 MP3s in `audio/`) and ran `segment`:
  65 segments, all with audio. Transcribed samples with WhisperX (first 3 min of s001, s002, s010, s026, s033, s047,
  s056; last minute of s001 and s025), in `temp/clips/` (not committed; derived from audio). Run `transcribe.py` with
  `tools/transcribe/venv/bin/python` and `HF_HUB_OFFLINE=1` (models are cached; without it the sandbox blocks the
  Hugging Face check). The torchcodec warning is harmless.
- **Spoken chapter starts differ per chapter**, as feared: s001 "[Лев] Николаевич Толстой. Война и мир. Том первый. Часть
  первая. Глава первая." (no chapter title); s002: nothing, the body starts right away; s010 and s056: "Глава 10" (Whisper
  writes the number as digits); s033: "Глава восьмая"; s026: "Часть вторая. Глава первая."; s047: "Часть третья Глава первая".
  About 1 s of silence first, the preamble is under 6 s. Roman numerals in the text, ordinals or digits in the ASR, or
  nothing at all: this confirms anchoring on body text and not on the heading.
- **The narrator reads the Russian translation of the French, not the French.** s001: the text has "Eh bien, mon prince.
  Gênes et Lucques ne sont plus que des apanages, des поместья, de la famille Buonaparte." and the audio says "Ну,
  князь, Генуя и Лукка поместье фамилии Бонапарте"; at the end of the chapter the text has "Lise (la femme du jeune
  Болконский) ... Ce sera dans votre famille, que je ferai mon apprentissage de vieille fille." and the audio says
  "с Лиз, женой Балконского ... Я в вашем семействе начну обучаться ремеслу старой девицы". That is the footnote
  text (Tolstoy's own translation). Consequences for `align`: French passages in `ru.json` have no matching speech
  and the spoken translation has no matching text, unless the footnote translation is put into the text for
  matching. So the footnotes (parked, see the "Next" item) probably have to come before a good `align` of this book.
  Not yet checked how consistent this is through the book (whether every French passage is replaced, and mixed
  sentences).
- Scene breaks: `ru.json` has 14 "————" paragraphs (also as the last paragraph of a chapter, s025); they are not
  spoken and must not break the matching.
- ASR errors seen: "Лев" heard as "Олег", names mangled ("Болконский" as "Балконский", "эскадрон" as "эскандрон");
  expected, the matcher already tolerates them.
- Chapter ends: s001 and s025 end with the last text words and no outro (checked on two chapters only).
- Next: design the body-text anchor for `align` with this in mind; decide how to handle the footnote translations
  (use footnote text as an alternative text for the French paragraph, probably); then transcribe the Part 1 chapters.

### 2026-12-03 `[laptop]` (segment: audio order from config)

- The 65 MP3s for *War and Peace* Tom 1 (deti-online, version 2, 14.4 h, mono 64 kbit/s) are in `temp/` as downloaded:
  `deti-online.com_-_tom-1-chast-P-glava-N.mp3`. File-name order would put `glava-10` before `glava-2`, so `segment`
  now reads an optional `<bookId>/audio.json` with `order.pattern` (numbers captured by the regex are the sort key,
  group by group) and `unmatched` (`error`/`ignore`). No pattern: file-name order as before, plus a warning when the
  names are not in numeric order. Files are used as downloaded; nothing is hardcoded for any site.
  `AudioConfig`, `AudioFiles`; tests in `AudioFilesTest`.
- Checked on the real files (65 chapters, 65 files, in a scratch copy): s001 = chast-1-glava-1 ... s026 = chast-2-glava-1 ...
  s065 = chast-3-glava-19. A config for the book is in `temp/data/wp/audio.json` (not committed; `temp/` and `data/` are ignored).
- Still to do: put the MP3s in `<dataDir>/wp/audio/` (not moved yet), and only Part 1 has English.
- Accepted as good enough for now. Revisit when more audiobooks are tried: look for naming schemes the
  numbers-from-a-pattern approach does not cover (roman numerals or words in names, several chapters in one file,
  one file per part, extra intro/outro tracks) and extend `audio.json` only for cases that actually turn up.

### 2026-12-03 `[laptop]` (note: War and Peace audio source)

- *War and Peace* audio source: "Deti online" offers the audiobook in two versions (version 1 and version 2). The
  author is downloading **version 2**. Keep this in mind when comparing spoken headings and preambles with other
  recordings, and note the version if results differ.
- Scope decided: the Russian Tom 1 EPUB (Parts 1 to 3, 65 chapters) is fine as it is; with Maude's Book 1 only
  Part 1 (25 chapters) can get English for now. Appending later volumes keeps existing IDs valid.

### 2026-12-02 `[laptop]` (chunk: one chapter at a time)

- `tools/chunk` has `--chapter N|sNNN` and `--dry-run`. A chapter run takes the Russian range and the English start
  from `en_chapters.json` (`ChapterSelection`), hides English paragraphs used by other chapters, numbers its chunks
  from its first Russian paragraph (no ID collisions, no renumbering of other chapters) and merges into `chunks.json`
  (`ChunkMerge`, replaces only its own chunks). No source paragraph is cut. Whole-book runs are unchanged
  (`ChunkAligner` now works on a `ChunkRange`; `ChunkRange.whole` is the old behaviour). Details in `tools/chunk/README.md`.
- Tests: `ChapterRunTest` (selection, ranged run with a fake model, merge); `mvn package` passes. Not run against
  real data or the API (this checkout has no `data/`): first try `--chapter 1 --dry-run`, then a real run on one
  short chapter of *War and Peace* and look at the chunks in the reader.
- Open: chapters where `chapmap` flags `review` (not found, or a poor fit) need a look before chunking. Text between
  segment boundaries that belongs to no segment (part headings) is chunked with the chapter before it; check that
  this looks right in the reader.

### 2026-12-02 `[laptop]` (chapmap: English chapter starts)

- New tool `tools/chapmap` (Java 21, 12 tests): `ru.json` + `en.json` -> `en_chapters.json`, the English paragraph
  where each Russian chapter starts. Method (details in its README): text length gives a rough place; proper names
  (first three consonants of a rough transliteration, so "Пьера" = "Pierre") and years around the boundary give
  the content score; a dynamic program picks one boundary per chapter in order, with a bonus for boundaries right
  after an English heading and a penalty for chapter lengths that break the length ratio; a paragraph-level step
  (lengths, dialogue shape) when both texts are paragraphed alike; chapters beyond the end of the English are "not
  found". Output has score, margin, fit and a `review` flag per chapter.
- Results (data in `temp/`): *War and Peace* Russian vol. 1 vs Maude Book One: 24 of the 25 Russian Part One
  chapters start exactly on an English chapter heading, chapter IV starts 18 paragraphs into English chapter IV
  (a real re-cut; English V, VIII and IX lie inside Russian chapters 4 and 6, as found before); the 40 chapters
  of Parts Two and Three are "not found" (no English for them yet). *Captain's Daughter* (run through epub2json
  and textprep into `temp/data/kd2`; `data/` untouched): 14 of 14 on the English headings.
- Found on the way: paragraph counts can differ a lot between the texts (Captain's Daughter 583 vs 872), so the
  paragraph step is only used when they are within a factor 1.4. Early version without the heading bonus put two
  Captain's Daughter chapters far off their headings.
- Limits (also in the README): the English must start where the Russian does; heading snap and bonus trust that
  translators keep chapter breaks, so a Russian start 1-3 paragraphs from an English heading is moved onto it
  (`snappedToHeading` says when); the `review` flag is a heuristic (several chapters that are right are flagged).
  Nothing reads `en_chapters.json` yet: using it is the next step (e.g. to cut the English per Russian chapter for
  `chunk`, which works on windows of continuous text).

### 2026-12-02 `[laptop]` (segment reads heading levels)

- `textprep` now copies the heading from `<lang>.src.json` into `ru.json` / `en.json`: `heading: {level, number?}`
  (only first part of a split heading). Additive; `web/src/types.ts`, `PROJECT.md` and the README updated.
- `segment`: with `heading` data, chapters are the headings of level `chapter` (`--level` picks another). A chapter
  ends before the next heading of its level, of an outer level (levels in order of first appearance) or of the
  unspecific level `heading`. Title includes the enclosing part ("ЧАСТЬ ПЕРВАЯ, I.") because bare numerals repeat.
  Without `heading` data the old "Глава" prefix rule runs unchanged (the `pushkin_kd` route and its tests).
- Tried on the War and Peace vol. 1 files in `temp/data/wp`: 65 segments (25 + 21 + 19), titles and ranges right.
  Tests: 15 in `SegmentBuilderTest`, 2 `MainTest` (segment); 6 in `SourceJsonTest` (textprep), all pass.
- Not decided: an outer heading ("ЧАСТЬ ВТОРАЯ.") is spoken at the start of the audio of the next chapter but sits
  outside every segment, so `align` starts matching at the chapter numeral; check on real audio.

### 2026-12-01 `[laptop]` (epub2json: EPUB to paragraph JSON, first version)

- Why: the Wikisource TXT export of the Russian *War and Peace* vol. 1 fails (it is built on demand), while the
  EPUB downloads work. So the book text can now come from an EPUB, with no hand cutting.
- New tool `tools/epub2json` (Java 21, jsoup 1.18.3, 28 tests). Reads EPUBs (several joined in order), writes a
  flat paragraph list with the markup signals (tag, class, role, aria-level, epub:type, centered), heading level
  and number from a JSON profile (`profiles/`), removed footnote markers counted in `refs`, notes and front
  matter kept as paragraphs (markup, not cutting). Report with `--inspect`, number checks (gaps, repeats).
  Format and profile are described in `tools/epub2json/README.md`. Not read by any other tool yet. `.gitignore`
  now has `temp/` and `*.epub`.
- Tried on four EPUBs in `temp/` (output in `temp/out/`): Russian *War and Peace* vol. 1 gives 25 + 21 + 19
  chapters (the Cyrillic `Х.` for 10 and the first chapter `I.`, which is a plain div, are handled);
  Maude's English Book One gives 28 chapters; Russian *Captain's Daughter* has two editions in one EPUB and the
  check reports the restart "14 is followed by 1"; the English *Captain's Daughter* matches `en.txt` in all
  872 paragraphs, the Russian one matches 581 of the 583 of `ru.txt`.
- Findings that shape the next steps: translators re-cut chapters (Russian Part 1 has 25 chapters, Maude's
  Book One has 28: Russian ch. 3/4 meet in the middle of English ch. 4, Russian ch. 6 is English ch. 7 to 9),
  so English cannot be taken chapter by chapter. Decided: the full Russian and English texts are needed up front
  for the cheap CPU steps (epub2json, textprep, segment, finding where each Russian chapter starts in the
  English by character names and length ratio); the expensive steps (whisper, align, chunk, link) run chapter
  by chapter on demand, with the English handled as a continuous stream between the Russian chapter bounds.
  Front matter and similar parts that the audio lacks should be marked (a label on paragraphs), not cut, later
  maybe with an LLM and a quick look at the audio config.
- Added in the same session: plain text input (`.txt` files, same JSON, same profiles; profile option
  `txtLines`: join or split). `ru.txt` / `en.txt` of `pushkin_kd` through it give 583 / 872 paragraphs with 14
  chapters, and the existing `ru.json` / `en.json` regroup into them exactly (only `textprep`'s splitting of
  paragraphs over 1200 characters differs). 34 tests. The existing `textprep` route from txt is untouched.
  Profile `en-book-chapter.json` now also matches a heading line that already has its title ("CHAPTER 1. TITLE.").
- Bridge done in the same session (decisions: a mode of `textprep`, not a new tool; `ru.json` / `en.json` keep
  only body and heading so the contracts stay and chunk, segment, align and the web app need no change; labels
  come from rules plus an overlay file). `epub2json` now gives every paragraph a `kind` (body, heading, note,
  front, back, other): labels file, profile `documents` rules, EPUB landmarks, note-like paragraphs, everything
  before the first named heading is front. `textprep` uses `<lang>.src.json` when it exists (per language) and adds
  an optional `src` (index in the source file) to `ru.json` / `en.json` paragraphs, also in `web/src/types.ts`.
  On the War and Peace files: Russian 3,149 paragraphs (3 front, 394 notes, 11 back left out), English 1,179.
  The txt route is unchanged: `ru.txt` / `en.txt` of `pushkin_kd` run in a scratch folder give a `ru.json` /
  `en.json` with the same content as the existing ones (only the key order inside a paragraph differs; the existing
  files come from an older run). 41 tests in `epub2json`, 25 in `textprep`.
- Still open from this session: `segment` only knows "Глава" headings (`CHAPTER_PREFIX`), so bare Roman numerals need its heading detection
  to read `heading.level` (`ru.json` has `src` to find it in the source file); the English chapter-start finder.
  A multi-edition EPUB (Russian *Captain's Daughter*: 1960 commentary plus 1978 text) is handled with a profile
  `documents` rule.

### 2026-11-30 `[laptop]` (todo list collected)

- Docs only, no code. Added "Todo (not yet prioritized)" below "Next": existing open items plus new ones: click a
  word to seek, keep the English level with the Russian (pad whichever side is needed), Jev (System 1 decision
  model) for link verification, LLM cost for a much longer book, and the next-book workflow (LLM-assisted
  cleaning using the Whisper transcript, human as audio helper). Next step: sort the list into P1/P2/P3.

### 2026-11-30 `[laptop]` (English links, level 3 for the whole book)

- Ran `--words` for chapters 2 to 14 (`s002`..`s014`), one chapter at a time: 301 calls, none of the batches
  failed; 401,332 input and 322,581 output tokens (measured, summed from `API usage`); about 1 hour 5 minutes.
  The estimate (about 320 calls, 410k / 345k tokens) was close.
- `data/pushkin_kd/links.json` now has all three levels for the whole book: 2,359 sentence, 5,127 phrase,
  8,641 word links (words: 7,236 high, 1,175 medium, 230 low; 7,226 pass the default threshold 0.6, 8,282 pass
  0.5). Copied to `web/public/data/pushkin_kd/links.json`. Local backup of the full file (gitignored):
  `data/pushkin_kd/links.words-full.json`.
- No code changes; web typecheck clean. Not re-checked by eye: chapters 2 to 14 words (only chapter 1 was read).
- Next: read a sample of words from other chapters in the reader; a score verification signal.

### 2026-11-30 `[laptop]` (English links, level 3: words)

- Added `--words` to `tools/link`: inside each phrase link (score at least 0.6, at least 3 words on both sides)
  the model matches content words, as compact arrays `[ruFirst, ruLast, enFirst, enLast, ruText, enText,
  confidence]`; one side is one word, the other one to three. Checked with the echoed text like the phrases.
- Refactor to share code: `LevelLinker` (units, batches, retries; `PhraseLinker` and the new `WordLinker` extend
  it), `SpanLocator` (the echo check and repair, moved out of `PhraseResolver`), `PhraseUnit.sentence` is now
  `parent`. New: `WordLinker`, `WordPromptBuilder`, `WordResolver`, `WordResponse`. `PhraseReport` takes level
  names. `Main` has one `runLevel` for `--phrases` and `--words`.
- `AnthropicClient` now sums the token usage and `Main` prints it at the end of a run (`API usage: ...`).
- 71 tests pass (14 new).
- Chapter 1 (`s001`): 275 phrase links, 21 calls, 30,189 input and 25,464 output tokens (measured); 629 word links
  kept (532 high, 84 medium, 13 low). The high ones read right; medium and low about half wrong, so for words
  "medium" is worth 0.5 (hidden at the default threshold 0.6, shown with `?conf=0.5`). Chapter 1 was run twice
  (the first run used 0.6 for medium); the file holds the second.
- Web: no code change needed, `links.ts` already lights each level on its own; `.ew-word` is the strongest blue.
  Checked in the browser (sentence, phrase and word light up together; typecheck clean).
- Local backups (gitignored): `data/pushkin_kd/links.bak-20261130.json` (sentence and phrase levels only) and
  `links.bak-20261130-ch1words.json` (with chapter 1 words).
- Not done: words for chapters 2 to 14, a score verification signal.

### 2026-11-30 `[laptop]` (English links, level 2: phrases)

- Level 1 was judged good and committed, and run for the whole book. Level 2 added in `tools/link`
  (`--phrases`): inside each sentence link with at least 8 words on both sides, the model gets both sides with
  numbered words and returns pairs of word spans (any order, disjoint, only where sure) plus an echo of the span
  text. `PhraseResolver` treats the echo as the truth: right numbers are kept, wrong numbers are repaired if the
  text occurs once (score x 0.85), else the pair is dropped. New classes `PhraseLinker`, `PhrasePromptBuilder`,
  `PhraseResolver`, `PhraseResponse`, `PhraseUnit`, `PhraseReport`; `ResponseParser.parse` is generic;
  `LinksFile.merge` is now per level (a level 1 re-run of a chunk drops its phrase links, level 2 keeps the
  sentence links); `AnthropicClient` max tokens 4000 -> 6000 and timeout 2 -> 5 min. 57 tests pass.
- The first run failed on some answers with invalid JSON (an unescaped `"` in the echoed dialogue text) and then
  on empty API credits (nothing was written). The prompt now says to leave quotation marks out of the echo; the
  second run had no failures.
- Chapter 1 (`s001`): 117 sentence links looked into, 18 calls, 404 pairs proposed, 391 kept (37 repaired), 13
  dropped; phrases cover 88 % of the Russian words of those links, 4.3 words per phrase on average. 334 of 391
  score at least 0.6. Read by eye, the pairs are good clause-level matches.
- Web: `links.ts` now lights each level on its own, `ew-sentence` (light) and `ew-phrase` (stronger), instead of
  only the finest link (`.ew-linked` is gone). Checked in the browser by seeking the audio (typecheck is clean).
  `web/public/data/pushkin_kd/links.json` and `data/` hold the new file.
- Then ran `--phrases` for chapters 2 to 14, one chapter at a time (no failed batches, about 2 to 3 min per 10
  chunks). Whole book: 2,359 sentence links and 5,127 phrase links. Russian words covered: sentence level 97.9 %
  (94.7 % at score 0.6 or more), phrase level 73.5 % (66.6 % at 0.6 or more). The phrase level can only reach the
  83.5 % of words that are in sentence links of at least 8 words on both sides.
- Checked that the reader does not depend on the link runs (typecheck, `vite build`, and the page opened over
  `file://` in headless Chrome, plus the browser for runtime behaviour), for three variants of `links.json`:
  none (no `.ew` spans, no "English link" toggle, Russian highlight and ticker as before, also in dev mode),
  sentence level only (whole sentences lit, no phrases), and the full file. `links.json` is gitignored with `data/`,
  so a fresh clone has none. Cost of the full file: 2.4 MB, which adds about 1.5 MB to the bundle (gzip 772 KB
  without links, 812 KB sentence only, 885 KB full).
- Not done: a score verification signal, level 3.

### 2026-11-30 `[laptop]` (English links, level 1: sentence level)

- Goal: the secondary aim is to follow the English meaning while hearing and seeing the Russian, but chunks are
  large (median 93 Russian words), so the English can't be matched word by word. Agreed plan: opportunistic links
  at three levels (sentence, phrase, word), show the finest confident one, highlight nothing otherwise. Done in
  steps; this entry is level 1 on chapter 1.
- New tool `tools/link` (Java, same layout as `chunk`; `LlmClient` and `AnthropicClient` copied, the tools share no
  code): `SentenceSplitter` (one rule for both languages, careful with initials, abbreviations and dialogue
  dashes), `PromptBuilder`, `ResponseParser`, `GroupValidator` (every sentence number exactly once, in order),
  `SentenceAligner` (up to 4 attempts), `ChunkLinker` (a chunk with one sentence per side needs no model call),
  `LinkBuilder` and `Scoring` (score = model confidence x length plausibility), `LinksFile` (merges, so the book can
  be done segment by segment), `CoverageReport`, `Main` (`[segmentId]`, `--dry-run`). 38 tests, no real API call in
  tests. Output `links.json`, documented in `tools/link/README.md` and the root README.
- Ran on `s001` (18 chunks, 193 + 193 sentences, 174 links, 17 API calls, about a minute, no retries needed).
  Coverage at score >= 0.5 / 0.7 / 0.85: Russian 97 / 92 / 73 %. I read many pairs (all of chunk c000017, the 12
  lowest scores, and c000014): they are right apart from a few cases where the translator dropped or added a
  clause (for example a dropped proverb), which the sentence level can't express. Those are what level 2 is for.
- A first run exposed a splitter flaw (a speaker change after `…!» —` was not a boundary, so one Russian sentence
  held two speakers); fixed with a lookahead past the dash and re-ran.
- Finding: the model says "high" for 170 of 174 links, and the length term lowers the score of correct links with a
  wordy translation, so the score is a weak separator. Not enough to pick a good threshold; the default 0.6 hides only
  the 4 lowest links of `s001`.
- Web: `links.ts` (new), `audioSync.ts` gets an optional `onActiveWord` callback, `renderer.ts` wraps English words
  in `<span class="ew">` only in paragraphs that links point into, `dataLoader.ts` / `staticData.ts` load
  `links.json` as an optional file (dev and `file://` bundle), `types.ts` has `Link`/`LinksJson`, "English link"
  checkbox (localStorage `enLinks`), `?conf=` threshold, light blue `.ew-linked`.
- Checked in the browser on the dev server (seeking to nine points in chapter 1: the lit English matches the Russian
  word; at one point nothing is lit, as intended), `npm run build` passes and bundles `links.json`. Not checked: opening
  `dist/index.html` over `file://`, and not judged by ear during playback.
- `links.json` lives in `data/pushkin_kd/` and is copied to `web/public/data/pushkin_kd/` (gitignored, like the rest).
- Later the same day: ran chapters 2-14 (about 12 minutes). 287 of 288 chunks have links, 2359 links in all. Coverage
  of Russian words at score >= 0.7 is 83-98 % per chapter (lowest: `s002` 83 %, `s008` 91 %), at >= 0.85 it is 63-82 %.
  Chunk `c000031` (ru-000070, a tavern dialogue) failed all 4 attempts: its 7 English paragraphs start with sentences
  that the single Russian paragraph does not contain, and the model would not list them as unmatched at the start.
  That is probably a `chunk` alignment problem (the English belongs partly to the previous row), not a `link` one;
  it simply gets no highlighting. Copied `links.json` to `web/public/data/pushkin_kd/`.
- Open: a verification signal for the score; level 2 and 3; the other 13 chapters; whether a link should linger a
  moment after its Russian words end (now it clears at once).

### 2026-11-29 `[laptop]` (ticker, the "karaoke bar")

- New `web/src/ticker.ts`: a bar fixed at the bottom with a horizontal strip of words (Cyrillic, transliteration
  below). The current word stays at a fixed point (33% of the width), the strip glides left from the audio time and
  `wordStarts` (left edge of the word to the left edge of the next, capped per word so pauses are rests), the current
  word is filled with a colour as it is spoken, other words are dimmed alike. It flows across paragraphs, keeps about
  60 words in the DOM, and skips cues without `wordStarts`. On/off checkbox "Ticker" in the audio bar, saved in
  `localStorage` (on by default).
- Wiring: `main.ts` creates the ticker, calls `setCues` on every chapter change; `audioSync.ts` now exports
  `readLeadSeconds` (the ticker uses the same lead); CSS appended to `styles.css`.
- Checked in the browser on the dev server: current word and fill, glide is monotone with steps of at most about
  25 px per frame at 1x, rebuild of the word window, toggle and its persistence, chapter switch; and the production
  bundle served over HTTP. **Not** checked: opening `dist/index.html` over `file://` (the browser tool refuses
  `file://`); nothing in the ticker needs a server (no fetch, storage access is in try/catch), but open it once
  by hand. Also not judged by ear/eye over a long stretch: that is the user's test.
- Open: dimming by distance from the current word, click a word to seek, and the small tuning knobs
  (`ANCHOR`, `WINDOW_WORDS`, the per-word glide cap) in `ticker.ts`.

### 2026-11-27 `[laptop]` (README audit against the code)

- Checked every README against the code. Fixed: jar name (`target/<tool>-0.1.0.jar`, not `<tool>.jar`) in all
  READMEs; the root README's `align` section (still described the old per-paragraph matcher), its cue example
  (`audioFile` has the `audio/` prefix), the active word is highlighted in both the Cyrillic and transliteration
  columns, the model/window constants live in `AnthropicClient.java` / `ChunkSettings.java` (not `Main.java`);
  `web/README.md` still said the app listens to `timeupdate`/`seeked` only (it uses a rAF loop).
- `tools/align/README.md`: exact fuzzy-match tolerance (1 edit for 4 letters, 2 for 5-8, 3 for 9+) and a pointer to
  `golden-check.sh`. Fixed a wrong comment of the same rule in `WordTimer.java` (comment only, no behaviour change).
- Checked and correct as written: `textprep`, `segment`, `transcribe` READMEs, chunk window sizes and retry counts,
  `vite.config.ts` notes, `.env.example`.

### 2026-11-27 `[laptop]` (small web fixes, lead accepted)

- The author listened to the reader: tracking "seems quite good now" with the default lead of 0.12 s, which
  stays as `DEFAULT_LEAD_SECONDS` (`?lead=` remains for tuning).
- Web fixes: the chapter selector shows the chapter number and title (`1. Глава I. Сержант гвардии`); a single
  `audioUrl()` helper builds the audio path for the first load and for chapter switches (the switch used to skip
  the absolute-URL case); the speed also sets `defaultPlaybackRate`, because a browser resets `playbackRate`
  when `src` changes (so the menu could say 1.5x while the audio played at 1x; I did not reproduce the bug
  before the fix); `Cue` in `types.ts` now has `words`/`CueWord` and the cast in `audioSync.ts` is gone;
  `AudioSegment.cuesFile`, which `audio_index.json` never had, is removed. The root `.gitignore` no longer
  ignores every `*.json` (it was already fixed; the note was stale).
- Browser check (dev server): at 1.5x the speed survives a switch to s002, the right file plays, and 49 of 49
  highlight samples were within one word of the cue data.

### 2026-11-27 `[laptop]` (per-word times, matcher rewrite, rAF highlight)

- **rAF highlight (last step of the day):** `web/src/audioSync.ts` runs a `requestAnimationFrame` loop while the
  audio plays, reads `audio.currentTime + lead` (lead 0.12 s wall-clock, scaled by playback speed, `?lead=`
  overrides), and only touches the DOM when the active word changes. `timeupdate` stays as a paused fallback.
  Browser check (dev server, 8 s of playback): 76 of 78 samples had exactly the word the cue data predicts,
  the other 2 were one word off (sampling race), no gaps, highlight stable when paused.
- **Found:** `web/public/data/<bookId>/` is a separate, stale copy of the data (March), so the reader was still
  using the old cues. The new `cues/*.json` were copied in (that copy equalled the original backup before the
  copy). Re-copy after every `align` run.

- **Finding: the audio is not abridged.** Per chapter the transcript has 1.00-1.02x the words of `ru.txt`
  (s014 1.06x), and every "missing" paragraph checked in s011/s012/s013 is in the audio, in order. The
  unmatched paragraphs and wrong cues come from *runaway matches*: one false match far ahead (e.g. s013
  `ru-000521` placed at 6.7 min, really at 3.8) moves the search position past the following paragraphs.
  This corrects the earlier "audio skips" reading of s011-s013.
- **WhisperX vs the book text:** 91.5-96% exact word agreement; most of the rest is spelling (`всё`/`все`,
  `Кузмич`/`Кузьмич`, `Андреич`/`Андреевич`, `Марья`/`Мария`, `ё`), few real errors.
- **Confirmed web-tier drift:** `i + wordOffset` highlighted only 51% of words within 0.3 s, 10% more than 5 s
  off (standalone `—` spans are never spoken, plus dropped/merged words).
- **Fix:** new `WordTimer` in `tools/align`; each cue gets `wordStarts` (one start time per whitespace word of
  the Cyrillic text, interpolated where unheard). `web/src/audioSync.ts` uses it, falling back to the old
  mapping for cues without it. `types.ts`, `README.md`, `tools/align/README.md`, `web/README.md`, `PROJECT.md`
  updated. 14 new tests (80 total). `golden-check.sh` now ignores `wordStarts` and needs `jq`; matching is
  unchanged on all 14 chapters.
- **Data:** `data/pushkin_kd/cues/` regenerated in place (new field only; old fields identical). Backup of the
  previous cues: `data/pushkin_kd/cues.bak-20261127/`.
- Still open: listen-check of the new timings.
- **Matcher rewrite (same day):** `Aligner` now aligns the whole content range to the transcript in one ordered
  pass (`WordTimer.align`, weighted LCS) instead of scanning per paragraph. Result on `pushkin_kd`: 593 of 593
  paragraphs have a cue (was 491), no cue more than 10 s from where an independent search puts it (was 10%
  of cues), no overlaps beyond 0.02 s, whole book aligns in about 6 s. `FuzzyMatcher` is now only used to find
  the heading anchor. Tests: the 1 s time-guard tests were replaced by three tests of the new behaviour (82
  total). `data/pushkin_kd/cues/` regenerated in place; `cues.bak-20261127/` still holds the original cues.
  The 3-10 s band in my independent check is mostly long paragraphs where the check itself is biased, not
  confirmed errors.

### 2026-11-27 `[laptop]` (align characterization tests and refactor)

- Added tests to `tools/align` first (42), then refactored; now 66 tests, all pass. All use invented
  text and invented timings; no book data. Test classes: `TextNormalizerTest`, `FuzzyMatcherIsMatchTest`,
  `FuzzyMatcherTest` (17), `MainEndToEndTest` (9: cue timings, anchor paragraph, time guard incl. its boundary,
  unmatched paragraphs, `wordOffset`, unescaped Cyrillic), `InputLoaderTest` (13), `MainErrorTest` (11, every
  error message), plus the smoke test.
- Split the 439-line `Main.java` into: `Main` (CLI, exit codes, writes the file), `Aligner` (anchor search,
  paragraph loop, time guard, cue building, diagnostics), `FuzzyMatcher` (`isMatch`, `fuzzyMatch`,
  `MatchResult`), `TextNormalizer`, `InputLoader` (words, `ru.json`, `audio_index.json`), `ParagraphIndex`,
  `AlignException`, and the model classes `Word`, `Paragraph`, `Segment`, `Cue`, `CueWord`, `CuesResult`.
- Behaviour unchanged: after every step `mvn test` passed and `golden-check.sh` showed 14 of 14 cue files
  byte-identical to the existing ones; the jar's usage and missing-file messages and exit code 1 are the same.
  One intended difference: the `System.exit` error paths in the logic are now an `AlignException` that
  `Main.main` turns into "print message, exit 1", so they can be tested. `Main.run(dataDir, bookId, segmentId)`
  is the testable entry point.
- Visibility: `FuzzyMatcher`, `TextNormalizer`, `InputLoader` and `Aligner` are package-private.
- Added `tools/align/scripts/golden-check.sh <dataDir> <bookId>`: copies `ru.json`, `audio_index.json` and
  `words/` to a temp dir, runs the jar on every segment, compares the cues byte for byte with `data/.../cues/`.
  It only reads `data/`. Result on `pushkin_kd`: **14 of 14 identical** to the existing cues, so the current
  code reproduces the cues from 13 March exactly. Run it before and after every refactor step.
- Findings that the tests lock in (quirks, not endorsements):
  - On every third consecutive mismatch the matcher also advances the token index (`PROJECT.md` used to say
    mismatches only advance the transcript index). A paragraph whose first word is missing from the
    transcript is not recovered: the matching words are consumed as mismatches and the paragraph is
    unmatched. `wordOffset > 0` appears only when about three unrelated transcript words stand in for a
    dropped token.
  - For a one-token paragraph a scan ends after three mismatches; the search window is 300 words for scan
    starts, not for the first matching word.
  - Any two words of up to two letters match (max distance 2), so short words ("он", "я", "в") match almost
    anything. A suspect for wrong matches and bad `wordOffset`.
  - The time guard rejects a match starting more than 1.0 s before the previous cue ends (exactly 1.0 s is accepted).
- Next for `align`: simulated-ASR-error tests (fake timings, corrupt like WhisperX, compare with truth), then
  the matcher rewrite. Keep running `golden-check.sh`; once the matcher changes on purpose it will report
  differences, and then it tells how many cues moved.

### 2026-11-27 `[laptop]` (history recovered from the author's browser Claude project)

- Docs only. Added "Data and manual work" and "Matcher and design history" sections to `docs/PROJECT.md`
  (what in `data/` is hand-made and must be kept, safe re-run order, run costs, matcher parameters, decisions
  and dead ends). Replaced the old "chapter 1: 8 unmatched" note with real per-chapter match counts computed
  from `ru.json` + `audio_index.json` + `cues/` (491 of 593 paragraphs, worst: s011, s013, s012, s008).
- Nothing under `data/` was changed. No tool was run against `pushkin_kd`.
- Open question: a claim in the history that a `segment` change requires re-transcribing looks wrong
  (`words/` depends only on the MP3s). Not verified by running anything.

### 2026-11-27 `[laptop]` (align JUnit setup)

- `tools/align/pom.xml`: added JUnit 5 (5.11.4, test scope) and Surefire 3.5.2, same as the other tools.
  Added `MainSmokeTest` under `src/test/java/org/stupormundi/align/`. `mvn clean package` passes and the jar builds.
- System `mvn` (3.10.0, Java 21) is now installed on the laptop. Verified `mvn test` passes in `textprep` (21),
  `segment` (14) and `chunk` (57). All four poms are now consistent (parent pom decision still open).
- Open: `align` has only a smoke test. Next is simulated-ASR-error tests before changing the matcher.
- Still untracked: `web/package.json`, `web/package-lock.json`, `web/tsconfig.json` (to add), and the stray
  `tools/transcribe/01_glava-1-serzhant-gvardii.json` (audio-derived, do not commit).

### 2026-11-26 `[idle]` (Java test setup)

- Fixed root `.gitignore`: removed the global `*.json` rule that hid `web/package.json` and
  `web/tsconfig.json`. **Laptop: `git add` those files (and the lockfile) after pulling.**
- Added JUnit 5 (5.11.4) and Surefire 3.5.2 to `tools/textprep`, `tools/segment` and `tools/chunk`,
  each with a `MainSmokeTest` under `src/test/java`. `mvn test` passes in all three.
  `tools/align` is deliberately untouched: add the same dependency and plugin there on the laptop.
- Java 21 is required. On the idle machine the default `JAVA_HOME` is Corretto 11; Corretto 21 is at
  `C:\Program Files\Amazon Corretto\jdk21.0.13_1` (set `JAVA_HOME` per session before running Maven).
- Unused-looking dependencies noticed (not removed): `icu4j` in `segment`, `picocli` and `picocli-codegen` in `chunk`.
- Characterization tests added (they lock current behaviour; they do not assert that it is ideal):
  - `textprep`: `SplitLongParagraphTest` (7) and `MainTest` (5, end to end with a temp dir). 12 pass.
  - `segment`: `BuildSegmentsTest` (10) and `MainTest` (3, includes MP3 listing and pairing). 13 pass.
  - Only visibility changed in the main code: `splitLongParagraph` (`textprep`), `buildSegments` and
    `listAudioFiles` (`segment`) went from `private` to package-private. No behaviour change.
  - `chunk` still has only the smoke test.
- Known quirk locked in by a test: `segment` treats any paragraph starting with "глава" as a chapter
  heading, so a paragraph like "Главарь шайки молчал." would also start a chapter.
- Refactored `textprep` and `segment` out of their single `Main.java` (behaviour unchanged; tests pass, jars build):
  - `textprep`: `Main` (CLI and file I/O), `TextCleaner`, `ParagraphSplitter` (the four duplicated "closest split
    point" loops are now one helper), `ParagraphJson`, `Language`. 21 tests.
  - `segment`: `Main` (CLI and error handling), `AudioIndexGenerator`, `SegmentBuilder`, `AudioFiles`, and the
    JSON model classes `RuBook`, `Paragraph`, `Segment`, `AudioIndex`. 14 tests.
  - One intended difference: `textprep` now writes paragraph keys in a fixed order (`id`, `cyr`, `lat` / `id`,
    `text`); before, the key order was unspecified. The content is the same.
- Refactored `chunk` and added tests (57 pass, jar builds, no real API call made anywhere):
  - Split `Main.java` into: `Main` (CLI), `ChunkAligner` (window loop and retries), `PromptBuilder`,
    `WindowValidator`, `ResponseParser`, `AnthropicClient` (HTTP, 429 backoff), `ChunkIds`, `ChunkSettings`
    (window sizes), `Json`, and the model classes `RuBook`, `EnBook`, `RuParagraph`, `EnParagraph`, `Chunk`,
    `ChunkWindowResponse`.
  - New seam: interface `LlmClient` (`String complete(String prompt)`). `ChunkAligner` takes one, so tests use a
    fake model. `AnthropicClient` is the only real implementation.
  - `PromptBuilder` is checked against golden files (`src/test/resources/org/stupormundi/chunk/*.golden.txt`)
    captured from the code before the split, so the prompt is byte-for-byte unchanged.
  - Tests: `WindowValidatorTest` (26), `ChunkAlignerTest` (11, including multi-window continuation and the retry
    ladder), `ResponseParserTest` (7), `ChunkIdsTest` (6), `AnthropicClientTest` (4), `PromptBuilderTest` (3).
- Quirks found in `chunk` and left as they are (locked in by tests):
  - A reply that is not parseable JSON fails the whole run immediately; only replies that parse but fail
    validation are retried (up to 4 attempts).
  - (Resolved, see "Cleanup" below.) `prompt.txt` was unused and `picocli` was unused.
- Cleanup (`[idle]`, verified with `mvn clean package` in all three tools):
  - Deleted `tools/chunk/src/main/resources/prompt.txt` (nothing read it; it described an older format).
  - `chunk` pom: removed unused `picocli` and `picocli-codegen` and the annotation-processor block; now uses
    the same layout, Jackson (2.18.2) and Shade (3.5.1) versions as the other tools (was Jackson 2.17.2, Shade 3.6.0).
  - `segment` pom: removed unused `icu4j`.
- Next: `align` tests and refactor on the laptop (add the JUnit dependency and Surefire plugin to its pom first,
  then simulated-ASR-error tests before changing the matcher).

### 2026-11-26 `[idle]`

- Scanned the repo and compared the briefing to the code. Differences found: tool is `textprep`
  (not `translit`); `chunk` makes up to 4 attempts per window; scroll `LERP_FACTOR` is 0.008;
  no "word unchanged" early exit in `audioSync.ts`.
- Rewrote the per-tool READMEs (`textprep`, `segment`, `transcribe`, `align`, `chunk`),
  `web/README.md`, and fixed details in the root `README.md` (docs only, no code changes).
- Added `docs/PROJECT.md`, `docs/PROGRESS.md` and `AGENTS.md`.
- Nothing was built or run on this machine. Check that this clone matches the laptop's git
  history and pull before editing the same files.
