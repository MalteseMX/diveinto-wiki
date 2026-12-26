import fs from 'node:fs'
import path from 'node:path'

function walk(dir) {
  const out = []
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    if (entry.name === '.vitepress' || entry.name === 'node_modules' || entry.name === 'public') continue
    const full = path.join(dir, entry.name)
    if (entry.isDirectory()) out.push(...walk(full))
    else if (entry.name.endsWith('.md')) out.push(full)
  }
  return out.sort()
}

const files = walk('docs')
let errors = 0
const diagramIds = new Map()
const mermaidRegex = /^\s*```mermaid/mi
const diagramSlotRegex = /<DiagramSlot\b[^>]*?\bid="([^"]+)"[^>]*>/g

console.log(`Scanning ${files.length} markdown files in docs/...`)

for (const file of files) {
  const content = fs.readFileSync(file, 'utf8')
  if (mermaidRegex.test(content)) {
    console.error(`[ERROR] Forbidden Mermaid block in: ${file}`)
    errors++
  }
  if (content.includes('about:blank#')) {
    console.error(`[ERROR] Leftover about:blank# link in: ${file}`)
    errors++
  }

  let inFence = false
  for (const [idx, line] of content.split(/\r?\n/).entries()) {
    if (/^\s*```/.test(line)) {
      inFence = !inFence
      continue
    }
    if (inFence) continue
    for (const inlineCode of line.matchAll(/`([^`]+)`/g)) {
      if (inlineCode[1].includes('{{')) {
        console.error(`[ERROR] Inline code contains "{{" (use <code v-pre>...</code>) in ${file}:${idx + 1}`)
        errors++
      }
    }
  }

  let match
  let count = 0
  while ((match = diagramSlotRegex.exec(content)) !== null) {
    count++
    const id = match[1]
    if (!/^[a-z0-9-]+$/.test(id)) {
      console.error(`[ERROR] Invalid DiagramSlot id "${id}" in: ${file}`)
      errors++
    }
    if (diagramIds.has(id)) {
      console.error(`[ERROR] Duplicate DiagramSlot id "${id}" in: ${file} (already in ${diagramIds.get(id)})`)
      errors++
    } else {
      diagramIds.set(id, file)
    }
  }
  if (count > 0) {
    console.log(`  [OK] ${file.replaceAll('\\', '/')} — ${count} DiagramSlot(s)`)
  }
}

console.log(`Total unique DiagramSlots: ${diagramIds.size}`)
if (errors > 0) {
  console.error(`Audit FAILED with ${errors} error(s).`)
  process.exit(1)
}

if (process.argv.includes('--dist')) {
  const distDir = path.join('docs', '.vitepress', 'dist')
  const checkAnchorFile = (rel) => {
    const html = fs.readFileSync(path.join(distDir, rel), 'utf8')
    const ids = new Set([...html.matchAll(/\bid="([^"]+)"/g)].map((m) => decodeURIComponent(m[1])))
    const links = [...html.matchAll(/href="#([^"]+)"/g)]
      .map((m) => decodeURIComponent(m[1]))
      .filter((h) => !h.startsWith('VP') && h !== 'app')
    const broken = links.filter((h) => !ids.has(h))
    if (broken.length > 0) {
      console.error(`[ERROR] Broken hash links in ${rel}:`, broken)
      errors++
    } else {
      console.log(`  [OK] dist/${rel} — ${links.length} hash anchor(s) verified`)
    }
  }
  checkAnchorFile('11-algorithms/01-leetcode-interview-guide.html')
  checkAnchorFile('11-algorithms/02-java-algorithm-templates.html')

  const sample = fs.readFileSync(path.join(distDir, '01-cs-fundamentals/01-process-thread-coroutine.html'), 'utf8')
  const marker = sample.indexOf('diagram-body-content')
  if (marker === -1) {
    console.error('[ERROR] DiagramSlot component did not render in dist sample!')
    errors++
  } else {
    const snippet = sample.slice(marker, marker + 220)
    if (snippet.includes('<ul><li><strong>')) {
      console.log('  [OK] DiagramSlot inner markdown parsed cleanly to <ul><li><strong>')
    } else {
      console.error('[ERROR] DiagramSlot inner markdown not parsed properly:', snippet)
      errors++
    }
  }
  if (errors > 0) process.exit(1)
}

console.log('Audit PASSED with 0 errors.')
