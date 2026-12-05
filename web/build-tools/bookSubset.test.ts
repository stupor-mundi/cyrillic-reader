// Run with `npm test` (Node 22.18 or newer runs the TypeScript directly).
import assert from "node:assert/strict";
import { test } from "node:test";
import { parseSegmentSpec, subsetBook, type BookJson } from "./bookSubset.ts";

const ids = ["s001", "s002", "s003", "s004", "s005"];

test("an empty spec or 'all' means the whole book", () => {
  assert.equal(parseSegmentSpec("", ids), null);
  assert.equal(parseSegmentSpec("  ", ids), null);
  assert.equal(parseSegmentSpec("all", ids), null);
});

test("ids, numbers, ranges and lists, in book order and without duplicates", () => {
  assert.deepEqual(parseSegmentSpec("s002", ids), ["s002"]);
  assert.deepEqual(parseSegmentSpec("2", ids), ["s002"]);
  assert.deepEqual(parseSegmentSpec("s001-s003", ids), ["s001", "s002", "s003"]);
  assert.deepEqual(parseSegmentSpec("1-2", ids), ["s001", "s002"]);
  assert.deepEqual(parseSegmentSpec("5, 1-2, 2", ids), ["s001", "s002", "s005"]);
});

test("unknown, backwards and malformed specs are rejected", () => {
  assert.throws(() => parseSegmentSpec("s009", ids), /not in the book/);
  assert.throws(() => parseSegmentSpec("4-2", ids), /backwards/);
  assert.throws(() => parseSegmentSpec("1-", ids), /Cannot read/);
  assert.throws(() => parseSegmentSpec("1-2-3", ids), /Cannot read/);
});

/** Three segments of two paragraphs; chunk c1 starts with a heading that no segment contains. */
function book(): BookJson {
  const ru = ["h", "a1", "a2", "b1", "b2", "c1", "c2"].map((id) => ({ id: "ru-" + id }));
  const en = ["h", "a", "b", "c"].map((id) => ({ id: "en-" + id }));
  return {
    ru: { paragraphs: ru },
    en: { paragraphs: en },
    chunks: {
      chunks: [
        { id: "c1", ru: ["ru-h", "ru-a1", "ru-a2"], en: ["en-h", "en-a"] },
        { id: "c2", ru: ["ru-b1", "ru-b2"], en: ["en-b"] },
        { id: "c3", ru: ["ru-c1", "ru-c2"], en: ["en-c"] },
      ],
    },
    audioIndex: {
      segments: [
        { id: "s001", audioFile: "audio/1.mp3", startParagraph: "ru-a1", endParagraph: "ru-a2" },
        { id: "s002", audioFile: "audio/2.mp3", startParagraph: "ru-b1", endParagraph: "ru-b2" },
        { id: "s003", audioFile: "audio/3.mp3", startParagraph: "ru-c1", endParagraph: "ru-c2" },
      ],
    },
    links: { links: [{ chunk: "c1" }, { chunk: "c2" }, { chunk: "c3" }, { chunk: "c3" }] },
  };
}

test("a subset keeps the segment, its chunks whole, their English and their links", () => {
  const cut = subsetBook(book(), ["s001"]);
  assert.deepEqual(cut.audioIndex.segments.map((s) => s.id), ["s001"]);
  assert.deepEqual(cut.chunks.chunks.map((c) => c.id), ["c1"]);
  assert.deepEqual(cut.ru.paragraphs.map((p) => p.id), ["ru-h", "ru-a1", "ru-a2"]); // the heading comes with its chunk
  assert.deepEqual(cut.en.paragraphs.map((p) => p.id), ["en-h", "en-a"]);
  assert.deepEqual(cut.links?.links, [{ chunk: "c1" }]);
});

test("a subset of two separate segments keeps book order", () => {
  const cut = subsetBook(book(), ["s001", "s003"]);
  assert.deepEqual(cut.chunks.chunks.map((c) => c.id), ["c1", "c3"]);
  assert.deepEqual(cut.ru.paragraphs.map((p) => p.id), ["ru-h", "ru-a1", "ru-a2", "ru-c1", "ru-c2"]);
  assert.deepEqual(cut.links?.links, [{ chunk: "c1" }, { chunk: "c3" }, { chunk: "c3" }]);
});

test("a book without links stays without links, and the input is not changed", () => {
  const whole = book();
  delete whole.links;
  assert.equal(subsetBook(whole, ["s002"]).links, undefined);
  assert.equal(whole.chunks.chunks.length, 3);
});
