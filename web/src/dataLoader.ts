import type { RuJson, EnJson, ChunksJson, CuesJson, LinksJson } from "./types";
import * as staticData from "./staticData";

export interface AudioSegment {
  id: string;
  title?: string;
  audioFile: string;
}

export interface AudioIndexJson {
  bookId: string;
  segments: AudioSegment[];
}

async function fetchJson<T>(url: string): Promise<T> {
  const res = await fetch(url);
  if (!res.ok) {
    throw new Error(`Failed to fetch ${url}: HTTP ${res.status}`);
  }
  return res.json() as Promise<T>;
}

/** Like fetchJson, but a missing or unreadable file gives null (the dev server answers 404s with index.html). */
async function fetchOptionalJson<T>(url: string): Promise<T | null> {
  try {
    return await fetchJson<T>(url);
  } catch {
    return null;
  }
}

export async function loadBook(bookId: string): Promise<{
  ru: RuJson;
  en: EnJson;
  chunks: ChunksJson;
  audioIndex: AudioIndexJson;
  links: LinksJson | null;
  ruToChunk: Map<string, string>;
}> {
  if (window.location.protocol === 'file:') {
    const ru = staticData.staticRu as RuJson;
    const en = staticData.staticEn as EnJson;
    const chunks = staticData.staticChunks as ChunksJson;
    const audioIndex = staticData.staticAudioIndex as unknown as AudioIndexJson;
    const ruToChunk = new Map<string, string>();
    for (const chunk of chunks.chunks) {
      for (const paragraphId of chunk.ru) {
        ruToChunk.set(paragraphId, chunk.id);
      }
    }
    const links = (staticData.staticLinks as LinksJson | undefined) ?? null;
    return { ru, en, chunks, audioIndex, links, ruToChunk };
  }

  const base = `/data/${bookId}`;

  const [ru, en, chunks, audioIndex, links] = await Promise.all([
    fetchJson<RuJson>(`${base}/ru.json`),
    fetchJson<EnJson>(`${base}/en.json`),
    fetchJson<ChunksJson>(`${base}/chunks.json`),
    fetchJson<AudioIndexJson>(`${base}/audio_index.json`),
    fetchOptionalJson<LinksJson>(`${base}/links.json`),
  ]);

  const ruToChunk = new Map<string, string>();
  for (const chunk of chunks.chunks) {
    for (const paragraphId of chunk.ru) {
      ruToChunk.set(paragraphId, chunk.id);
    }
  }

  return { ru, en, chunks, audioIndex, links, ruToChunk };
}

export async function loadSegmentCues(
  bookId: string,
  segmentId: string
): Promise<CuesJson> {
  if (window.location.protocol === 'file:') {
    return staticData.getStaticCues(segmentId) as CuesJson;
  }

  const url = `/data/${bookId}/cues/${segmentId}.json`;
  return fetchJson<CuesJson>(url);
}
