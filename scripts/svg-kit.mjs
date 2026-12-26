import fs from 'node:fs'
import path from 'node:path'

export const DIAGRAMS_DIR = path.resolve('docs', 'public', 'diagrams')

export const SANS = "'PingFang SC', 'Microsoft YaHei', 'Noto Sans SC', 'Segoe UI', system-ui, sans-serif"
export const MONO = "'JetBrains Mono', 'Cascadia Code', ui-monospace, monospace"

export const P = {
  slate:   { bg: '#f8fafc', soft: '#f1f5f9', border: '#94a3b8', light: '#cbd5e1', stroke: '#475569', text: '#1e293b', muted: '#64748b', arr: 'arr-slate' },
  teal:    { bg: '#f0fdfa', soft: '#ccfbf1', border: '#0d9488', light: '#99f6e4', stroke: '#0f766e', text: '#134e4a', muted: '#115e59', arr: 'arr-teal' },
  emerald: { bg: '#ecfdf5', soft: '#d1fae5', border: '#059669', light: '#a7f3d0', stroke: '#047857', text: '#064e3b', muted: '#047857', arr: 'arr-em' },
  sky:     { bg: '#f0f9ff', soft: '#e0f2fe', border: '#0284c7', light: '#bae6fd', stroke: '#0369a1', text: '#0c4a6e', muted: '#0369a1', arr: 'arr-sk' },
  indigo:  { bg: '#eef2ff', soft: '#e0e7ff', border: '#6366f1', light: '#c7d2fe', stroke: '#4338ca', text: '#312e81', muted: '#4338ca', arr: 'arr-in' },
  violet:  { bg: '#f5f3ff', soft: '#ede9fe', border: '#7c3aed', light: '#ddd6fe', stroke: '#6d28d9', text: '#4c1d95', muted: '#6d28d9', arr: 'arr-vi' },
  amber:   { bg: '#fffbeb', soft: '#fef3c7', border: '#f59e0b', light: '#fde68a', stroke: '#d97706', text: '#78350f', muted: '#92400e', arr: 'arr-am' },
  rose:    { bg: '#fff1f2', soft: '#ffe4e6', border: '#e11d48', light: '#fecdd3', stroke: '#be123c', text: '#881337', muted: '#9f1239', arr: 'arr-ro' },
  cyan:    { bg: '#ecfeff', soft: '#cffafe', border: '#0891b2', light: '#a5f3fc', stroke: '#0e7490', text: '#164e63', muted: '#0e7490', arr: 'arr-cy' },
}

export function esc(str) {
  return String(str ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;')
}

/** Estimate rendered text width in px for mixed CJK + ASCII text. */
export function textWidth(str, fontSize = 11.5, mono = false) {
  let w = 0
  for (const ch of String(str ?? '')) {
    const code = ch.codePointAt(0)
    if (code > 0x2e80) {
      w += fontSize * 1.03
    } else if (mono) {
      w += fontSize * 0.62
    } else if ('ijlI.,:;|!\'"`()[]{}'.includes(ch)) {
      w += fontSize * 0.34
    } else if ('mwMW@%#&'.includes(ch)) {
      w += fontSize * 0.85
    } else if (ch === ' ') {
      w += fontSize * 0.3
    } else {
      w += fontSize * 0.57
    }
  }
  return w
}

/** Wrap mixed CJK + ASCII text into lines that fit maxWidth. */
export function wrapText(str, maxWidth, fontSize = 11.5, mono = false) {
  const rawLines = String(str ?? '').split('\n')
  const out = []
  for (const raw of rawLines) {
    if (!raw.trim()) {
      out.push('')
      continue
    }
    let cur = ''
    let curW = 0
    for (let i = 0; i < raw.length; i++) {
      const ch = raw[i]
      const cw = textWidth(ch, fontSize, mono)
      if (curW + cw > maxWidth && cur.length > 0) {
        // Avoid orphan punctuation at start of next line; break on space if near end
        const lastSpace = cur.lastIndexOf(' ')
        if (ch.codePointAt(0) <= 0x2e80 && lastSpace > cur.length * 0.55) {
          out.push(cur.slice(0, lastSpace).trimEnd())
          cur = cur.slice(lastSpace + 1) + ch
          curW = textWidth(cur, fontSize, mono)
        } else {
          out.push(cur.trimEnd())
          cur = ch === ' ' ? '' : ch
          curW = ch === ' ' ? 0 : cw
        }
      } else {
        cur += ch
        curW += cw
      }
    }
    if (cur) out.push(cur.trimEnd())
  }
  return out
}

export function svgDoc({
  width = 1120,
  height = 580,
  title,
  desc = '',
  badge = '原理图解',
  subtitle = '',
  body,
  footer = '',
  canvas = null,
  defsExtra = '',
}) {
  const badgeW = Math.max(88, Math.ceil(textWidth(badge, 11.5) + 28))
  const titleX = 32 + badgeW + 14
  const maxTitleW = width - titleX - 32
  let titleSize = 20
  if (textWidth(title, titleSize) > maxTitleW) titleSize = 17.5
  if (textWidth(title, titleSize) > maxTitleW) titleSize = 15.5
  if (textWidth(title, titleSize) > maxTitleW) titleSize = 14

  const subSize = textWidth(subtitle, 12.2) > width - 64 ? 11.2 : 12.2

  const canvasSvg = canvas
    ? `<rect x="${canvas.x ?? 28}" y="${canvas.y ?? 96}" width="${canvas.w ?? width - 56}" height="${canvas.h ?? height - (footer ? 142 : 120)}" rx="${canvas.rx ?? 12}" fill="${canvas.fill ?? '#f8fafc'}" stroke="${canvas.stroke ?? '#eef2f6'}" stroke-width="1"/>`
    : ''

  const footerSvg = footer
    ? `<line x1="32" y1="${height - 42}" x2="${width - 32}" y2="${height - 42}" stroke="#e2e8f0" stroke-width="1"/>
  <text x="${width / 2}" y="${height - 22}" text-anchor="middle" dominant-baseline="central" class="sans" font-size="11" fill="#475569">${esc(footer)}</text>`
    : ''

  const markerColors = [
    ['arr-slate', '#475569'],
    ['arr-teal', '#0f766e'],
    ['arr-em', '#059669'],
    ['arr-sk', '#0284c7'],
    ['arr-in', '#4f46e5'],
    ['arr-vi', '#7c3aed'],
    ['arr-am', '#d97706'],
    ['arr-ro', '#e11d48'],
    ['arr-cy', '#0891b2'],
  ]
  const markers = markerColors
    .map(
      ([id, color]) =>
        `    <marker id="${id}" viewBox="0 0 10 10" refX="8.8" refY="5" markerWidth="6.5" markerHeight="6.5" orient="auto-start-reverse">
      <path d="M 0 1.2 L 9 5 L 0 8.8 z" fill="${color}"/>
    </marker>`,
    )
    .join('\n')

  return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ${width} ${height}" width="${width}" height="${height}" role="img" aria-labelledby="t desc">
  <title id="t">${esc(title)}</title>
  <desc id="desc">${esc(desc || subtitle || title)}</desc>
  <defs>
    <style>
      .sans { font-family: ${SANS}; }
      .mono { font-family: ${MONO}; }
    </style>
    <filter id="sh" x="-4%" y="-6%" width="108%" height="118%">
      <feDropShadow dx="0" dy="2.5" stdDeviation="3" flood-color="#0f172a" flood-opacity="0.06"/>
    </filter>
${markers}
${defsExtra}
  </defs>

  <rect x="0" y="0" width="${width}" height="${height}" rx="16" fill="#ffffff"/>
  <rect x="0.75" y="0.75" width="${width - 1.5}" height="${height - 1.5}" rx="15.25" fill="none" stroke="#e2e8f0" stroke-width="1.5"/>

  <rect x="32" y="23" width="${badgeW}" height="25" rx="12.5" fill="#f0fdfa" stroke="#99f6e4" stroke-width="1"/>
  <text x="${32 + badgeW / 2}" y="35.5" text-anchor="middle" dominant-baseline="central" class="sans" font-size="11.2" font-weight="700" fill="#0f766e">${esc(badge)}</text>
  <text x="${titleX}" y="35.5" dominant-baseline="central" class="sans" font-size="${titleSize}" font-weight="700" fill="#0f172a">${esc(title)}</text>
  ${subtitle ? `<text x="32" y="67" dominant-baseline="central" class="sans" font-size="${subSize}" fill="#475569">${esc(subtitle)}</text>` : ''}
  <line x1="32" y1="84" x2="${width - 32}" y2="84" stroke="#e2e8f0" stroke-width="1"/>

  ${canvasSvg}
${body}
  ${footerSvg}
</svg>
`
}

export function card({
  x,
  y,
  w,
  h,
  rx = 10,
  fill = '#ffffff',
  stroke = '#cbd5e1',
  sw = 1.4,
  dash = '',
  shadow = true,
  headerH = 0,
  headerFill = '#f1f5f9',
  headerText = '',
  headerColor = '#0f172a',
  headerSize = 12,
  headerAlign = 'middle',
  headerMono = false,
  badge = '',
  badgeFill = '#0f766e',
  badgeColor = '#ffffff',
  badgeW = 0,
}) {
  const parts = []
  const dashAttr = dash ? ` stroke-dasharray="${dash}"` : ''
  parts.push(`<rect x="${x}" y="${y}" width="${w}" height="${h}" rx="${rx}" fill="${fill}" stroke="${stroke}" stroke-width="${sw}"${dashAttr}/>`)
  if (headerH > 0) {
    parts.push(`<rect x="${x + sw / 2}" y="${y + sw / 2}" width="${w - sw}" height="${headerH}" rx="${Math.max(0, rx - 1)}" fill="${headerFill}"/>`)
    parts.push(`<rect x="${x + sw / 2}" y="${y + headerH - Math.min(12, headerH / 2)}" width="${w - sw}" height="${Math.min(12, headerH / 2) + sw / 2}" fill="${headerFill}"/>`)
    let tx = headerAlign === 'middle' ? x + w / 2 : x + 12
    if (badge) {
      const bw = badgeW || Math.max(32, Math.ceil(textWidth(badge, 10.2, true) + 14))
      const bh = Math.min(20, headerH - 10)
      const by = y + (headerH - bh) / 2
      parts.push(`<rect x="${x + 10}" y="${by}" width="${bw}" height="${bh}" rx="5" fill="${badgeFill}"/>`)
      parts.push(`<text x="${x + 10 + bw / 2}" y="${by + bh / 2}" text-anchor="middle" dominant-baseline="central" class="mono" font-size="10.2" font-weight="700" fill="${badgeColor}">${esc(badge)}</text>`)
      if (headerAlign !== 'middle') tx = x + 10 + bw + 9
      else tx = x + 10 + bw + (w - 10 - bw - 8) / 2
    }
    if (headerText) {
      parts.push(`<text x="${tx}" y="${y + headerH / 2}" text-anchor="${headerAlign}" dominant-baseline="central" class="${headerMono ? 'mono' : 'sans'}" font-size="${headerSize}" font-weight="700" fill="${headerColor}">${esc(headerText)}</text>`)
    }
    parts.push(`<line x1="${x + 1}" y1="${y + headerH + 0.5}" x2="${x + w - 1}" y2="${y + headerH + 0.5}" stroke="${stroke}" stroke-opacity="0.35" stroke-width="1"/>`)
  }
  return shadow ? `<g filter="url(#sh)">\n${parts.map((s) => '  ' + s).join('\n')}\n</g>` : parts.join('\n')
}

export function txt({
  x,
  y,
  t,
  size = 11.5,
  weight = '400',
  fill = '#1e293b',
  anchor = 'start',
  baseline = 'central',
  mono = false,
  maxWidth = 0,
}) {
  let fs = size
  if (maxWidth > 0) {
    while (fs > 8.2 && textWidth(t, fs, mono) > maxWidth) fs -= 0.4
  }
  return `<text x="${x}" y="${y}" text-anchor="${anchor}" dominant-baseline="${baseline}" class="${mono ? 'mono' : 'sans'}" font-size="${Number(fs.toFixed(1))}" font-weight="${weight}" fill="${fill}">${esc(t)}</text>`
}

export function lines({
  x,
  y,
  items,
  size = 11,
  lineH = 18,
  fill = '#334155',
  weight = '400',
  anchor = 'start',
  mono = false,
  maxWidth = 0,
}) {
  const expanded = []
  for (const it of items) {
    const str = typeof it === 'string' ? it : it.t
    const itemFill = typeof it === 'object' && it.fill ? it.fill : fill
    const itemWeight = typeof it === 'object' && it.weight ? it.weight : weight
    const itemMono = typeof it === 'object' && it.mono !== undefined ? it.mono : mono
    const itemSize = typeof it === 'object' && it.size ? it.size : size
    const wrapped = maxWidth > 0 ? wrapText(str, maxWidth, itemSize, itemMono) : [str]
    for (const wline of wrapped) {
      expanded.push({ t: wline, fill: itemFill, weight: itemWeight, mono: itemMono, size: itemSize })
    }
  }
  return expanded
    .map(
      (ln, i) =>
        `<text x="${x}" y="${Number((y + i * lineH).toFixed(1))}" text-anchor="${anchor}" dominant-baseline="central" class="${ln.mono ? 'mono' : 'sans'}" font-size="${ln.size}" font-weight="${ln.weight}" fill="${ln.fill}">${esc(ln.t)}</text>`,
    )
    .join('\n')
}

export function pill({
  x,
  y,
  w = 0,
  h = 22,
  t,
  fill = '#f1f5f9',
  stroke = '#cbd5e1',
  sw = 1,
  color = '#334155',
  size = 10.2,
  weight = '700',
  mono = false,
  centered = false,
  rx = 0,
}) {
  const pw = w || Math.ceil(textWidth(t, size, mono) + 16)
  const px = centered ? x - pw / 2 : x
  const py = centered ? y - h / 2 : y
  const r = rx || h / 2
  return `<g>
  <rect x="${Number(px.toFixed(1))}" y="${Number(py.toFixed(1))}" width="${pw}" height="${h}" rx="${r}" fill="${fill}" stroke="${stroke}" stroke-width="${sw}"/>
  <text x="${Number((px + pw / 2).toFixed(1))}" y="${Number((py + h / 2).toFixed(1))}" text-anchor="middle" dominant-baseline="central" class="${mono ? 'mono' : 'sans'}" font-size="${size}" font-weight="${weight}" fill="${color}">${esc(t)}</text>
</g>`
}

export function arrow({ x1, y1, x2, y2, d = '', color = '#475569', marker = 'arr-slate', sw = 1.8, dash = '', both = false }) {
  const dashAttr = dash ? ` stroke-dasharray="${dash}"` : ''
  const startAttr = both && marker ? ` marker-start="url(#${marker})"` : ''
  const endAttr = marker ? ` marker-end="url(#${marker})"` : ''
  if (d) {
    return `<path d="${d}" fill="none" stroke="${color}" stroke-width="${sw}"${dashAttr}${startAttr}${endAttr}/>`
  }
  return `<line x1="${x1}" y1="${y1}" x2="${x2}" y2="${y2}" stroke="${color}" stroke-width="${sw}"${dashAttr}${startAttr}${endAttr}/>`
}

export function noteBox({ x, y, w, h, title, items, pal = P.amber, titleSize = 11.2, itemSize = 10.4, dash = '5 3' }) {
  const body = []
  body.push(`<rect x="${x}" y="${y}" width="${w}" height="${h}" rx="9" fill="${pal.bg}" stroke="${pal.border}" stroke-width="1.3"${dash ? ` stroke-dasharray="${dash}"` : ''}/>`)
  if (title) {
    body.push(txt({ x: x + 12, y: y + 17, t: title, size: titleSize, weight: '700', fill: pal.text, maxWidth: w - 24 }))
  }
  if (items?.length) {
    body.push(lines({ x: x + 12, y: y + (title ? 37 : 18), items, size: itemSize, lineH: 16.5, fill: pal.muted, maxWidth: w - 24 }))
  }
  return body.join('\n')
}

export function saveSvg(id, svg) {
  fs.mkdirSync(DIAGRAMS_DIR, { recursive: true })
  const trimmed = svg.trim() + '\n'
  if (!trimmed.startsWith('<svg') || !trimmed.includes('</svg>') || !trimmed.includes('viewBox=')) {
    throw new Error(`Invalid SVG envelope for ${id}`)
  }
  if (trimmed.includes('<script')) {
    throw new Error(`Forbidden <script> tag in ${id}`)
  }
  const outPath = path.join(DIAGRAMS_DIR, `${id}.svg`)
  fs.writeFileSync(outPath, trimmed, 'utf8')
  return outPath
}
