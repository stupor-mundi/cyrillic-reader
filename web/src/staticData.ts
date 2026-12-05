// The JSON of the one book the static build holds (file:// cannot fetch). `@book` is an alias set in
// vite.config.ts: in a static build it is public/data/<VITE_BOOK_ID>, in dev it points at nothing, so these
// globs are then empty and nothing is bundled (the dev server fetches over HTTP instead).
const allRu = import.meta.glob("@book/ru.json", { eager: true });
const allEn = import.meta.glob("@book/en.json", { eager: true });
const allChunks = import.meta.glob("@book/chunks.json", { eager: true });
const allLinks = import.meta.glob("@book/links.json", { eager: true });
const allAudioIndex = import.meta.glob("@book/audio_index.json", { eager: true });
const allCues = import.meta.glob("@book/cues/*.json", { eager: true });

/** The only match of a glob that can match one file, or undefined. */
function only(matches: Record<string, unknown>): unknown {
  return Object.values(matches)[0];
}

export const staticRu = only(allRu);
export const staticEn = only(allEn);
export const staticChunks = only(allChunks);
/** links.json is optional: undefined when the book has none. */
export const staticLinks = only(allLinks);
export const staticAudioIndex = only(allAudioIndex);

export function getStaticCues(segmentId: string): unknown {
  const suffix = `/cues/${segmentId}.json`;
  const key = Object.keys(allCues).find((k) => k.endsWith(suffix));
  const mod = key === undefined ? undefined : (allCues[key] as { default: unknown });
  if (!mod) throw new Error(`No static cues for segment: ${segmentId}`);
  return mod.default;
}
