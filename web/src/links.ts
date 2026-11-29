import type { Link, LinksJson } from "./types";

/** Links scoring below this are not shown. Override with `?conf=0.8` in the page URL (0 to 1). */
const DEFAULT_MIN_SCORE = 0.6;
const STORAGE_KEY = "enLinks";
const LEVEL_RANK: Record<Link["level"], number> = { sentence: 0, phrase: 1, word: 2 };

export function readMinScore(): number {
  const raw = new URLSearchParams(window.location.search).get("conf");
  const value = raw === null ? NaN : parseFloat(raw);
  return Number.isFinite(value) && value >= 0 && value <= 1 ? value : DEFAULT_MIN_SCORE;
}

export function loadLinksEnabled(): boolean {
  try {
    return window.localStorage.getItem(STORAGE_KEY) !== "off";
  } catch {
    return true;
  }
}

export function saveLinksEnabled(enabled: boolean): void {
  try {
    window.localStorage.setItem(STORAGE_KEY, enabled ? "on" : "off");
  } catch {
    // Storage may be unavailable (private mode, file://); the setting then lasts for the page only.
  }
}

export interface LinkHighlighter {
  /** Called when the spoken Russian word changes (`paragraphId` null / `wordIndex` < 0: none). */
  onActiveWord(paragraphId: string | null, wordIndex: number): void;
  setEnabled(enabled: boolean): void;
  isEnabled(): boolean;
}

/**
 * Lights up the English text that corresponds to the Russian word being spoken, when a link of
 * sufficient score covers that word; otherwise nothing is lit. English words are the `.ew` spans made
 * by the renderer. If several links cover a word, the finest level wins, then the higher score.
 */
export function createLinkHighlighter(opts: {
  container: HTMLElement;
  links: LinksJson;
  minScore?: number;
  enabled?: boolean;
}): LinkHighlighter {
  const minScore = opts.minScore ?? DEFAULT_MIN_SCORE;
  let enabled = opts.enabled ?? true;

  const englishWords = new Map<string, HTMLElement[]>();
  opts.container.querySelectorAll<HTMLElement>(".ew").forEach((span) => {
    const id = span.dataset.paragraphId;
    if (id === undefined) return;
    let words = englishWords.get(id);
    if (words === undefined) englishWords.set(id, (words = []));
    words[Number(span.dataset.wordIndex)] = span;
  });

  const linkOfRussianWord = new Map<string, (Link | undefined)[]>();
  for (const link of opts.links.links) {
    if (link.score < minScore) continue;
    for (const range of link.ru) {
      let words = linkOfRussianWord.get(range.paragraphId);
      if (words === undefined) linkOfRussianWord.set(range.paragraphId, (words = []));
      for (let i = range.from; i <= range.to; i++) {
        const other = words[i];
        if (other === undefined || beats(link, other)) words[i] = link;
      }
    }
  }

  let lastParagraph: string | null = null;
  let lastWord = -1;
  let current: Link | null = null;
  let lit: HTMLElement[] = [];

  function clear(): void {
    for (const span of lit) span.classList.remove("ew-linked");
    lit = [];
    current = null;
  }

  function apply(): void {
    const link =
      enabled && lastParagraph !== null && lastWord >= 0
        ? (linkOfRussianWord.get(lastParagraph)?.[lastWord] ?? null)
        : null;
    if (link === current) return;
    clear();
    current = link;
    if (link === null) return;
    for (const range of link.en) {
      const words = englishWords.get(range.paragraphId);
      if (words === undefined) continue;
      for (let i = range.from; i <= range.to; i++) {
        const span = words[i];
        if (span === undefined) continue;
        span.classList.add("ew-linked");
        lit.push(span);
      }
    }
  }

  return {
    onActiveWord(paragraphId, wordIndex) {
      lastParagraph = paragraphId;
      lastWord = wordIndex;
      apply();
    },
    setEnabled(value) {
      enabled = value;
      apply();
    },
    isEnabled() {
      return enabled;
    },
  };
}

function beats(a: Link, b: Link): boolean {
  const byLevel = LEVEL_RANK[a.level] - LEVEL_RANK[b.level];
  return byLevel !== 0 ? byLevel > 0 : a.score > b.score;
}
