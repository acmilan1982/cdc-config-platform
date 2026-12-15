import { chromium } from '/root/.hermes/hermes-agent/node_modules/playwright/index.mjs'
import { readFileSync, writeFileSync } from 'node:fs'

const real = JSON.parse(readFileSync('/tmp/r5-evidence/api-8081.json', 'utf8'))
const clone = (o) => JSON.parse(JSON.stringify(o))

const results = { real: {}, before5173: {}, simulated: {} }

async function probeLeft(page) {
  return await page.evaluate(() => {
    const pct = document.querySelector('.lsl-center-pct')
    const empty = document.querySelector('[data-testid="donut-empty"]')
    const sub = document.querySelector('.lsl-center-sub')
    const wrap = document.querySelector('.lsl-chart-wrap')
    const cs = pct ? getComputedStyle(pct) : null
    const pr = pct?.getBoundingClientRect()
    const wr = wrap?.getBoundingClientRect()
    const kpis = [...document.querySelectorAll('.lsl-mini-kpi')].map((e) =>
      e.textContent.replace(/\s+/g, ' ').trim(),
    )
    return {
      viewport: [innerWidth, innerHeight],
      pctText: pct?.textContent ?? null,
      pctFontSize: cs?.fontSize ?? null,
      pctFontWeight: cs?.fontWeight ?? null,
      pctColor: cs?.color ?? null,
      pctBox: pr
        ? {
            left: +pr.left.toFixed(2), top: +pr.top.toFixed(2),
            width: +pr.width.toFixed(2), height: +pr.height.toFixed(2),
            centerX: +(pr.left + pr.width / 2).toFixed(2),
            centerY: +(pr.top + pr.height / 2).toFixed(2),
          }
        : null,
      wrapBox: wr
        ? {
            left: +wr.left.toFixed(2), top: +wr.top.toFixed(2),
            width: +wr.width.toFixed(2), height: +wr.height.toFixed(2),
            centerX: +(wr.left + wr.width / 2).toFixed(2),
            centerY: +(wr.top + wr.height / 2).toFixed(2),
          }
        : null,
      pctWithinWrap: !!(
        pr && wr &&
        pr.left >= wr.left && pr.right <= wr.right &&
        pr.top >= wr.top && pr.bottom <= wr.bottom
      ),
      subText: sub?.textContent ?? null,
      emptyText: empty?.textContent ?? null,
      kpis,
      errorDots: document.querySelectorAll('.lsl-source-row [data-testid="error-dot"]').length,
    }
  })
}

const sizes = [['1k', 1920, 947], ['2k', 2560, 1307]]
const browser = await chromium.launch({
  headless: true,
  args: ['--no-sandbox', '--proxy-server=direct://', '--proxy-bypass-list=*'],
})

async function openWithPayload(payload, w, h) {
  const ctx = await browser.newContext({ viewport: { width: w, height: h } })
  const page = await ctx.newPage()
  await page.route('**/api/large-screen/dashboard', (route) =>
    route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify(payload),
    }),
  )
  await page.goto('http://127.0.0.1:5174/large-screen', { waitUntil: 'networkidle' })
  await page.waitForSelector('.lsl-chart-wrap', { timeout: 15000 })
  await page.waitForTimeout(600)
  return { ctx, page }
}

// 1) 真实页面（5174 新预览）：100.00% 样例
for (const [name, w, h] of sizes) {
  const ctx = await browser.newContext({ viewport: { width: w, height: h } })
  const page = await ctx.newPage()
  await page.goto('http://127.0.0.1:5174/large-screen', { waitUntil: 'networkidle' })
  await page.waitForSelector('.lsl-center-pct', { timeout: 15000 })
  await page.waitForTimeout(400)
  results.real[name] = await probeLeft(page)
  await page.screenshot({ path: `/tmp/r5-evidence/real-${name}.png` })
  await ctx.close()
}

// 2) 改前对照（保留的 5173 旧预览，只读访问）：仅取样计算字号与截图
for (const [name, w, h] of sizes) {
  const ctx = await browser.newContext({ viewport: { width: w, height: h } })
  const page = await ctx.newPage()
  await page.goto('http://127.0.0.1:5173/large-screen', { waitUntil: 'networkidle' })
  await page.waitForSelector('.lsl-center-pct', { timeout: 15000 })
  await page.waitForTimeout(400)
  results.before5173[name] = await probeLeft(page)
  await page.screenshot({ path: `/tmp/r5-evidence/before-${name}.png` })
  await ctx.close()
}

// 3) 模拟部分成功样例：成功 2 / 错误 1 => 66.67%，出错机构数 1
const partial = clone(real)
partial.data.coreMetrics = {
  ...partial.data.coreMetrics,
  todaySync: 3,
  todaySuccess: 2,
  todayError: 1,
  todaySuccessRate: 66.67,
}
partial.data.todayRatio = { successCount: 2, errorCount: 1 }
partial.data.todayErrorInstitutionCount = 1
partial.data.todaySourceDatabases = [
  { rank: 1, key: 'sim-partial-src-1', name: '模拟源库-成功', successCount: 2, errorCount: 0, totalCount: 2 },
  { rank: 2, key: 'sim-partial-src-2', name: '模拟源库-出错', successCount: 0, errorCount: 1, totalCount: 1 },
]

// 4) 模拟精确整数样例：成功 12,345 / 错误 1 => 99.99%，A22/A45 复核整数计数
const exact = clone(real)
const exactRate = Number(((12345 / 12346) * 100).toFixed(2))
exact.data.coreMetrics = {
  ...exact.data.coreMetrics,
  todaySync: 12346,
  todaySuccess: 12345,
  todayError: 1,
  todaySuccessRate: exactRate,
}
exact.data.todayRatio = { successCount: 12345, errorCount: 1 }
exact.data.todayErrorInstitutionCount = 1
exact.data.todaySourceDatabases = [
  { rank: 1, key: 'sim-exact-src-1', name: '模拟源库-精确计数', successCount: 12345, errorCount: 1, totalCount: 12346 },
]

// 5) 模拟全零样例：今日暂无数据，成功量/错误量/出错机构数均为 0
const zero = clone(real)
zero.data.coreMetrics = {
  ...zero.data.coreMetrics,
  todaySync: 0,
  todaySuccess: 0,
  todayError: 0,
  todaySuccessRate: 0,
}
zero.data.todayRatio = { successCount: 0, errorCount: 0 }
zero.data.todayErrorInstitutionCount = 0
zero.data.todaySourceDatabases = []
zero.data.todayTargetDatabases = []

for (const [key, payload, shot] of [
  ['partial', partial, 'sim-partial'],
  ['exact', exact, 'sim-exact'],
  ['zero', zero, 'sim-zero'],
]) {
  results.simulated[key] = { samplePayload: payload.data.coreMetrics }
  for (const [name, w, h] of sizes) {
    const { ctx, page } = await openWithPayload(payload, w, h)
    if (key === 'zero') await page.waitForSelector('[data-testid="donut-empty"]', { timeout: 15000 })
    else await page.waitForSelector('.lsl-center-pct', { timeout: 15000 })
    results.simulated[key][name] = await probeLeft(page)
    await page.screenshot({ path: `/tmp/r5-evidence/${shot}-${name}.png` })
    await ctx.close()
  }
}

writeFileSync('/tmp/r5-evidence/a45-results.json', JSON.stringify(results, null, 2))
console.log(JSON.stringify(results, null, 2))
await browser.close()
