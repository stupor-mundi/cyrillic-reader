// The JSON of the one book a static build holds (file:// cannot fetch). `virtual:book` is made by the `books` plugin
// in vite.config.ts: in a static build it holds the book named by VITE_BOOK_ID, in dev it is empty (the dev server
// serves the data folder over http instead).
import book from "virtual:book";

export const staticRu = book.ru;
export const staticEn = book.en;
export const staticChunks = book.chunks;
/** links.json is optional: undefined when the book has none. */
export const staticLinks = book.links;
export const staticAudioIndex = book.audioIndex;

export function getStaticCues(segmentId: string): unknown {
  const cues = book.cues?.[segmentId];
  if (!cues) throw new Error(`No static cues for segment: ${segmentId}`);
  return cues;
}
