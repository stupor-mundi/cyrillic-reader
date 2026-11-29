# link

Java 21 / Maven tool. Links the Russian text of each chunk to the English text that says the same thing, so
the web reader can light up the English while the Russian is spoken. This is **level 1 (sentence level)**;
phrase and word levels are planned (see "Levels" below).

## Usage

    java -jar target/link-0.1.0.jar <dataDir> <bookId> [segmentId] [--dry-run]

Example (one chapter, which is how it was tried first):

    java -jar target/link-0.1.0.jar ../../data pushkin_kd s001

- `segmentId` (from `audio_index.json`): only the chunks that contain a paragraph of that segment. Without
  it, all chunks are done.
- `--dry-run`: only splits into sentences and prints the counts per chunk; no model calls, nothing written.

Requires the `ANTHROPIC_API_KEY` environment variable (not for `--dry-run`). The model (`claude-sonnet-4-6`)
is a constant in `AnthropicClient.java` (copied from `chunk`; the tools share no code). About one call per
chunk: a chapter takes about a minute.

## Input / output

    Input:  <dataDir>/<bookId>/ru.json, en.json, chunks.json  (and audio_index.json for a segment)
    Output: <dataDir>/<bookId>/links.json

Running again for another segment keeps the links of the other chunks and replaces those of the chunks it
processed (a chunk the model never answered validly keeps its old links). A coverage summary is printed to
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
- `level`: `"sentence"` now; `"phrase"` and `"word"` are reserved for finer links. Where a word is in several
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

## Levels (plan)

Level 1 (this tool) gives the English *sentence group* for the Russian word being spoken. Level 2 (phrases or
clauses inside a link) and level 3 (single-word anchors such as names and numbers) would be further link
`level`s in the same file; the reader already prefers the finest one. In all levels the rule is: when no
link is confident enough, highlight nothing.

## First results (chapter 1, `s001`, 2026-11-30)

18 chunks, 193 Russian and 193 English sentences, 174 links; all chunks answered validly on the first attempt.
Words covered by links with score at least 0.5 / 0.7 / 0.85: Russian 97 / 92 / 73 %, English 99 / 92 / 70 %.
The model said "high" for 170 of 174 links, so its label barely tells links apart; most low-scoring links were
still correct when read (a wordier translation lowers the score), so the score is weak at separating good
from bad. A second, independent check (for example a verification call) is the likely next improvement.

## Build

    mvn package
