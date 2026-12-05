// Cuts a book down to some of its audio segments (chapters), for a static build that holds only those.
// Pure functions on the parsed JSON (no file access), used by vite.config.ts. Paragraph, chunk and segment ids
// stay as they are: they are global and stable, and the cue files refer to them.

export interface Segment {
  id: string;
  audioFile: string;
  startParagraph: string;
  endParagraph: string;
}

interface Paragraph {
  id: string;
}

interface Chunk {
  id: string;
  ru: string[];
  en: string[];
}

interface Link {
  chunk: string;
}

export interface BookJson {
  ru: { paragraphs: Paragraph[] };
  en: { paragraphs: Paragraph[] };
  chunks: { chunks: Chunk[] };
  audioIndex: { segments: Segment[] };
  links?: { links: Link[] };
}

/** The segment id a user may write as a bare number: `3` is `s003`. */
function normalize(token: string): string {
  return /^\d+$/.test(token) ? `s${token.padStart(3, "0")}` : token;
}

/**
 * Turns a spec like `s001-s004`, `1-4`, `s001,s003` or `1-3,7` into segment ids, in book order. An empty spec
 * (or `all`) means the whole book and gives `null`.
 */
export function parseSegmentSpec(spec: string, bookSegmentIds: string[]): string[] | null {
  const text = spec.trim();
  if (text === "" || text.toLowerCase() === "all") {
    return null;
  }
  const indexOf = (token: string): number => {
    const index = bookSegmentIds.indexOf(normalize(token));
    if (index < 0) {
      throw new Error(`Segment "${token}" is not in the book (it has ${bookSegmentIds[0]} to ${bookSegmentIds[bookSegmentIds.length - 1]}).`);
    }
    return index;
  };
  const picked = new Set<number>();
  for (const item of text.split(",").map((t) => t.trim()).filter((t) => t !== "")) {
    const [first, last, ...rest] = item.split("-").map((t) => t.trim());
    if (rest.length > 0 || first === "" || last === "") {
      throw new Error(`Cannot read "${item}" in the segment list; use ids or numbers like s001, 3, s001-s004 or 1-4.`);
    }
    const from = indexOf(first);
    const to = last === undefined ? from : indexOf(last);
    if (to < from) {
      throw new Error(`The range "${item}" runs backwards.`);
    }
    for (let i = from; i <= to; i++) {
      picked.add(i);
    }
  }
  return [...picked].sort((a, b) => a - b).map((i) => bookSegmentIds[i]);
}

/**
 * Keeps the segments `segmentIds`, the Russian paragraphs they span, every chunk that touches one of those
 * paragraphs (whole, with its English), the links of those chunks, and nothing else.
 */
export function subsetBook(book: BookJson, segmentIds: string[]): BookJson {
  const wanted = new Set(segmentIds);
  const segments = book.audioIndex.segments.filter((s) => wanted.has(s.id));

  const ruIndex = new Map(book.ru.paragraphs.map((p, i) => [p.id, i]));
  const position = (id: string): number => {
    const i = ruIndex.get(id);
    if (i === undefined) {
      throw new Error(`Paragraph ${id} (named by the audio index) is not in ru.json.`);
    }
    return i;
  };
  const ranges = segments.map((s) => [position(s.startParagraph), position(s.endParagraph)] as const);
  const inSegments = (id: string): boolean => {
    const i = ruIndex.get(id);
    return i !== undefined && ranges.some(([from, to]) => from <= i && i <= to);
  };

  const chunks = book.chunks.chunks.filter((c) => c.ru.some(inSegments));
  const keepRu = new Set(chunks.flatMap((c) => c.ru));
  const keepEn = new Set(chunks.flatMap((c) => c.en));
  const keepChunk = new Set(chunks.map((c) => c.id));

  return {
    ru: { ...book.ru, paragraphs: book.ru.paragraphs.filter((p) => keepRu.has(p.id) || inSegments(p.id)) },
    en: { ...book.en, paragraphs: book.en.paragraphs.filter((p) => keepEn.has(p.id)) },
    chunks: { ...book.chunks, chunks },
    audioIndex: { ...book.audioIndex, segments },
    ...(book.links === undefined
      ? {}
      : { links: { ...book.links, links: book.links.links.filter((l) => keepChunk.has(l.chunk)) } }),
  };
}
