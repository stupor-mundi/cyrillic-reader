import type { RuJson, RuParagraph, EnJson, EnParagraph, ChunksJson, LinksJson } from "./types";

export function renderChapter(
  container: HTMLElement,
  data: {
    ru: RuJson;
    en: EnJson;
    chunks: ChunksJson;
    links?: LinksJson | null;
    ruToChunk: Map<string, string>;
  }
): void {
  container.replaceChildren();

  // English paragraphs that links point into get a span per word, so a link can light up a range.
  const linkedEnglish = new Set<string>();
  for (const link of data.links?.links ?? []) {
    for (const range of link.en) linkedEnglish.add(range.paragraphId);
  }

  const ruById = new Map<string, RuParagraph>();
  for (const p of data.ru.paragraphs) {
    ruById.set(p.id, p);
  }

  const enById = new Map<string, EnParagraph>();
  for (const p of data.en.paragraphs) {
    enById.set(p.id, p);
  }

  for (const chunk of data.chunks.chunks) {
    const chunkDiv = document.createElement("div");
    chunkDiv.dataset.chunkId = chunk.id;
    chunkDiv.id = `chunk-${chunk.id}`;
    chunkDiv.className = "chunk";

    const cyrCol = document.createElement("div");
    cyrCol.className = "col cyr";
    const latCol = document.createElement("div");
    latCol.className = "col lat";
    const enCol = document.createElement("div");
    enCol.className = "col en";

    const cyrTexts = chunk.ru.map((id) => ruById.get(id)?.cyr ?? "").filter(Boolean);
    const latTexts = chunk.ru.map((id) => ruById.get(id)?.lat ?? "").filter(Boolean);
    const enParagraphs = chunk.en
      .map((id) => ({ id, text: enById.get(id)?.text ?? "" }))
      .filter((p) => p.text);

    let globalWordIndex = 0;
    for (let pIndex = 0; pIndex < cyrTexts.length; pIndex++) {
      if (pIndex > 0) {
        cyrCol.appendChild(document.createTextNode("\n\n"));
        latCol.appendChild(document.createTextNode("\n\n"));
      }
      const paragraphId = chunk.ru[pIndex];
      globalWordIndex = 0;
      const cyrWords = cyrTexts[pIndex].split(/\s+/).filter(Boolean);
      const latWords = latTexts[pIndex].split(/\s+/).filter(Boolean);
      const maxWords = Math.max(cyrWords.length, latWords.length);
      
      for (let wIndex = 0; wIndex < maxWords; wIndex++) {
        const idx = String(globalWordIndex++);
        
        if (wIndex < cyrWords.length) {
          const span = document.createElement("span");
          span.className = "word";
          span.textContent = cyrWords[wIndex];
          span.dataset.chunkId = chunk.id;
          span.dataset.wordIndex = idx;
          span.dataset.paragraphId = paragraphId;
          cyrCol.appendChild(span);
          if (wIndex < cyrWords.length - 1)
            cyrCol.appendChild(document.createTextNode(" "));
        }
        
        if (wIndex < latWords.length) {
          const span = document.createElement("span");
          span.className = "word";
          span.textContent = latWords[wIndex];
          span.dataset.chunkId = chunk.id;
          span.dataset.wordIndex = idx;
          span.dataset.paragraphId = paragraphId;
          latCol.appendChild(span);
          if (wIndex < latWords.length - 1)
            latCol.appendChild(document.createTextNode(" "));
        }
      }
    }
    enParagraphs.forEach((p, i) => {
      if (i > 0) enCol.appendChild(document.createTextNode("\n\n"));
      if (linkedEnglish.has(p.id)) appendEnglishWords(enCol, p.id, p.text);
      else enCol.appendChild(document.createTextNode(p.text));
    });

    chunkDiv.append(cyrCol, latCol, enCol);
    container.appendChild(chunkDiv);
  }
}

/**
 * Appends the text as one span per word (class "ew"), each carrying the whitespace that follows it so
 * that a highlighted range has no gaps. Words are counted like the Russian ones: runs of non-whitespace.
 */
function appendEnglishWords(col: HTMLElement, paragraphId: string, text: string): void {
  const leading = /^\s*/.exec(text)?.[0] ?? "";
  if (leading) col.appendChild(document.createTextNode(leading));
  let index = 0;
  for (const match of text.matchAll(/\S+\s*/g)) {
    const span = document.createElement("span");
    span.className = "ew";
    span.textContent = match[0];
    span.dataset.paragraphId = paragraphId;
    span.dataset.wordIndex = String(index++);
    col.appendChild(span);
  }
}

export function getChunkElementById(chunkId: string): HTMLElement | null {
  return document.getElementById(`chunk-${chunkId}`);
}
