# link

Java 21 / Maven tool. Links the Russian text of each chunk to the English text that says the same thing, so
the web reader can light up the English while the Russian is spoken. **Level 1** links sentences; **level 2**
(`--phrases`) links phrases inside the sentence links; **level 3** (`--words`) links single words inside the
phrase links.

## Usage

    java -jar target/link-0.1.0.jar <dataDir> <bookId> [segmentId] [--phrases | --words] [--dry-run]
    java -jar target/link-0.1.0.jar <dataDir> <bookId> --status

Example (one chapter, which is how it was tried first):

    java -jar target/link-0.1.0.jar ../../data pushkin_kd s001            # level 1, sentences
    java -jar target/link-0.1.0.jar ../../data pushkin_kd s001 --phrases  # level 2, needs level 1 first
    java -jar target/link-0.1.0.jar ../../data pushkin_kd s001 --words    # level 3, needs level 2 first

- `segmentId` (from `audio_index.json`): only the chunks that contain a paragraph of that segment. Without
  it, all chunks are done.
- `--phrases`: level 2, see "Level 2: phrases" below. It reads the sentence links already in `links.json`.
- `--words`: level 3, see "Level 3: words" below. It reads the phrase links already in `links.json`.
- `--dry-run`: only splits into sentences (with `--phrases`: counts what would be sent) and prints the counts
  per chunk; no model calls, nothing written.

- `--status`: reads only (no model calls, nothing written, no API key). One row per segment of
  `audio_index.json` (a segment without chunks is left out): whether it has a cue file and, per level, how many
  chunks have links out of how many could have them, with a word for the state: `done` (all), `part` (some),
  `todo` (none, can be run now), `waits` (none, the level above has not been run yet), `-` (nothing to do at this
  level). Sentences need Russian and English text in the chunk; phrases and words need parent links that are long
  enough, the same rule the runs use. Under the table, "Still to run" names the segments per level: to run, partly
  done, waiting (neighbours as a range, e.g. `s008-s025`). Last come the checks: chunks without links of a level in
  a segment where that level has been run (a failed chunk), paragraph ids not in `ru.json`/`en.json`, a paragraph in
  two chunks, Russian paragraphs in no chunk inside the chunked range, English paragraphs out of reading order.
  Chunks with no English text, or no sentence long enough for phrases, are not counted as missing.
  Class: `StatusReport` (a pure function of the files; `StatusReportTest`).

Requires the `ANTHROPIC_API_KEY` environment variable (not for `--dry-run`). The model (`claude-sonnet-4-6`)
is a constant in `AnthropicClient.java` (copied from `chunk`; the tools share no code). About one call per
chunk: a chapter takes about a minute.

## Input / output

    Input:  <dataDir>/<bookId>/ru.json, en.json, chunks.json  (and audio_index.json for a segment)
    Output: <dataDir>/<bookId>/links.json

Running again for another segment keeps the links of the other chunks and replaces those of the chunks it
processed (a chunk the model never answered validly keeps its old links). Replacing is per level: a run
of a chunk also drops that chunk's links of all finer levels (they hang on the coarser links and would be
stale) and keeps the coarser ones; a level 3 run replaces only the word links. A coverage summary is printed to
stderr at the end.

## links.json

    { "bookId": "pushkin_kd",
      "links": [
        { "chunk": "c000002",
          "level": "sentence",
          "score": 0.897,
          "confidence": "high",
          "lengthRatio": 1.2,
          "ru": [ { "paragraphId": "ru-000003", "from": 12, "to": 24 } ],
          "en": [ { "paragraphId": "en-000003", "from": 10, "to": 29 } ] } ] }

- `ru` / `en`: the words `from`..`to` (inclusive, 0-based) of a paragraph, counted over its
  whitespace-separated words, which is the split the web reader uses for its spans (the Russian ones, so
  standalone dashes count). A link has one range per paragraph it touches (a group of sentences may cross
  a paragraph break); ranges are in reading order.
- `level`: `"sentence"`, `"phrase"` or `"word"`. Where a word is in several
  links the reader uses the finest level.
- `score` (0..1): the number the reader compares with its threshold (default 0.6, `?conf=` in the URL).
  It is a heuristic ranking, **not a probability**: `confidence value * (0.5 + 0.5 * length plausibility)`,
  where the confidence value is 0.9 / 0.6 / 0.3 for high / medium / low, and the length plausibility is a bell
  curve over the log of the English/Russian word ratio around 1.27 (the book's median), wider for short links
  (`Scoring.java`).
- `confidence` (what the model said) and `lengthRatio` (English words / Russian words) are informational.
- Sentences without a counterpart on the other side, and chunks that failed, have no link; the reader then
  highlights nothing.

## How it works

1. Each paragraph of the chunk is split into sentences by a simple rule, the same for both languages
   (`SentenceSplitter.java`): a sentence ends after a word ending in `. ! ? …` (plus closing quotes) when the
   next word starts with a capital letter or digit; initials ("Ю.", "M.") and a few abbreviations don't end one;
   after a dialogue dash the word after the dash decides (`«Что?» — спросил он` stays one sentence,
   `«Ахти!» — «Молчи!»` is two). The rule is cautious: a missed boundary only makes a sentence longer, and the
   model can group pieces of a wrongly split sentence together.
2. The model gets the numbered sentences (R1.., E1..) of the chunk and returns groups of consecutive Russian
   and English sentences that say the same thing, as numbers only (so it cannot change the text). A group may
   have an empty side. Chunks with one sentence on each side are linked without a model call.
3. The answer is validated strictly: every Russian number and every English number exactly once, in
   increasing order across the groups, a valid confidence label. Otherwise the chunk is asked again with a
   stricter message, up to 4 attempts; if all fail, the chunk gets no links (the run goes on).
4. Groups with both sides become links with word ranges and a score.

## Level 2: phrases

For each sentence link with at least 8 words on both sides (`PhraseLinker.MIN_WORDS`; shorter ones have nothing
to gain), the model gets the Russian and English words numbered `1:word 2:word ...` (up to about 220 Russian
words of such links per call) and returns pairs of a Russian and an English word span, in any order (word order
differs), disjoint within one sentence link, only where it is sure; the rest is left out.

The model must also echo the words of each span (`ruText`, `enText`). The tool takes the echoed text as the
truth: if the numbers match it, the pair is kept; if not but the text occurs exactly once in the passage, the
numbers are repaired (score times 0.85); otherwise the pair is dropped. Pairs are also dropped for a bad
confidence label, overlap, a span across a paragraph break, the whole passage (that is the sentence link), or
one word on each side. An unusable answer (not JSON) is asked again, up to 4 attempts; a chunk with a failed
batch keeps its old phrase links. Score: as for sentences (label and length ratio), see `Scoring.java`.

Classes: `PhraseLinker` (units, batches, retries), `PhrasePromptBuilder`, `PhraseResolver` (checks and
repair), `PhraseReport`.

## Level 3: words

For each phrase link with a score of at least 0.6 (`WordLinker.MIN_PARENT_SCORE`) and at least 3 words on both
sides (`MIN_WORDS`; in shorter phrases the phrase is the anchor), the model gets both sides numbered (up to about
120 Russian words of such phrases per call) and returns matches as compact arrays
`[ruFirst, ruLast, enFirst, enLast, "ruText", "enText", "confidence"]`. Rules in the prompt: content words only
(nouns, verbs, adjectives, adverbs, numerals, names; no articles, prepositions, particles), one side exactly one
word and the other one to three consecutive words, no overlaps, only what it is sure of. Checking is as for
phrases, with the echoed text as the truth (`SpanLocator`, shared with `PhraseResolver`): repair if unique (score
times 0.85), else drop; also dropped: a bad label, overlap, a span longer than 3 words, neither side one word.

Score: the lower of the phrase's score and the label's worth. For words "high" is worth 0.9, "medium" 0.5 and
"low" 0.3 (`WordResolver.confidenceValue`), stricter than before because read by eye the medium and low words were
about half wrong: medium words are hidden by default and show with `?conf=0.5`.

Classes: `LevelLinker` (the shared base of `PhraseLinker` and `WordLinker`: units, batches, retries),
`WordPromptBuilder`, `WordResolver`, `WordResponse`. At the end of a run the real token usage is printed
(`API usage: ...`).

## Levels

Level 1 gives the English *sentence group* for the Russian word being spoken, level 2 the *phrase* inside it,
level 3 the *word*. The reader lights each level on its own (light sentence, stronger phrase, strongest word).
In all levels the rule is: when no link is confident enough, highlight nothing.

## First results (chapter 1, `s001`, 2026-11-30)

18 chunks, 193 Russian and 193 English sentences, 174 links; all chunks answered validly on the first attempt.
Words covered by links with score at least 0.5 / 0.7 / 0.85: Russian 97 / 92 / 73 %, English 99 / 92 / 70 %.
The model said "high" for 170 of 174 links, so its label barely tells links apart; most low-scoring links were
still correct when read (a wordier translation lowers the score), so the score is weak at separating good
from bad. A second, independent check (for example a verification call) is the likely next improvement.

## Level 2 results (chapter 1, `s001`, 2026-11-30)

117 sentence links were long enough (1935 Russian words); 18 calls, none failed. 404 pairs proposed, 391 kept
(37 repaired from the echoed text, 13 dropped). Phrases cover 88 % of the Russian words of those links, 4.3
Russian words on average; 334 of the 391 have a score of at least 0.6, and nearly all below that are "medium".
Read by eye, the pairs are clause-level matches that follow the translation well, also where English reorders.

## Level 3 results (chapter 1, `s001`, 2026-11-30)

275 phrase links were looked into (1335 Russian words); 21 calls, none failed; 30,189 input and 25,464 output
tokens (measured, `API usage`). 710 matches proposed, 629 kept (54 repaired), 81 dropped. Confidence: 532 high,
84 medium, 13 low; 531 pass the default threshold 0.6, 598 pass 0.5. The words cover 47 % of the Russian words
of those phrases (content words only, by design). Read by eye the high ones are right (also `потребовал` = `called
for`, `бумаги` = `paper` across the word order); medium and low are about half wrong.

## Level 3 results (whole book, 2026-11-30)

Chapters 2 to 14 were run after chapter 1: 301 calls, none failed, 401,332 input and 322,581 output tokens
(measured), about 65 minutes; the estimate from chapter 1 was close. The book now has 8,641 word links: 7,236
high, 1,175 medium, 230 low; 7,226 pass the default threshold 0.6 and 8,282 pass 0.5. Per chapter 42 to 53 % of
the Russian words of the phrases were covered, and 7 to 14 % of the proposed matches were dropped. Only chapter 1
has been read by eye.

## Build

    mvn package

To check how good the tests are, run mutation testing (PIT; see `../align/README.md` for what it does):

    mvn test-compile org.pitest:pitest-maven:mutationCoverage

The report is in `target/pit-reports/index.html`. It takes under a minute.
