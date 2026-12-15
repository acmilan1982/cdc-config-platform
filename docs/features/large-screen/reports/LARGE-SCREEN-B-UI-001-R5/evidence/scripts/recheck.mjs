import { chromium } from '/root/.hermes/hermes-agent/node_modules/playwright/index.mjs'
import { readFileSync, writeFileSync } from 'node:fs'

const api = JSON.parse(readFileSync('/tmp/r5-evidence/api-8081.json', 'utf8'))
const data = api.data
const results = {
  apiSummary: {
    sourceRowCount: data.todaySourceDatabases.length,
    sourceZeroCount: data.todaySourceDatabases.filter((r) => (r.totalCount || 0) === 0).length,
    sourceErrorCount: data.todaySourceDatabases.filter((r) => (r.errorCount || 0) > 0).length,
    targetRowCount: data.todayTargetDatabases.length,
    targetZeroCount: data.todayTargetDatabases.filter((r) => (r.totalCount || 0) === 0).length,
    targetDbCount: data.coverageStats.targetDbCount,
    dataUpdateTime: data.dataUpdateTime,
    dataStatus: data.dataStatus,
    coreMetrics: data.coreMetrics,
    todayRatio: data.todayRatio,
  },
  real: {},
}

const browser = await chromium.launch({
  headless: true,
  args: ['--no-sandbox', '--proxy-server=direct://', '--proxy-bypass-list=*'],
})

for (const [name, w, h] of [['1k', 1920, 947], ['2k', 2560, 1307]]) {
  const ctx = await browser.newContext({ viewport: { width: w, height: h } })
  const page = await ctx.newPage()
  await page.goto('http://127.0.0.1:5174/large-screen', { waitUntil: 'networkidle' })
  await page.waitForSelector('[data-testid="source-list"]', { timeout: 15000 })
  await page.waitForTimeout(500)

  const layout = await page.evaluate(() => {
    const panels = [...document.querySelectorAll('.bsp-panel')].map((p) => {
      const header = p.querySelector('.bsp-panel-header')
      const unit = p.querySelector('.bsp-panel-unit')
      const hr = header?.getBoundingClientRect()
      const ur = unit?.getBoundingClientRect()
      return {
        title: p.querySelector('.bsp-panel-title')?.textContent.replace(/\s+/g, ' ').trim(),
        unitText: unit?.textContent ?? null,
        unitSide: unit && hr && ur ? (ur.left + ur.width / 2 < hr.left + hr.width / 2 ? 'left' : 'right') : null,
        unitNearHeaderTop: !!(unit && hr && ur && ur.top >= hr.top - 2 && ur.bottom <= hr.bottom + 20),
      }
    })
    const vp = document.querySelector('[data-testid="source-list"]')
    const rows = [...vp.querySelectorAll('[data-source-id]')]
    const first = rows[0]
    const nameEl = first?.querySelector('.lsl-row-name')
    const track = first?.querySelector('.lsl-bar-track')
    const wrap = document.querySelector('.lsc-table-wrap')
    const trows = [...document.querySelectorAll('[data-testid="target-list"] tbody tr')]
    const heroNums = [...document.querySelectorAll('.lsc-hero-kpi-num')].map((e) => ({
      text: e.textContent.replace(/\s+/g, ' ').trim(),
      title: e.getAttribute('title'),
      unitText: e.querySelector('.lsc-hero-kpi-unit')?.textContent,
    }))
    const triple = [...document.querySelectorAll('.lsc-triple-box')].map((b) => b.textContent.replace(/\s+/g, ' ').trim())
    return {
      panels,
      heroNums,
      triple,
      source: {
        rowCount: rows.length,
        scrolling: vp.getAttribute('data-scrolling'),
        paused: vp.getAttribute('data-paused'),
        vpClientHeight: vp.clientHeight,
        trackScrollHeight: vp.querySelector('.lsl-source-track')?.scrollHeight,
        zeroCount: rows.filter((r) => r.querySelector('.lsl-row-count')?.textContent === '0.00').length,
        errorDotCount: vp.querySelectorAll('[data-testid="error-dot"]').length,
        firstRowText: first?.textContent.replace(/\s+/g, ' ').trim(),
        nameColumnWidth: nameEl ? +nameEl.getBoundingClientRect().width.toFixed(2) : null,
        barTrackWidth: track ? +track.getBoundingClientRect().width.toFixed(2) : null,
        firstTransform: vp.querySelector('.lsl-source-track')?.style.transform,
      },
      target: {
        targetDbCount: document.querySelector('[data-testid="target-db-count"]')?.textContent,
        renderedRows: trows.length,
        zeroRenderedRows: trows.filter((r) => [...r.querySelectorAll('td')].slice(1).every((td) => td.textContent === '0.00')).length,
        wrapInternalScroll: wrap ? wrap.scrollHeight > wrap.clientHeight + 1 : null,
        wrapClientHeight: wrap?.clientHeight,
        wrapScrollHeight: wrap?.scrollHeight,
        ids: trows.map((r) => r.getAttribute('data-target-id')),
        names: trows.map((r) => r.querySelector('.lsc-td-name')?.textContent),
      },
      emptyPrompts: {
        donut: document.querySelector('[data-testid="donut-empty"]')?.textContent ?? null,
        source: document.querySelector('.lsl-empty')?.textContent ?? null,
        target: document.querySelector('[data-testid="target-empty"]')?.textContent ?? null,
      },
    }
  })

  // 悬停第一行源库，验证提示内容与暂停
  const rowInfo = await page.evaluate(() => {
    const vp = document.querySelector('[data-testid="source-list"]')
    const vr = vp.getBoundingClientRect()
    const row = vp.querySelector('[data-source-id]')
    const rr = row.getBoundingClientRect()
    return { x: rr.left + rr.width / 2, y: rr.top + rr.height / 2, key: row.getAttribute('data-source-id'), visible: rr.top >= vr.top && rr.bottom <= vr.bottom }
  })
  await page.mouse.move(rowInfo.x, rowInfo.y)
  await page.waitForSelector('[data-testid="source-tip"]', { timeout: 5000 })
  await page.waitForTimeout(150)
  const hover = await page.evaluate(() => {
    const vp = document.querySelector('[data-testid="source-list"]')
    const tip = document.querySelector('[data-testid="source-tip"]')
    return {
      paused: vp.getAttribute('data-paused'),
      tipText: tip?.textContent.replace(/\s+/g, ' ').trim(),
      tipLines: [...tip.querySelectorAll('.lsl-tip-line')].map((e) => e.textContent.replace(/\s+/g, ' ').trim()),
      tipName: tip?.querySelector('.lsl-tip-name')?.textContent,
      transform: vp.querySelector('.lsl-source-track')?.style.transform,
    }
  })
  await page.screenshot({ path: `/tmp/r5-evidence/real-hover-${name}.png` })
  const firstApi = data.todaySourceDatabases[0]
  const hoverMatchesApi =
    hover.tipName === firstApi.name &&
    hover.tipLines[0] === `同步量：${firstApi.totalCount.toLocaleString('en-US')} 条` &&
    hover.tipLines[1].includes(`${firstApi.successCount.toLocaleString('en-US')} 条`) &&
    hover.tipLines[2].includes(`${firstApi.errorCount.toLocaleString('en-US')} 条`)
  await page.mouse.move(2, 2)
  await page.waitForFunction(
    () => document.querySelector('[data-testid="source-list"]')?.getAttribute('data-paused') === 'false',
    null,
    { timeout: 5000 },
  )
  const afterLeave = await page.evaluate(() => ({
    paused: document.querySelector('[data-testid="source-list"]')?.getAttribute('data-paused'),
    tipAbsent: !document.querySelector('[data-testid="source-tip"]'),
  }))

  results.real[name] = { viewport: [w, h], layout, rowInfo, hover, hoverMatchesApi, afterLeave }
  await ctx.close()
}

writeFileSync('/tmp/r5-evidence/recheck-results.json', JSON.stringify(results, null, 2))
console.log(JSON.stringify(results, null, 2))
await browser.close()
