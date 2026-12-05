import { defineConfig, loadEnv, Plugin } from 'vite'
import fs from 'node:fs'
import path from 'node:path'

const fixForFileProtocol: Plugin = {
  name: 'fix-for-file-protocol',
  apply: 'build',
  transformIndexHtml(html: string) {
    return html
      .replace(/ crossorigin/g, '')
      .replace(/ type="module"/g, '')
  }
}

/** What the web app reads from a book folder (links.json is optional). */
const BOOK_FILES = ['ru.json', 'en.json', 'chunks.json', 'links.json', 'audio_index.json', 'cues', 'audio']

/**
 * The static build holds exactly one book: the one named by VITE_BOOK_ID (from the environment or .env.local).
 * Its JSON is bundled through the `@book` alias (see src/staticData.ts) and only its folder is copied from
 * public/data/ into dist/data/, so other books (and their audio) neither bloat the bundle nor end up in dist/.
 */
function singleBookBuild(root: string, bookId: string): Plugin {
  const publicDir = path.join(root, 'public')
  return {
    name: 'single-book-build',
    apply: 'build',
    buildStart() {
      if (!bookId) {
        this.error('VITE_BOOK_ID is not set (environment or web/.env.local): the static build holds one book.')
      }
      if (!fs.existsSync(path.join(publicDir, 'data', bookId))) {
        this.error(`web/public/data/${bookId}/ not found (copy or link the book there).`)
      }
    },
    closeBundle() {
      const outDir = path.join(root, 'dist')
      for (const name of fs.readdirSync(publicDir)) {
        if (name === 'data') {
          continue
        }
        fs.cpSync(path.join(publicDir, name), path.join(outDir, name), { recursive: true, dereference: true })
      }
      // Only what the app loads (the JSON is also bundled for file://, but served over http it is fetched), not
      // words/, backups or sources. dereference: public/data/<bookId> may be a symlink to the top-level data/.
      const bookIn = path.join(publicDir, 'data', bookId)
      const bookOut = path.join(outDir, 'data', bookId)
      for (const name of BOOK_FILES) {
        if (fs.existsSync(path.join(bookIn, name))) {
          fs.cpSync(path.join(bookIn, name), path.join(bookOut, name), { recursive: true, dereference: true })
        }
      }
    },
  }
}

export default defineConfig(({ command, mode }) => {
  const root = process.cwd()
  const bookId = loadEnv(mode, root, 'VITE_').VITE_BOOK_ID ?? ''
  const building = command === 'build'
  return {
    base: './',
    plugins: [fixForFileProtocol, ...(building ? [singleBookBuild(root, bookId)] : [])],
    // Only a static build reads the bundled JSON (from file://); the dev server fetches over HTTP, so there the
    // alias points at nothing and no book is bundled.
    resolve: {
      alias: {
        '@book': building ? path.join(root, 'public', 'data', bookId) : path.join(root, '.no-static-book'),
      },
    },
    // The one book is copied by singleBookBuild; the whole of public/ (all books, all audio) must not be.
    build: { copyPublicDir: false },
  }
})
