import { defineConfig, loadEnv, Plugin } from 'vite'
import fs from 'node:fs'
import path from 'node:path'
import { type BookJson, parseSegmentSpec, subsetBook } from './build-tools/bookSubset'

const fixForFileProtocol: Plugin = {
  name: 'fix-for-file-protocol',
  apply: 'build',
  transformIndexHtml(html: string) {
    return html
      .replace(/ crossorigin/g, '')
      .replace(/ type="module"/g, '')
  }
}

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
 *   `virtual:book` (for `file://`, which cannot fetch), and only that book's app files are written into
 *   `dist/data/<bookId>/`, so other books and their audio neither bloat the bundle nor end up in `dist/`.
 *   `VITE_SEGMENTS` (for example `s001-s004`, `1-4`, `s001,s003`) cuts the book down to those chapters: their
 *   text, links, cues and audio only, which makes the build small enough to hand out in pieces.
 */
function books(root: string, dataDir: string, bookId: string, segmentSpec: string, building: boolean): Plugin {
  const bookDir = path.join(dataDir, bookId)
  const virtualId = 'virtual:book'
  let book: BookJson | null = null // the book of the static build, read once
  let cues: Record<string, unknown> = {}

  function readBook(): BookJson {
    if (book) {
      return book
    }
    const whole: BookJson = {
      ru: readJson(path.join(bookDir, 'ru.json')) as BookJson['ru'],
      en: readJson(path.join(bookDir, 'en.json')) as BookJson['en'],
      chunks: readJson(path.join(bookDir, 'chunks.json')) as BookJson['chunks'],
      audioIndex: readJson(path.join(bookDir, 'audio_index.json')) as BookJson['audioIndex'],
    }
    if (fs.existsSync(path.join(bookDir, 'links.json'))) {
      whole.links = readJson(path.join(bookDir, 'links.json')) as BookJson['links']
    }
    const segmentIds = parseSegmentSpec(segmentSpec, whole.audioIndex.segments.map((s) => s.id))
    book = segmentIds === null ? whole : subsetBook(whole, segmentIds)
    cues = {}
    for (const segment of book.audioIndex.segments) {
      const file = path.join(bookDir, 'cues', segment.id + '.json')
      if (fs.existsSync(file)) {
        cues[segment.id] = readJson(file)
      }
    }
    return book
  }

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
      const { ru, en, chunks, audioIndex, links } = readBook()
      return 'export default ' + JSON.stringify({ ru, en, chunks, audioIndex, links, cues })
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
      try {
        const { audioIndex, chunks } = readBook()
        if (audioIndex.segments.length === 0 || chunks.chunks.length === 0) {
          this.error('Nothing to build: the chosen chapters have no audio segments or no chunks.')
        }
        for (const segment of audioIndex.segments) {
          if (!(segment.id in cues)) {
            this.warn(`No cues for ${segment.id} (cues/${segment.id}.json): that chapter will not highlight.`)
          }
        }
      } catch (e) {
        this.error(e instanceof Error ? e.message : String(e))
      }
    },

    closeBundle() {
      if (!building) {
        return
      }
      const { ru, en, chunks, audioIndex, links } = readBook()
      const outDir = path.join(root, 'dist')
      const publicDir = path.join(root, 'public')
      // Other files of public/ are copied as they are. (Books used to be copied there by hand; they are not any more.)
      if (fs.existsSync(publicDir)) {
        for (const name of fs.readdirSync(publicDir)) {
          if (name !== 'data' && name !== '.gitkeep') {
            fs.cpSync(path.join(publicDir, name), path.join(outDir, name), { recursive: true })
          }
        }
      }
      // Only what the app loads (the JSON is also bundled for file://, but served over http it is fetched), not
      // words/, backups or sources; with VITE_SEGMENTS only the chosen chapters.
      const bookOut = path.join(outDir, 'data', bookId)
      const writeJson = (name: string, value: unknown): void => {
        fs.mkdirSync(path.dirname(path.join(bookOut, name)), { recursive: true })
        fs.writeFileSync(path.join(bookOut, name), JSON.stringify(value))
      }
      writeJson('ru.json', ru)
      writeJson('en.json', en)
      writeJson('chunks.json', chunks)
      writeJson('audio_index.json', audioIndex)
      if (links) {
        writeJson('links.json', links)
      }
      for (const [segmentId, segmentCues] of Object.entries(cues)) {
        writeJson(`cues/${segmentId}.json`, segmentCues)
      }
      for (const segment of audioIndex.segments) {
        if (/^https?:\/\//.test(segment.audioFile) || segment.audioFile.startsWith('/')) {
          continue // not in the book folder
        }
        const from = path.join(bookDir, segment.audioFile)
        if (!fs.existsSync(from)) {
          console.warn(`Audio file missing: ${from}`)
          continue
        }
        fs.mkdirSync(path.dirname(path.join(bookOut, segment.audioFile)), { recursive: true })
        fs.copyFileSync(from, path.join(bookOut, segment.audioFile))
      }
    },
  }
}

export default defineConfig(({ command, mode }) => {
  const root = process.cwd()
  const env = loadEnv(mode, root, 'VITE_')
  const bookId = env.VITE_BOOK_ID ?? ''
  const dataDir = path.resolve(root, env.VITE_DATA_DIR || '../data')
  const segmentSpec = env.VITE_SEGMENTS ?? ''
  const building = command === 'build'
  return {
    base: './',
    plugins: [fixForFileProtocol, books(root, dataDir, bookId, segmentSpec, building)],
    // Public files are copied by the plugin above, which leaves out the books.
    build: { copyPublicDir: false },
  }
})
