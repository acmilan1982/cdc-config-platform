import { chromium } from '/root/.hermes/hermes-agent/node_modules/playwright/index.mjs'
import { readFileSync, writeFileSync } from 'node:fs'

const real = JSON.parse(readFileSync('/tmp/r5-evidence/api-8081.json', 'utf8'))
const p = JSON.parse(JSON.stringify(real))
p.data.todaySourceDatabases = Array.from({ length: 50 }, (_, i) => ({
  rank: i + 1,
  key: `sim-anchor-${String(i + 1).padStart(2, '0')}`,
  name: `样例源库-${String(i + 1).padStart(2, '0')}`,
  successCount: 50000000 - i * 500000,
  errorCount: 0,
  totalCount: 50000000 - i * 500000,
}))

const browser = await chromium.launch({
  headless: true,
  args: ['--no-sandbox', '--proxy-server=direct://', '--proxy-bypass-list=*'],
})
const ctx = await browser.newContext({ viewport: { width: 1920, height: 947 } })
const page = await ctx.newPage()
page.setDefaultTimeout(30000)
await page.addInitScript(() => {
  window.__rec2 = { firstVpAt: null, firstScrollingTrueAt: null, firstMoveAt: null, eventLog: [] }
  let lastSc = null
  const loop = () => {
    const vp = document.querySelector('[data-testid="source-list"]')
    if (vp) {
      const now = performance.now()
      if (window.__rec2.firstVpAt === null) window.__rec2.firstVpAt = now
      const track = vp.querySelector('.lsl-source-track')
      const m = /translateY\((-?[\d.]+)px\)/.exec(track ? track.style.transform || '' : '')
      let y = m ? -Number(m[1]) : 0
      if (Object.is(y, -0)) y = 0
      const sc = vp.getAttribute('data-scrolling')
      if (sc === 'true' && window.__rec2.firstScrollingTrueAt === null) {
        window.__rec2.firstScrollingTrueAt = now
        window.__rec2.eventLog.push(['scrollTrue', +now.toFixed(1)])
      }
      if (y > 0.001 && window.__rec2.firstMoveAt === null) {
        window.__rec2.firstMoveAt = now
        window.__rec2.eventLog.push(['firstMove', +now.toFixed(1), +y.toFixed(3)])
      }
      if (sc !== lastSc) {
        lastSc = sc
        window.__rec2.eventLog.push(['scrollingAttr', sc, +now.toFixed(1)])
      }
    }
    requestAnimationFrame(loop)
  }
  requestAnimationFrame(loop)
})
await page.route('**/api/large-screen/dashboard', (route) =>
  route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(p) }),
)
await page.goto('http://127.0.0.1:5174/large-screen', { waitUntil: 'networkidle' })
await page.waitForFunction(
  () => {
    const vp = document.querySelector('[data-testid="source-list"]')
    if (!vp) return false
    const track = vp.querySelector('.lsl-source-track')
    const m = /translateY\((-?[\d.]+)px\)/.exec(track.style.transform || '')
    return m && -Number(m[1]) > 0.5
  },
  null,
  { timeout: 30000, polling: 20 },
)
const rec = await page.evaluate(() => window.__rec2)
const dom = await page.evaluate(() => {
  const vp = document.querySelector('[data-testid="source-list"]')
  const track = vp.querySelector('.lsl-source-track')
  return {
    max: track.scrollHeight - vp.clientHeight,
    rows: vp.querySelectorAll('[data-source-id]').length,
    transform: track.style.transform,
  }
})
const result = {
  description: '模拟 50 家源库（隔离拦截响应），复核首次溢出顶部停留起点（DOM 首次出现 → 首次位移）',
  viewport: [1920, 947],
  rec,
  dom,
  deltasMs: {
    firstVpToFirstMove: +(rec.firstMoveAt - rec.firstVpAt).toFixed(1),
    firstVpToScrollingTrue: +(rec.firstScrollingTrueAt - rec.firstVpAt).toFixed(1),
    scrollingTrueToFirstMove: +(rec.firstMoveAt - rec.firstScrollingTrueAt).toFixed(1),
  },
}
writeFileSync('/tmp/r5-evidence/a46-anchor.json', JSON.stringify(result, null, 2))
console.log(JSON.stringify(result, null, 2))
await browser.close()
