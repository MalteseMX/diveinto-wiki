import fs from 'node:fs'
import path from 'node:path'
import { execFileSync } from 'node:child_process'
import { pathToFileURL } from 'node:url'

/**
 * Render SVG contact sheets via headless Chrome for fast visual verification.
 * Usage:
 *   node scripts/render-contact-sheet.mjs S01
 *   node scripts/render-contact-sheet.mjs id1,id2,id3
 *   node scripts/render-contact-sheet.mjs S01 --out <dir>
 */
const args = process.argv.slice(2)
if (args.length === 0) {
  console.error('Usage: node scripts/render-contact-sheet.mjs <SHARD|id1,id2> [--out dir] [--per-sheet 6]')
  process.exit(1)
}

const target = args[0]
let outDir = path.resolve('C:/Users/Maxwell/AppData/Roaming/orca/agy-sessions/7af9d0b800688385ac0121b184efe262/brain/fb1f313f-5970-42d2-a57b-32c93da3a3ba/scratch/sheets', target.replace(/[^a-zA-Z0-9_-]/g, '_'))
let perSheet = 6
for (let i = 1; i < args.length; i++) {
  if (args[i] === '--out' && args[i + 1]) outDir = path.resolve(args[++i])
  if (args[i] === '--per-sheet' && args[i + 1]) perSheet = Number(args[++i])
}

let ids = []
const shardsPath = path.resolve('scripts', 'svg-shards.json')
if (/^S\d{2}$/.test(target) && fs.existsSync(shardsPath)) {
  const shards = JSON.parse(fs.readFileSync(shardsPath, 'utf8'))
  if (!shards[target]) {
    console.error(`Unknown shard: ${target}`)
    process.exit(1)
  }
  ids = shards[target].ids
} else {
  ids = target.split(',').map((s) => s.trim()).filter(Boolean)
}

const diagramsDir = path.resolve('docs', 'public', 'diagrams')
const missing = ids.filter((id) => !fs.existsSync(path.join(diagramsDir, `${id}.svg`)))
if (missing.length > 0) {
  console.error(`Missing SVG file(s) (${missing.length}):`, missing.slice(0, 10))
  process.exit(1)
}

// Fast XML sanity check (unescaped & or stray < inside tags / mismatched root)
const xmlErrors = []
for (const id of ids) {
  const raw = fs.readFileSync(path.join(diagramsDir, `${id}.svg`), 'utf8')
  const noComments = raw.replace(/<!--[\s\S]*?-->/g, '')
  const badAmp = noComments.match(/&(?!(?:amp|lt|gt|quot|apos|#\d+|#x[0-9a-fA-F]+);)/g)
  if (badAmp) xmlErrors.push(`${id}: unescaped & (${badAmp.length}x)`)
  if (!noComments.includes('<svg') || !noComments.includes('</svg>') || !noComments.includes('viewBox=')) {
    xmlErrors.push(`${id}: broken <svg> envelope`)
  }
  if (noComments.includes('<script')) xmlErrors.push(`${id}: forbidden <script>`)
  // Check raw `<` inside <text>...</text> (ignoring tspan)
  const textBlocks = [...noComments.matchAll(/<text\b[^>]*>([\s\S]*?)<\/text>/g)]
  for (const m of textBlocks) {
    const cleaned = m[1].replace(/<\/?tspan\b[^>]*>/g, '')
    if (cleaned.includes('<') || cleaned.includes('>')) {
      xmlErrors.push(`${id}: raw < or > inside <text>: "${cleaned.slice(0, 40)}"`)
      break
    }
  }
}
if (xmlErrors.length > 0) {
  console.error('XML pre-check FAILED:')
  for (const e of xmlErrors) console.error('  -', e)
  process.exit(1)
}

const chromeCandidates = [
  'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe',
  'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe',
]
const chrome = chromeCandidates.find((p) => fs.existsSync(p))
if (!chrome) {
  console.error('Neither Chrome nor Edge found.')
  process.exit(1)
}

fs.mkdirSync(outDir, { recursive: true })
const sheetPaths = []
const cols = 2
const cellW = 860

for (let i = 0; i < ids.length; i += perSheet) {
  const slice = ids.slice(i, i + perSheet)
  const sheetIdx = Math.floor(i / perSheet) + 1
  const rows = Math.ceil(slice.length / cols)
  const htmlPath = path.join(outDir, `sheet-${String(sheetIdx).padStart(2, '0')}.html`)
  const pngPath = path.join(outDir, `sheet-${String(sheetIdx).padStart(2, '0')}.png`)

  const rowHeights = []
  const cards = slice
    .map((id, idx) => {
      const svgPath = path.join(diagramsDir, `${id}.svg`)
      const url = pathToFileURL(svgPath).href
      const raw = fs.readFileSync(svgPath, 'utf8')
      const vb = raw.match(/viewBox="([^"]+)"/)?.[1] || '0 0 1120 620'
      const parts = vb.trim().split(/[\s,]+/).map(Number)
      const vw = parts[2] || 1120
      const vh = parts[3] || 620
      const renderedH = Math.ceil((vh / vw) * (cellW - 18)) + 44
      const r = Math.floor(idx / cols)
      rowHeights[r] = Math.max(rowHeights[r] || 0, renderedH)
      return `<div class="cell">
  <div class="meta"><code>${id}</code><span>viewBox: ${vb}</span></div>
  <img src="${url}" alt="${id}" />
</div>`
    })
    .join('\n')

  const html = `<!doctype html>
<html>
<head>
<meta charset="utf-8" />
<style>
  * { box-sizing: border-box; }
  body { margin: 0; padding: 16px; background: #e2e8f0; font-family: 'Segoe UI', 'Microsoft YaHei', sans-serif; }
  .grid { display: grid; grid-template-columns: repeat(${cols}, ${cellW}px); gap: 16px; width: ${cols * cellW + (cols - 1) * 16}px; }
  .cell { background: #ffffff; border: 1px solid #cbd5e1; border-radius: 10px; padding: 8px; }
  .meta { display: flex; justify-content: space-between; font-size: 12px; color: #334155; padding: 0 4px 6px; }
  .meta code { font-weight: 700; color: #0f766e; }
  img { display: block; width: 100%; height: auto; }
</style>
</head>
<body>
<div class="grid">${cards}</div>
</body>
</html>`
  fs.writeFileSync(htmlPath, html, 'utf8')

  const winW = cols * cellW + (cols - 1) * 16 + 36
  const totalGridH = rowHeights.reduce((a, b) => a + b, 0) + Math.max(0, rows - 1) * 16
  const winH = totalGridH + 56

  // Verify XML inside Chrome DOMParser too by loading straight file? Using img check: dump-dom not needed if pre-check caught entities;
  // also check chrome screenshot exits 0 and png is non-empty.
  execFileSync(
    chrome,
    [
      '--headless=new',
      '--disable-gpu',
      '--no-sandbox',
      '--allow-file-access-from-files',
      `--window-size=${winW},${winH}`,
      `--screenshot=${pngPath}`,
      pathToFileURL(htmlPath).href,
    ],
    { stdio: 'pipe' },
  )
  const sz = fs.statSync(pngPath).size
  console.log(`Rendered ${pngPath} (${Math.round(sz / 1024)} KB, ${slice.length} SVGs)`)
  sheetPaths.push(pngPath)
}

console.log(`Done: ${ids.length} SVGs across ${sheetPaths.length} contact sheet(s) in ${outDir}`)
