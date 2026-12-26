import fs from 'node:fs'
import path from 'node:path'

const diagramsDir = path.join('docs', 'public', 'diagrams')
const manifestPath = path.join('scripts', 'diagram-manifest.json')
const outPath = path.join('docs', '.vitepress', 'theme', 'diagrams.ts')

fs.mkdirSync(diagramsDir, { recursive: true })

const validIds = new Set()
if (fs.existsSync(manifestPath)) {
  const manifest = JSON.parse(fs.readFileSync(manifestPath, 'utf8'))
  for (const item of manifest) validIds.add(item.id)
}

const files = fs
  .readdirSync(diagramsDir)
  .filter((name) => /\.(svg|png|webp|jpe?g)$/i.test(name))
  .sort()

const entries = []
let errors = 0

for (const file of files) {
  const id = file.replace(/\.[^.]+$/, '')
  if (validIds.size > 0 && !validIds.has(id)) {
    console.warn(`[WARN] Asset "${file}" does not match any DiagramSlot id in manifest.`)
  }
  if (file.endsWith('.svg')) {
    const svg = fs.readFileSync(path.join(diagramsDir, file), 'utf8')
    if (!svg.includes('<svg') || !svg.includes('</svg>') || !svg.includes('viewBox=')) {
      console.error(`[ERROR] Invalid SVG structure in ${file}`)
      errors++
    }
    if (svg.includes('<script')) {
      console.error(`[ERROR] Forbidden <script> tag inside ${file}`)
      errors++
    }
  }
  entries.push(`  '${id}': '/diagrams/${file}',`)
}

if (errors > 0) process.exit(1)

const content = `/**
 * 全局配图资源映射表（由 \`node scripts/register-diagrams.mjs\` 自动生成）。
 * 已完成正式配图：${entries.length}${validIds.size > 0 ? ` / ${validIds.size}` : ''}
 */
export const DIAGRAM_ASSETS: Record<string, string> = {
${entries.join('\n')}
}
`

fs.writeFileSync(outPath, content, 'utf8')
console.log(`Registered ${entries.length}${validIds.size > 0 ? ` / ${validIds.size}` : ''} diagram asset(s) -> ${outPath}`)
