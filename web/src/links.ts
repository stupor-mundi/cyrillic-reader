import type { Link, LinksJson } from "./types";

/** Links scoring below this are not shown. Override with `?conf=0.8` in the page URL (0 to 1). */
const DEFAULT_MIN_SCORE = 0.6;
const STORAGE_KEY = "enLinks";
const LEVELS: Link["level"][] = ["sentence", "phrase", "word"];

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
 * by the renderer.
 *
 * Each level is lit on its own, so that a finer level shows inside a coarser one: the whole sentence
 * lightly (`ew-sentence`) and, while the speaker is inside a phrase, that phrase strongly
 * (`ew-phrase`). If several links of one level cover a word, the higher score wins.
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

  interface LevelState {
    level: Link["level"];
    className: string;
    linkOfRussianWord: Map<string, (Link | undefined)[]>;
    current: Link | null;
    lit: HTMLElement[];
  }
  const states: LevelState[] = LEVELS.map((level) => ({
    level,
    className: `ew-${level}`,
    linkOfRussianWord: new Map(),
    current: null,
    lit: [],
  }));
  const stateOf = new Map(states.map((state) => [state.level, state]));

  for (const link of opts.links.links) {
    if (link.score < minScore) continue;
    const state = stateOf.get(link.level);
    if (state === undefined) continue;
    for (const range of link.ru) {
      let words = state.linkOfRussianWord.get(range.paragraphId);
      if (words === undefined) state.linkOfRussianWord.set(range.paragraphId, (words = []));
      for (let i = range.from; i <= range.to; i++) {
        const other = words[i];
        if (other === undefined || link.score > other.score) words[i] = link;
      }
    }
  }

  let lastParagraph: string | null = null;
  let lastWord = -1;

  function clear(state: LevelState): void {
    for (const span of state.lit) span.classList.remove(state.className);
    state.lit = [];
    state.current = null;
  }

  function apply(): void {
    for (const state of states) {
      const link =
        enabled && lastParagraph !== null && lastWord >= 0
          ? (state.linkOfRussianWord.get(lastParagraph)?.[lastWord] ?? null)
          : null;
      if (link === state.current) continue;
      clear(state);
      state.current = link;
      if (link === null) continue;
      for (const range of link.en) {
        const words = englishWords.get(range.paragraphId);
        if (words === undefined) continue;
        for (let i = range.from; i <= range.to; i++) {
          const span = words[i];
          if (span === undefined) continue;
          span.classList.add(state.className);
          state.lit.push(span);
        }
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
