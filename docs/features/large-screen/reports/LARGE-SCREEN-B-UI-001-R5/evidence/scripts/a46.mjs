import { chromium } from '/root/.hermes/hermes-agent/node_modules/playwright/index.mjs'
import { readFileSync, writeFileSync } from 'node:fs'

const real = JSON.parse(readFileSync('/tmp/r5-evidence/api-8081.json', 'utf8'))
const clone = (o) => JSON.parse(JSON.stringify(o))

const results = { samplesDescription: {
  static5: '模拟 5 家源库（来自隔离拦截响应，非真实数据）',
  cycle50: '模拟 50 家源库（来自隔离拦截响应，非真实数据）',
  hoverTopScroll50: '模拟 50 家源库，顶部停留及上滚中悬停（隔离拦截响应）',
  hoverBottom12: '模拟 12 家源库，触底停留悬停（隔离拦截响应）',
} }

function payloadWithSources(rows) {
  const p = clone(real)
  p.data.todaySourceDatabases = rows
  p.data.coreMetrics = { ...p.data.coreMetrics }
  return p
}

const staticRows = [
  { rank: 1, key: 'sim-src-a', name: '样例源库-甲', successCount: 8000000, errorCount: 0, totalCount: 8000000 },
  { rank: 2, key: 'sim-src-b', name: '样例源库-乙', successCount: 2999900, errorCount: 100, totalCount: 3000000 },
  { rank: 3, key: 'sim-src-c', name: '样例源库-丙', successCount: 1000000, errorCount: 0, totalCount: 1000000 },
  { rank: 4, key: 'sim-src-d', name: '样例源库-丁', successCount: 0, errorCount: 0, totalCount: 0 },
  { rank: 5, key: 'sim-src-e', name: '样例源库-戊', successCount: 0, errorCount: 0, totalCount: 0 },
]

function makeMany(count) {
  const rows = []
  for (let i = 0; i < count; i++) {
    const total = i < count - 2 ? 50000000 - i * 500000 : 0
    const hasError = i === 2
    rows.push({
      rank: i + 1,
      key: `sim-many-${String(i + 1).padStart(2, '0')}`,
      name: `样例源库-${String(i + 1).padStart(2, '0')}`,
      successCount: hasError ? total - 12345 : total,
      errorCount: hasError ? 12345 : 0,
      totalCount: total,
    })
  }
  return rows
}

function initRecorder() {
  window.__r5rec = { samples: [], scrollTrueAt: null }
  const loop = () => {
    const vp = document.querySelector('[data-testid="source-list"]')
    if (vp) {
      const track = vp.querySelector('.lsl-source-track')
      const tf = track ? track.style.transform || '' : ''
      const m = /translateY\((-?[\d.]+)px\)/.exec(tf)
      let y = m ? -Number(m[1]) : 0
      if (Object.is(y, -0)) y = 0
      const now = performance.now()
      const scrolling = vp.getAttribute('data-scrolling')
      const paused = vp.getAttribute('data-paused')
      if (scrolling === 'true' && window.__r5rec.scrollTrueAt === null) {
        window.__r5rec.scrollTrueAt = now
      }
      window.__r5rec.samples.push({ t: now, y, scrolling, paused })
    }
    requestAnimationFrame(loop)
  }
  requestAnimationFrame(loop)
}

async function domState(page) {
  return await page.evaluate(() => {
    const vp = document.querySelector('[data-testid="source-list"]')
    if (!vp) return null
    const track = vp.querySelector('.lsl-source-track')
    const max = Math.max(0, track.scrollHeight - vp.clientHeight)
    const m = /translateY\((-?[\d.]+)px\)/.exec(track.style.transform || '')
    let y = m ? -Number(m[1]) : 0
    if (Object.is(y, -0)) y = 0
    return {
      t: +performance.now().toFixed(1),
      y: +y.toFixed(2),
      max,
      scrolling: vp.getAttribute('data-scrolling'),
      paused: vp.getAttribute('data-paused'),
      vpClientHeight: vp.clientHeight,
      trackScrollHeight: track.scrollHeight,
      rowCount: vp.querySelectorAll('[data-source-id]').length,
      transform: track.style.transform,
    }
  })
}

async function pickVisibleRow(page) {
  return await page.evaluate(() => {
    const vp = document.querySelector('[data-testid="source-list"]')
    const vr = vp.getBoundingClientRect()
    const rows = [...vp.querySelectorAll('[data-source-id]')]
    for (const r of rows) {
      const rr = r.getBoundingClientRect()
      if (rr.top >= vr.top + 4 && rr.bottom <= vr.bottom - 4 && rr.height > 10) {
        return {
          key: r.getAttribute('data-source-id'),
          name: r.querySelector('.lsl-row-name')?.textContent,
          x: rr.left + rr.width / 2,
          y: rr.top + rr.height / 2,
        }
      }
    }
    return null
  })
}

async function waitScrollAttr(page, value, timeout = 20000) {
  await page.waitForFunction(
    (val) => document.querySelector('[data-testid="source-list"]')?.getAttribute('data-scrolling') === val,
    value,
    { timeout, polling: 20 },
  )
}

async function waitPaused(page, value, timeout = 20000) {
  await page.waitForFunction(
    (val) => document.querySelector('[data-testid="source-list"]')?.getAttribute('data-paused') === val,
    value,
    { timeout, polling: 20 },
  )
}

async function waitY(page, mode, threshold, timeout = 90000) {
  await page.waitForFunction(
    ({ m, v }) => {
      const vp = document.querySelector('[data-testid="source-list"]')
      if (!vp) return false
      const track = vp.querySelector('.lsl-source-track')
      const max = Math.max(0, track.scrollHeight - vp.clientHeight)
      const mt = /translateY\((-?[\d.]+)px\)/.exec(track.style.transform || '')
      let y = mt ? -Number(mt[1]) : 0
      if (Object.is(y, -0)) y = 0
      if (m === 'ge_max') return max > 0 && y >= max - 0.01
      if (m === 'ge_half') return max > 0 && y >= max / 2
      if (m === 'gt0') return y > 0.001
      if (m === 'eq0') return y <= 0.001
      if (m === 'gt') return y > v
      if (m === 'ge') return y >= v
      if (m === 'le') return y <= v
      return false
    },
    { m: mode, v: threshold },
    { timeout, polling: 20 },
  )
}

function analyzeSamples(rec, max, vp, track) {
  const samples = rec.samples.filter((s) => s.scrolling === 'true')
  const scrollTrueAt = rec.scrollTrueAt
  const firstMove = samples.find((s) => s.y > 0.001) || null
  let initialHoldMs = null
  if (scrollTrueAt != null && firstMove) initialHoldMs = +(firstMove.t - scrollTrueAt).toFixed(1)

  // 速度：取首个位移后 0.3s～2.5s 且未触底、未暂停的样本做线性回归。
  let speedPxPerSec = null
  let speedWindow = null
  if (firstMove) {
    const lo = firstMove.t + 300
    const hi = firstMove.t + 2500
    const pts = samples.filter(
      (s) => s.t >= lo && s.t <= hi && s.y > 0.001 && s.y < max - 0.5 && s.paused === 'false',
    )
    if (pts.length > 5) {
      const t0 = pts[0].t
      let sx = 0, sy = 0, sxx = 0, sxy = 0
      const n = pts.length
      for (const p of pts) {
        const x = (p.t - t0) / 1000
        sx += x; sy += p.y; sxx += x * x; sxy += x * p.y
      }
      const slope = (n * sxy - sx * sy) / (n * sxx - sx * sx)
      speedPxPerSec = +slope.toFixed(3)
      speedWindow = {
        fromMs: Math.round(lo),
        toMs: Math.round(hi),
        samples: n,
        deltaY: +(pts[n - 1].y - pts[0].y).toFixed(2),
        deltaSec: +((pts[n - 1].t - pts[0].t) / 1000).toFixed(3),
      }
    }
  }

  const bottomArrival = samples.find((s) => max > 0 && s.y >= max - 0.5) || null
  let returnTop = null
  let secondStart = null
  if (bottomArrival) {
    const bi = samples.indexOf(bottomArrival)
    returnTop = samples.slice(bi + 1).find((s) => s.y <= 0.001) || null
    if (returnTop) {
      const ri = samples.indexOf(returnTop)
      secondStart = samples.slice(ri + 1).find((s) => s.y > 0.001) || null
    }
  }

  const pausedSpans = []
  let cur = null
  for (const s of samples) {
    if (s.paused === 'true' && !cur) cur = { start: s, last: s }
    else if (s.paused === 'true' && cur) cur.last = s
    else if (s.paused === 'false' && cur) {
      pausedSpans.push({
        startT: +cur.start.t.toFixed(1),
        endT: +s.t.toFixed(1),
        durationMs: +(s.t - cur.start.t).toFixed(1),
        yStart: +cur.start.y.toFixed(2),
        yEnd: +cur.last.y.toFixed(2),
        maxAbsDeltaY: +Math.max(...samples.filter((q) => q.t >= cur.start.t && q.t <= cur.last.t).map((q) => Math.abs(q.y - cur.start.y))).toFixed(3),
      })
      cur = null
    }
  }

  return {
    max,
    vpClientHeight: vp,
    trackScrollHeight: track,
    scrollTrueAt: scrollTrueAt == null ? null : +scrollTrueAt.toFixed(1),
    firstMoveAt: firstMove ? +firstMove.t.toFixed(1) : null,
    initialHoldMs,
    speedPxPerSec,
    speedWindow,
    bottomArrivalAt: bottomArrival ? +bottomArrival.t.toFixed(1) : null,
    returnTopAt: returnTop ? +returnTop.t.toFixed(1) : null,
    bottomHoldMs: bottomArrival && returnTop ? +(returnTop.t - bottomArrival.t).toFixed(1) : null,
    secondStartAt: secondStart ? +secondStart.t.toFixed(1) : null,
    secondTopHoldMs: returnTop && secondStart ? +(secondStart.t - returnTop.t).toFixed(1) : null,
    pausedSpans,
    sampleCount: rec.samples.length,
  }
}

const browser = await chromium.launch({
  headless: true,
  args: ['--no-sandbox', '--proxy-server=direct://', '--proxy-bypass-list=*'],
})

async function newPageWithPayload(payload, w, h, withRecorder = true) {
  const ctx = await browser.newContext({ viewport: { width: w, height: h } })
  const page = await ctx.newPage()
  page.setDefaultTimeout(90000)
  if (withRecorder) await page.addInitScript(initRecorder)
  await page.route('**/api/large-screen/dashboard', (route) =>
    route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(payload) }),
  )
  await page.goto('http://127.0.0.1:5174/large-screen', { waitUntil: 'networkidle' })
  await page.waitForSelector('[data-testid="source-list"]', { timeout: 15000 })
  return { ctx, page }
}

// ---------- 1) 5 家静止（1K/2K） ----------
results.static5 = {}
for (const [name, w, h] of [['1k', 1920, 947], ['2k', 2560, 1307]]) {
  const { ctx, page } = await newPageWithPayload(payloadWithSources(staticRows), w, h, false)
  await page.waitForTimeout(300)
  const t0 = await domState(page)
  await page.waitForTimeout(3500)
  const t1 = await domState(page)
  const extra = await page.evaluate(() => {
    const vp = document.querySelector('[data-testid="source-list"]')
    const rows = [...vp.querySelectorAll('[data-source-id]')]
    const first = rows[0]
    const nameEl = first.querySelector('.lsl-row-name')
    const track = first.querySelector('.lsl-bar-track')
    const bars = rows.map((r) => {
      const bar = r.querySelector('.lsl-bar')
      const tr = r.querySelector('.lsl-bar-track')
      return {
        id: r.getAttribute('data-source-id'),
        inlineWidth: bar ? bar.style.width : null,
        barPx: bar ? +bar.getBoundingClientRect().width.toFixed(2) : null,
        trackPx: tr ? +tr.getBoundingClientRect().width.toFixed(2) : null,
        text: r.textContent.replace(/\s+/g, ' ').trim(),
      }
    })
    return {
      rowCount: rows.length,
      errorDotCount: vp.querySelectorAll('[data-testid="error-dot"]').length,
      nameColumnWidth: nameEl ? +nameEl.getBoundingClientRect().width.toFixed(2) : null,
      barTrackWidth: track ? +track.getBoundingClientRect().width.toFixed(2) : null,
      bars,
      hoverTipAbsent: !document.querySelector('[data-testid="source-tip"]'),
    }
  })
  await page.screenshot({ path: `/tmp/r5-evidence/sim-5-static-${name}.png` })
  results.static5[name] = {
    description: results.samplesDescription.static5,
    viewport: [w, h],
    atStart: t0,
    after3500ms: t1,
    stayedStatic: t0.y === 0 && t1.y === 0 && t1.scrolling === 'false',
    transformUnchanged: t0.transform === t1.transform,
    ...extra,
  }
  await ctx.close()
}

// ---------- 2) 50 家完整滚动周期（1K） ----------
const many50 = makeMany(50)
{
  const { ctx, page } = await newPageWithPayload(payloadWithSources(many50), 1920, 947, true)
  await waitScrollAttr(page, 'true')
  const initial = await domState(page)
  await page.screenshot({ path: '/tmp/r5-evidence/sim-50-initial.png' })
  await waitY(page, 'ge_half', 0, 90000)
  const mid = await domState(page)
  await page.screenshot({ path: '/tmp/r5-evidence/sim-50-mid.png' })
  await waitY(page, 'ge_max', 0, 90000)
  const bottom = await domState(page)
  await page.screenshot({ path: '/tmp/r5-evidence/sim-50-bottom.png' })
  await waitY(page, 'eq0', 0, 90000)
  const topReturned = await domState(page)
  await waitY(page, 'gt0', 0, 90000)
  const secondStart = await domState(page)
  await page.screenshot({ path: '/tmp/r5-evidence/sim-50-second-start.png' })
  const rec = await page.evaluate(() => window.__r5rec)
  const listInfo = await page.evaluate(() => {
    const vp = document.querySelector('[data-testid="source-list"]')
    const rows = [...vp.querySelectorAll('[data-source-id]')]
    return {
      rowCount: rows.length,
      errorDotCount: vp.querySelectorAll('[data-testid="error-dot"]').length,
      zeroRows: rows.filter((r) => r.textContent.includes('样例源库-49') || r.textContent.includes('样例源库-50')).map((r) => r.textContent.replace(/\s+/g, ' ').trim()),
      lastText: rows[rows.length - 1].textContent.replace(/\s+/g, ' ').trim(),
      firstText: rows[0].textContent.replace(/\s+/g, ' ').trim(),
    }
  })
  const analysis = analyzeSamples(rec, initial.max, initial.vpClientHeight, initial.trackScrollHeight)
  results.cycle50 = {
    description: results.samplesDescription.cycle50,
    viewport: [1920, 947],
    max: initial.max,
    vpClientHeight: initial.vpClientHeight,
    trackScrollHeight: initial.trackScrollHeight,
    snapshots: { initial, mid, bottom, topReturned, secondStart },
    analysis,
    listInfo,
  }
  await ctx.close()
}

// ---------- 3) 50 家：顶部停留悬停 + 上滚中悬停 ----------
{
  const { ctx, page } = await newPageWithPayload(payloadWithSources(many50), 1920, 947, true)
  await waitScrollAttr(page, 'true')
  const row0 = await pickVisibleRow(page)
  await page.mouse.move(row0.x, row0.y)
  await waitPaused(page, 'true')
  const hoverTopStart = await domState(page)
  await page.waitForTimeout(2600)
  const hoverTopHeld = await domState(page)
  await page.screenshot({ path: '/tmp/r5-evidence/sim-50-hover-top.png' })
  await page.mouse.move(2, 2)
  await waitPaused(page, 'false')
  const afterLeaveTop = await domState(page)
  await waitY(page, 'gt0', 0, 30000)
  const afterResumeTop = await domState(page)

  await waitY(page, 'gt', 40, 90000)
  const hoverRow = await pickVisibleRow(page)
  const beforeHoverScroll = await domState(page)
  await page.mouse.move(hoverRow.x, hoverRow.y)
  await waitPaused(page, 'true')
  const hoverScrollStart = await domState(page)
  await page.waitForTimeout(1200)
  const hoverScrollHeld = await domState(page)
  await page.screenshot({ path: '/tmp/r5-evidence/sim-50-hover-scroll.png' })
  await page.mouse.move(2, 2)
  await waitPaused(page, 'false')
  const afterLeaveScroll = await domState(page)
  await page.waitForTimeout(600)
  const afterResumeScroll = await domState(page)
  const rec = await page.evaluate(() => window.__r5rec)
  const analysis = analyzeSamples(rec, beforeHoverScroll.max, beforeHoverScroll.vpClientHeight, beforeHoverScroll.trackScrollHeight)
  results.hoverTopScroll50 = {
    description: results.samplesDescription.hoverTopScroll50,
    viewport: [1920, 947],
    hoveredRowTop: row0,
    hoveredRowScroll: hoverRow,
    states: {
      hoverTopStart, hoverTopHeld, afterLeaveTop, afterResumeTop,
      beforeHoverScroll, hoverScrollStart, hoverScrollHeld, afterLeaveScroll, afterResumeScroll,
    },
    checks: {
      topHoldFrozen: hoverTopStart.y === 0 && hoverTopHeld.y === 0 && hoverTopHeld.paused === 'true',
      topResumedToScroll: afterResumeTop.y > 0.001,
      scrollFrozen: Math.abs(hoverScrollHeld.y - hoverScrollStart.y) < 0.05 && hoverScrollHeld.paused === 'true',
      scrollResumeDelta: +(afterResumeScroll.y - hoverScrollStart.y).toFixed(2),
      scrollNoJumpOnResume: Math.abs(afterLeaveScroll.y - hoverScrollStart.y) < 1.5,
    },
    analysis,
  }
  await ctx.close()
}

// ---------- 4) 12 家：触底停留悬停 ----------
{
  const many12 = makeMany(12)
  const { ctx, page } = await newPageWithPayload(payloadWithSources(many12), 1920, 947, true)
  await waitScrollAttr(page, 'true')
  await waitY(page, 'ge_max', 0, 30000)
  const bottomArrived = await domState(page)
  const rowB = await pickVisibleRow(page)
  await page.mouse.move(rowB.x, rowB.y)
  await waitPaused(page, 'true')
  const hoverBottomStart = await domState(page)
  await page.waitForTimeout(2200)
  const hoverBottomHeld = await domState(page)
  await page.screenshot({ path: '/tmp/r5-evidence/sim-12-hover-bottom.png' })
  await page.mouse.move(2, 2)
  await waitPaused(page, 'false')
  const afterLeaveBottom = await domState(page)
  await waitY(page, 'eq0', 0, 15000)
  const returnedTop = await domState(page)
  const rec = await page.evaluate(() => window.__r5rec)
  const analysis = analyzeSamples(rec, bottomArrived.max, bottomArrived.vpClientHeight, bottomArrived.trackScrollHeight)
  results.hoverBottom12 = {
    description: results.samplesDescription.hoverBottom12,
    viewport: [1920, 947],
    hoveredRow: rowB,
    states: { bottomArrived, hoverBottomStart, hoverBottomHeld, afterLeaveBottom, returnedTop },
    checks: {
      bottomFrozenPastHold: hoverBottomStart.y === bottomArrived.max && hoverBottomHeld.y === bottomArrived.max && hoverBottomHeld.paused === 'true',
      returnedTopAfterLeave: returnedTop.y === 0,
    },
    analysis,
  }
  await ctx.close()
}

writeFileSync('/tmp/r5-evidence/a46-results.json', JSON.stringify(results, null, 2))
console.log(JSON.stringify({
  static5_1k: {
    stayedStatic: results.static5['1k'].stayedStatic,
    rowCount: results.static5['1k'].rowCount,
    vp: results.static5['1k'].atStart.vpClientHeight,
    track: results.static5['1k'].atStart.trackScrollHeight,
    nameCol: results.static5['1k'].nameColumnWidth,
    barTrack: results.static5['1k'].barTrackWidth,
    bars: results.static5['1k'].bars,
    errorDots: results.static5['1k'].errorDotCount,
  },
  static5_2k: {
    stayedStatic: results.static5['2k'].stayedStatic,
    rowCount: results.static5['2k'].rowCount,
    nameCol: results.static5['2k'].nameColumnWidth,
    barTrack: results.static5['2k'].barTrackWidth,
  },
  cycle50: results.cycle50.analysis,
  cycle50ListInfo: results.cycle50.listInfo,
  hoverTopScroll50: { checks: results.hoverTopScroll50.checks, analysis: results.hoverTopScroll50.analysis,
    states: results.hoverTopScroll50.states },
  hoverBottom12: { checks: results.hoverBottom12.checks, analysis: results.hoverBottom12.analysis,
    states: results.hoverBottom12.states },
}, null, 2))
await browser.close()
