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

const CONTENT_TYPES: Record<string, string> = {
  '.json': 'application/json',
  '.mp3': 'audio/mpeg',
  '.m4a': 'audio/mp4',
  '.m4b': 'audio/mp4',
  '.ogg': 'audio/ogg',
  '.wav': 'audio/wav',
  '.flac': 'audio/flac',
}

function readJson(file: string): unknown {
  return JSON.parse(fs.readFileSync(file, 'utf8'))
}

/**
 * Books live in one data folder (`VITE_DATA_DIR`, default `../data`, as the tools write them: `<dataDir>/<bookId>/`).
 * No copies and no symlinks (which do not work for everyone on Windows):
 *
 * - dev: `/data/<bookId>/...` is served straight from the data folder (with range requests, so audio can seek);
 * - static build: the book named by `VITE_BOOK_ID` is bundled into the JavaScript through the virtual module
 *   `virtual:book` (for `file://`, which cannot fetch), and only that book's app files are copied into
 *   `dist/data/<bookId>/`, so other books and their audio neither bloat the bundle nor end up in `dist/`.
 */
function books(root: string, dataDir: string, bookId: string, building: boolean): Plugin {
  const bookDir = path.join(dataDir, bookId)
  const virtualId = 'virtual:book'
  return {
    name: 'books',

    resolveId(id) {
      return id === virtualId ? '\0' + virtualId : null
    },

    load(id) {
      if (id !== '\0' + virtualId) {
        return null
      }
      if (!building) {
        return 'export default {}' // the dev server fetches over http
      }
      const book: Record<string, unknown> = {
        ru: readJson(path.join(bookDir, 'ru.json')),
        en: readJson(path.join(bookDir, 'en.json')),
        chunks: readJson(path.join(bookDir, 'chunks.json')),
        audioIndex: readJson(path.join(bookDir, 'audio_index.json')),
      }
      if (fs.existsSync(path.join(bookDir, 'links.json'))) {
        book.links = readJson(path.join(bookDir, 'links.json'))
      }
      const cues: Record<string, unknown> = {}
      const cueDir = path.join(bookDir, 'cues')
      if (fs.existsSync(cueDir)) {
        for (const name of fs.readdirSync(cueDir).filter((n) => n.endsWith('.json'))) {
          cues[name.slice(0, -'.json'.length)] = readJson(path.join(cueDir, name))
        }
      }
      book.cues = cues
      return 'export default ' + JSON.stringify(book)
    },

    configureServer(server) {
      server.middlewares.use('/data', (req, res, next) => {
        if (req.method !== 'GET' && req.method !== 'HEAD') {
          return next()
        }
        let relative: string
        try {
          relative = decodeURIComponent((req.url ?? '/').split('?')[0])
        } catch {
          return next()
        }
        const file = path.resolve(dataDir, '.' + relative)
        // Stay inside the data folder, whatever the URL says.
        if (file !== dataDir && !file.startsWith(dataDir + path.sep)) {
          return next()
        }
        let stat: fs.Stats
        try {
          stat = fs.statSync(file)
        } catch {
          return next()
        }
        if (!stat.isFile()) {
          return next()
        }
        const type = CONTENT_TYPES[path.extname(file).toLowerCase()] ?? 'application/octet-stream'
        res.setHeader('Content-Type', type)
        res.setHeader('Accept-Ranges', 'bytes')
        let start = 0
        let end = stat.size - 1
        const range = /^bytes=(\d*)-(\d*)$/.exec(req.headers.range ?? '')
        if (range && (range[1] !== '' || range[2] !== '')) {
          if (range[1] === '') { // the last N bytes
            start = Math.max(0, stat.size - Number(range[2]))
          } else {
            start = Number(range[1])
            if (range[2] !== '') {
              end = Math.min(end, Number(range[2]))
            }
          }
          if (start > end || start >= stat.size) {
            res.statusCode = 416
            res.setHeader('Content-Range', `bytes */${stat.size}`)
            return res.end()
          }
          res.statusCode = 206
          res.setHeader('Content-Range', `bytes ${start}-${end}/${stat.size}`)
        }
        res.setHeader('Content-Length', String(end - start + 1))
        if (req.method === 'HEAD') {
          return res.end()
        }
        fs.createReadStream(file, { start, end }).pipe(res)
      })
    },

    buildStart() {
      if (!building) {
        return
      }
      if (!bookId) {
        this.error('VITE_BOOK_ID is not set (environment or web/.env.local): the static build holds one book.')
      }
      if (!fs.existsSync(path.join(bookDir, 'ru.json'))) {
        this.error(`Book not found: ${bookDir} (set VITE_DATA_DIR if the data folder is not ../data).`)
      }
    },

    closeBundle() {
      if (!building) {
        return
      }
      const outDir = path.join(root, 'dist')
      const publicDir = path.join(root, 'public')
      // Other files of public/ are copied as they are. (Books used to be copied there by hand; they are not any more.)
      if (fs.existsSync(publicDir)) {
        for (const name of fs.readdirSync(publicDir)) {
          if (name !== 'data') {
            fs.cpSync(path.join(publicDir, name), path.join(outDir, name), { recursive: true })
          }
        }
      }
      // Only what the app loads (the JSON is also bundled for file://, but served over http it is fetched), not
      // words/, backups or sources.
      const bookOut = path.join(outDir, 'data', bookId)
      for (const name of BOOK_FILES) {
        if (fs.existsSync(path.join(bookDir, name))) {
          fs.cpSync(path.join(bookDir, name), path.join(bookOut, name), { recursive: true })
        }
      }
    },
  }
}

export default defineConfig(({ command, mode }) => {
  const root = process.cwd()
  const env = loadEnv(mode, root, 'VITE_')
  const bookId = env.VITE_BOOK_ID ?? ''
  const dataDir = path.resolve(root, env.VITE_DATA_DIR || '../data')
  const building = command === 'build'
  return {
    base: './',
    plugins: [fixForFileProtocol, books(root, dataDir, bookId, building)],
    // Public files are copied by the plugin above, which leaves out the books.
    build: { copyPublicDir: false },
  }
})
