/** The book bundled into a static build (see the `books` plugin in vite.config.ts); empty in dev. */
declare module "virtual:book" {
  const book: {
    ru?: unknown;
    en?: unknown;
    chunks?: unknown;
    links?: unknown;
    audioIndex?: unknown;
    cues?: Record<string, unknown>;
  };
  export default book;
}
