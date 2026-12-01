# chapmap

Java 21 / Maven tool. Finds, for every Russian chapter, the English paragraph where it starts, and writes
`en_chapters.json`. Translators re-cut chapters (Maude's *War and Peace* Book One has 28 chapters where the
Russian Part One has 25), so the English headings cannot be used one to one.

Needs the heading data in `ru.json` (so `ru.json` must come from a `ru.src.json`, see `textprep`). English headings
(`heading` in `en.json`) are used when there are some, but are not required.

## Usage

    java -jar target/chapmap-0.1.0.jar <dataDir> <bookId> [--level <headingLevel>] [--ratio <enPerRu>]

`--level` is the Russian heading level that makes a chapter (default `chapter`, as in `segment`). `--ratio` is the
length of the English text per Russian character; by default it is taken from the totals if that is plausible
(0.85 to 1.4), else 1.10, and then re-estimated from the chapters found.

## Input

    <dataDir>/<bookId>/ru.json    (paragraphs with cyr, heading?)
    <dataDir>/<bookId>/en.json    (paragraphs with text, heading?)

The two texts are assumed to start at the same place: the first Russian chapter is expected near the start of the
English. The English may end before the Russian does (a partial translation); the Russian chapters after its end
are reported as not found. English that starts later than the Russian is not supported yet.

## Output

    <dataDir>/<bookId>/en_chapters.json

    {
      "bookId": "wp",
      "level": "chapter",
      "ratio": 1.1,
      "chapters": [
        {
          "ruTitle": "V.",
          "ruStart": "ru-000193",
          "enStart": "en-000192",
          "score": 1.313,
          "margin": 0.149,
          "fit": -0.448,
          "snappedToHeading": true,
          "review": true,
          "enHeading": "CHAPTER VI",
          "paragraphsIntoEnHeading": 0
        }
      ]
    }

- `ruStart` is the Russian chapter heading paragraph, same as `startParagraph` in `audio_index.json`.
- `enStart` is the English paragraph where that chapter starts. If an English chapter heading comes right before the
  start, `enStart` is that heading. `null` (and `review: true`) if the chapter was not found in the English.
- `enHeading` / `paragraphsIntoEnHeading`: the English heading before `enStart` and how many paragraphs after it
  the start is. 0 means the Russian chapter starts where an English chapter does. A larger number is a Russian chapter
  that starts inside an English one (a re-cut).
- `score` (0 to 2): how much the names and years around the boundary agree. `margin`: score minus the best score of
  any boundary at least 1,500 characters away (small or negative: the place is not clear). `fit`: how well
  paragraph lengths and dialogue shape match around the boundary (0 is perfect; left out when the two texts are
  not paragraphed alike). `snappedToHeading`: the start sits on an English chapter heading.
- `review` is true when the score is under 0.5, the margin under 0.05, or the fit under -0.4. Look at those.
  The flags are a heuristic, not a measure of correctness: a chapter can be right and flagged (and the reverse).
- The tool prints how many chapters were found and how many of those are flagged.

## How it works

1. **Length.** Cumulative text length gives a rough position. English is about 1.1 times as long as the Russian.
2. **Names and years.** Each paragraph is reduced to the proper names (capitalized, not at the start of a sentence)
   and years in it. A name becomes its first three consonants after a rough transliteration, so "Пьера" and "Pierre"
   match without a dictionary. For every candidate boundary the text 3,000 Russian characters before and after the
   Russian chapter start is compared (cosine similarity, names weighted by how rare they are) with the same amount of
   English before and after the candidate.
3. **One path.** A dynamic program picks one boundary per chapter, in order, adding the content scores, giving a bonus
   to boundaries right after an English heading (translators mostly keep the author's breaks) and a penalty when a
   chapter's English length does not follow the length ratio. A chapter may be "not found" (score under 0.25), and
   once one is, the rest are.
4. **Paragraph level**, only if the paragraphs correspond roughly (paragraph counts within a factor 1.4): the
   boundary may move up to 12 paragraphs to where the 8 paragraphs after and before fit best, pairwise, by length and by
   starting with dialogue. A boundary on an English heading is not moved. A boundary within 3 paragraphs of an
   English heading moves onto it.
5. **End of the English.** Trailing chapters with a poor fit (or, without a fit, a low score) are reported as not found.

## Results so far

- *War and Peace*, Russian vol. 1 against Maude Book One (Russian Part One, 25 chapters): 24 of 25 starts are on an
  English chapter heading, chapter IV starts in the middle of English chapter IV (a real re-cut); the 40 Russian
  chapters of Parts Two and Three, which the English does not cover, are reported as not found.
- *The Captain's Daughter* (14 chapters in both): all 14 on the English chapter headings.
- Not tested: a book where the English cuts differ much more, English that starts later than the Russian, books
  with few proper names.

## Build

    mvn package
