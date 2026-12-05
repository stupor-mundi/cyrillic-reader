/** A footnote of a paragraph: the marker stood after `at` characters of the paragraph text. */
export interface ParagraphNote {
  readonly at: number;
  readonly text: string;
  /** Index of the note in the epub2json source file. */
  readonly src: number;
}

// ru.json – Russian translit and paragraphing output
export interface RuParagraph {
  readonly id: string;
  readonly cyr: string;
  readonly lat: string;
  /** Index of the paragraph in the epub2json source file; only present when ru.json was made from one. */
  readonly src?: number;
  /** Only on headings made from an epub2json source: level ("part", "chapter", ...) and number if known. */
  readonly heading?: { readonly level: string; readonly number?: number };
  /** Footnotes linked to this paragraph in the source (epub2json `noteRefs`); absent when there are none. */
  readonly notes?: readonly ParagraphNote[];
}

export interface RuJson {
  readonly lang: "ru";
  readonly paragraphs: readonly RuParagraph[];
}

// en.json – English paragraphing output
export interface EnParagraph {
  readonly id: string;
  readonly text: string;
  /** Index of the paragraph in the epub2json source file; only present when en.json was made from one. */
  readonly src?: number;
  /** Only on headings made from an epub2json source: level ("part", "chapter", ...) and number if known. */
  readonly heading?: { readonly level: string; readonly number?: number };
  /** Footnotes linked to this paragraph in the source (epub2json `noteRefs`); absent when there are none. */
  readonly notes?: readonly ParagraphNote[];
}

export interface EnJson {
  readonly lang: "en";
  readonly paragraphs: readonly EnParagraph[];
}

// chunks.json – Chunking output
export interface Chunk {
  readonly id: string;
  readonly ru: readonly string[];
  readonly en: readonly string[];
}

export interface ChunksJson {
  readonly bookId: string;
  readonly chunks: readonly Chunk[];
}

// links.json – Russian-English links (tools/link)
/** Words `from`..`to` (inclusive, 0-based) of a paragraph, counted over its whitespace-separated words. */
export interface LinkRange {
  readonly paragraphId: string;
  readonly from: number;
  readonly to: number;
}

/**
 * Russian text and English text that say the same thing. `ru` and `en` each have one range per
 * paragraph they touch. `score` (0..1) is a heuristic for whether to show the link; the other
 * fields are informational.
 */
export interface Link {
  readonly chunk: string;
  readonly level: "sentence" | "phrase" | "word";
  readonly score: number;
  readonly confidence?: "high" | "medium" | "low";
  readonly lengthRatio?: number;
  readonly ru: readonly LinkRange[];
  readonly en: readonly LinkRange[];
}

export interface LinksJson {
  readonly bookId: string;
  readonly links: readonly Link[];
}

// cues.json – Cueing output
/** A word as heard in the audio (WhisperX output), with its time span in seconds. */
export interface CueWord {
  readonly text: string;
  readonly start: number;
  readonly end: number;
}

export interface Cue {
  readonly paragraphId: string;
  readonly start: number;
  readonly end: number;
  readonly words?: readonly CueWord[];
  readonly wordOffset?: number;
  /** Start time of each whitespace-separated word of the paragraph's Cyrillic text, in order. */
  readonly wordStarts?: readonly number[];
}

export interface CuesJson {
  readonly bookId: string;
  readonly audioFile: string;
  readonly cues: readonly Cue[];
}

export type ParagraphId = string;
export type ChunkId = string;
