import type { CuesJson, RuParagraph } from "./types";
import { readLeadSeconds } from "./audioSync";

/**
 * The ticker: a bar fixed at the bottom of the page with a horizontal strip of words (Cyrillic with
 * its transliteration below). The strip glides to the left in step with the audio, so the word being
 * spoken stays at a fixed point and the next words are visible ahead of it. The current word is filled
 * with a colour as it is spoken. It flows across paragraph boundaries.
 *
 * The position is computed from the audio time on every animation frame, so seeking and pausing need
 * no special handling. Only a window of words around the current one is kept in the DOM.
 */

/** Where the current word sits, as a fraction of the bar width from the left. */
const ANCHOR = 0.33;
/** Words kept in the DOM on each side of the current word. */
const WINDOW_WORDS = 30;
/** The window is rebuilt when the current word comes this close to one of its edges. */
const REBUILD_MARGIN = 12;
/**
 * A word's glide lasts until the next word starts, but at most this long (seconds: base + per letter),
 * so a pause between words is spent resting on the next word instead of creeping across the last one.
 */
const MAX_WORD_BASE_SECONDS = 0.25;
const MAX_WORD_SECONDS_PER_CHAR = 0.12;
const STORAGE_KEY = "ticker";

interface TickerWord {
  readonly cyr: string;
  readonly lat: string;
  readonly start: number;
  /** How long the glide over this word lasts, in seconds. */
  readonly duration: number;
}

export interface Ticker {
  /** Replaces the words with those of a segment's cues. Cues without `wordStarts` are skipped. */
  setCues(cues: CuesJson): void;
  setEnabled(enabled: boolean): void;
  isEnabled(): boolean;
}

/** The saved on/off choice; on by default, and also when storage is unavailable. */
export function loadTickerEnabled(): boolean {
  try {
    return window.localStorage.getItem(STORAGE_KEY) !== "off";
  } catch {
    return true;
  }
}

export function saveTickerEnabled(enabled: boolean): void {
  try {
    window.localStorage.setItem(STORAGE_KEY, enabled ? "on" : "off");
  } catch {
    // Storage can be unavailable (for example under file:// in some browsers); the choice is then not kept.
  }
}

function splitWords(text: string): string[] {
  return text.split(/\s+/).filter(Boolean);
}

function buildWords(
  cues: CuesJson,
  ruById: ReadonlyMap<string, RuParagraph>
): TickerWord[] {
  const words: TickerWord[] = [];
  let previousStart = 0;
  for (const cue of cues.cues) {
    const starts = cue.wordStarts;
    const paragraph = ruById.get(cue.paragraphId);
    if (!starts || starts.length === 0 || !paragraph) continue;
    const cyr = splitWords(paragraph.cyr);
    const lat = splitWords(paragraph.lat);
    for (let k = 0; k < cyr.length; k++) {
      // Keep the list non-decreasing even if two cues were to overlap slightly.
      const start = Math.max(starts[Math.min(k, starts.length - 1)], previousStart);
      previousStart = start;
      const spokenUntil = k + 1 < starts.length ? starts[k + 1] : cue.end;
      const longest = MAX_WORD_BASE_SECONDS + MAX_WORD_SECONDS_PER_CHAR * cyr[k].length;
      words.push({
        cyr: cyr[k],
        lat: lat[k] ?? "",
        start,
        duration: Math.max(0, Math.min(spokenUntil - start, longest)),
      });
    }
  }
  // A word never lasts into the next one.
  return words.map((w, i) => {
    const next = words[i + 1];
    return next && w.start + w.duration > next.start
      ? { ...w, duration: Math.max(0, next.start - w.start) }
      : w;
  });
}

/** Index of the last word starting at or before `time`, or -1 if `time` is before the first word. */
function lastStartedIndex(words: readonly TickerWord[], time: number): number {
  let lo = 0;
  let hi = words.length;
  while (lo < hi) {
    const mid = (lo + hi) >> 1;
    if (words[mid].start <= time) lo = mid + 1;
    else hi = mid;
  }
  return lo - 1;
}

export function createTicker(opts: {
  audio: HTMLAudioElement;
  ruById: ReadonlyMap<string, RuParagraph>;
  enabled?: boolean;
}): Ticker {
  const { audio, ruById } = opts;
  const leadSeconds = readLeadSeconds();

  const bar = document.createElement("div");
  bar.id = "ticker";
  const strip = document.createElement("div");
  strip.className = "tk-strip";
  bar.appendChild(strip);
  document.body.appendChild(bar);

  let words: TickerWord[] = [];
  let enabled = false;
  let frameId: number | null = null;

  let els: HTMLElement[] = [];
  let windowStart = 0;
  let windowEnd = 0;
  let currentEl: HTMLElement | null = null;

  function rebuildWindow(center: number): void {
    windowStart = Math.max(0, center - WINDOW_WORDS);
    windowEnd = Math.min(words.length, center + WINDOW_WORDS + 1);
    els = [];
    const fragment = document.createDocumentFragment();
    for (let i = windowStart; i < windowEnd; i++) {
      const el = document.createElement("span");
      el.className = "tk-word";
      const cyr = document.createElement("span");
      cyr.className = "tk-cyr";
      cyr.textContent = words[i].cyr;
      const lat = document.createElement("span");
      lat.className = "tk-lat";
      lat.textContent = words[i].lat;
      el.append(cyr, lat);
      els.push(el);
      fragment.appendChild(el);
    }
    strip.replaceChildren(fragment);
    currentEl = null;
  }

  function ensureWindow(index: number): void {
    const nearStart = index - windowStart < REBUILD_MARGIN && windowStart > 0;
    const nearEnd = windowEnd - index <= REBUILD_MARGIN && windowEnd < words.length;
    if (els.length === 0 || nearStart || nearEnd) rebuildWindow(index);
  }

  function update(): void {
    if (!enabled || words.length === 0) return;
    const time = audio.currentTime + leadSeconds * audio.playbackRate;
    const started = lastStartedIndex(words, time);
    const index = Math.max(0, started);
    ensureWindow(index);

    const el = els[index - windowStart];
    const word = words[index];
    const progress =
      started < 0
        ? 0
        : word.duration > 0
          ? Math.min(1, Math.max(0, (time - word.start) / word.duration))
          : 1;

    const target = started < 0 ? null : el;
    if (target !== currentEl) {
      if (currentEl) {
        currentEl.classList.remove("tk-current");
        currentEl.style.removeProperty("--p");
      }
      if (target) target.classList.add("tk-current");
      currentEl = target;
    }
    if (currentEl) currentEl.style.setProperty("--p", `${(progress * 100).toFixed(1)}%`);

    // Glide from the left edge of this word to the left edge of the next one, so that
    // changing word causes no jump (the gap between words is part of the glide).
    const left = el.offsetLeft;
    const next = els[index + 1 - windowStart];
    const nextLeft = next ? next.offsetLeft : left + el.offsetWidth;
    const x = left + progress * (nextLeft - left);
    strip.style.transform = `translate3d(${(bar.clientWidth * ANCHOR - x).toFixed(1)}px,0,0)`;
  }

  function frame(): void {
    update();
    frameId = requestAnimationFrame(frame);
  }

  function startFrames(): void {
    if (enabled && frameId === null) frameId = requestAnimationFrame(frame);
  }

  function stopFrames(): void {
    if (frameId !== null) {
      cancelAnimationFrame(frameId);
      frameId = null;
    }
  }

  audio.addEventListener("play", startFrames);
  audio.addEventListener("playing", startFrames);
  audio.addEventListener("pause", () => {
    stopFrames();
    update();
  });
  audio.addEventListener("ended", () => {
    stopFrames();
    update();
  });
  audio.addEventListener("seeked", update);
  // Coarse fallback while the frame loop is not running (paused, seeking while paused).
  audio.addEventListener("timeupdate", () => {
    if (frameId === null) update();
  });
  window.addEventListener("resize", update);

  function setEnabled(value: boolean): void {
    enabled = value;
    bar.hidden = !value;
    document.body.classList.toggle("ticker-on", value);
    if (value) {
      update();
      if (!audio.paused) startFrames();
    } else {
      stopFrames();
    }
  }

  setEnabled(opts.enabled ?? true);

  return {
    setCues(cues: CuesJson): void {
      words = buildWords(cues, ruById);
      els = [];
      windowStart = 0;
      windowEnd = 0;
      currentEl = null;
      strip.replaceChildren();
      update();
    },
    setEnabled,
    isEnabled: () => enabled,
  };
}
