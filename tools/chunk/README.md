# chunk

Java 21 / Maven tool. Uses an LLM to align Russian and English paragraphs into
display chunks (one row in the reader).

## Usage

    java -jar target/chunk-0.1.0.jar <dataDir> <bookId>

Example:

    java -jar target/chunk-0.1.0.jar ../../data pushkin_kd

One chapter at a time (needs `en_chapters.json` from `chapmap`):

    java -jar target/chunk-0.1.0.jar ../../data wp --chapter 3 [--dry-run]

See "One chapter at a time" below.

Requires the `ANTHROPIC_API_KEY` environment variable. The model
(`claude-sonnet-4-6`) is a constant in `AnthropicClient.java`; the window sizes are constants in
`ChunkSettings.java`.

## Input / output

    Input:  <dataDir>/<bookId>/ru.json, en.json
    Output: <dataDir>/<bookId>/chunks.json

    { "bookId": "pushkin_kd",
      "chunks": [ { "id": "c000001", "ru": ["ru-000001"], "en": ["en-000001"] } ] }

## How it works

The tool processes the book in windows and calls the LLM once per window.
For each window it sends:

- the Russian paragraphs to consume (about 60; the LLM may end the window at a natural
  boundary between 55 and 65), plus an overlap of 10 following paragraphs as context;
- an English window that starts 15 paragraphs before the English pointer and extends
  120 paragraphs ahead.

To avoid any renumbering, the tool passes the starting chunk ID (for example
`c000121`) and the LLM numbers the chunks sequentially from it. A response looks like:

    {
      "chunks": [
        { "id": "c000121", "ru": ["ru-000101"], "en": ["en-000098"] },
        { "id": "c000122", "ru": ["ru-000102", "ru-000103"], "en": ["en-000099"] }
      ],
      "lastEnUsed": "en-000105"
    }

The tool validates that:

- the first chunk ID is the expected one and the IDs increase by exactly one;
- every Russian paragraph in the consume range appears exactly once and none outside it;
- English IDs come only from the supplied English window and are monotonic;
- `lastEnUsed` matches the highest English paragraph referenced.

If validation fails, the window is retried with stricter instructions (up to
4 attempts in total). HTTP 429 responses are retried with backoff (the org limit
we hit was 30k input tokens per minute). On success the chunks are appended to
`chunks.json`, the Russian pointer advances by the consumed paragraphs and the
English pointer moves to the paragraph after `lastEnUsed`.

## One chapter at a time

`--chapter N` (or `sNNN`) chunks only chapter N, which is entry N of `en_chapters.json` and the same chapter as
segment `sNNN`. Nothing is cut from `ru.json` or `en.json`; the run only limits which paragraphs the windows use:

- Russian: from the chapter's own start (`ruStart`) up to the paragraph before the next chapter's start. So an outer
  heading such as "ЧАСТЬ ВТОРАЯ." ends up in the chunks of the chapter before it, and nothing is left without a
  chunk. Chapter 1 also takes everything before it.
- English: the pointer starts at the chapter's `enStart`; windows end at the next found chapter's `enStart` plus
  20 paragraphs of margin (the boundary can be a few paragraphs off). The English paragraphs already used by
  chunks of other chapters in `chunks.json` are left out of the window, so two chapters never claim the same one.
- Chunk IDs: the first chunk of a chapter is numbered from the index of its first Russian paragraph (1-based), so
  IDs of different chapters cannot collide, stay in book order, and do not change when another chapter is re-run
  (`links.json` refers to them). The numbers have gaps; nothing needs them to be contiguous.
- Output: the new chunks replace the chunks that start in the chapter's Russian range in the existing
  `chunks.json`; all other chunks are kept. The merge refuses to write a duplicate chunk ID or Russian paragraph.
  Run the chapters in any order; re-running one replaces its chunks.

`--dry-run` (with `--chapter`) prints the ranges and stops, without an API call or key. Chapters with no English
start in `en_chapters.json` (`null`) are refused.

## Build

    mvn package

To check how good the tests are, run mutation testing (PIT; see `../align/README.md` for what it does):

    mvn test-compile org.pitest:pitest-maven:mutationCoverage

The report is in `target/pit-reports/index.html`. It takes under a minute.
