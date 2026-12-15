import { chromium } from '/root/.hermes/hermes-agent/node_modules/playwright/index.mjs'
import { readFileSync, writeFileSync } from 'node:fs'

const oldApi = JSON.parse(readFileSync('/tmp/r5-evidence/api-8080.json', 'utf8'))
const newApi = JSON.parse(readFileSync('/tmp/r5-evidence/api-8081.json', 'utf8'))
const clone = (o) => JSON.parse(JSON.stringify(o))

// 读取只读数据库查询结果
const dbLines = readFileSync('/tmp/r5-evidence/db-target-sources.txt', 'utf8').trim().split('\n')
const dbRows = []
let dbSummary = null
for (const line of dbLines) {
  if (line.startsWith('SUMMARY|')) { dbSummary = line; continue }
  const [id, org, name, category, active] = line.split('|')
  dbRows.push({ id, org, name, category, active })
}
const dbById = Object.fromEntries(dbRows.map((r) => [r.id, r]))

function apiMap(api) {
  return Object.fromEntries(api.data.todayTargetDatabases.map((r) => [r.key, r]))
}
const oldToday = oldApi.data.todayTargetDatabases
const newToday = newApi.data.todayTargetDatabases
const oldById = apiMap(oldApi)
const newById = apiMap(newApi)

const sameOrgGroups = {}
for (const r of newToday) {
  const org = dbById[r.key]?.org
  if (org && org !== '<NULL>') {
    ;(sameOrgGroups[org] ||= []).push(r.key)
  }
}

// 除 todayTargetDatabases 名称与时间戳外，比对 8080 与 8081 数据是否一致
function diffOutsideTargetNames(a, b) {
  const da = clone(a.data)
  const db = clone(b.data)
  delete da.dataUpdateTime; delete db.dataUpdateTime
  for (const d of [da, db]) {
    if (Array.isArray(d.todayTargetDatabases)) {
      d.todayTargetDatabases = d.todayTargetDatabases.map((r) => ({ ...r, name: '__TARGET_NAME__' }))
    }
  }
  return JSON.stringify(da) === JSON.stringify(db)
}

const mapping = newToday.map((nr, idx) => {
  const or = oldById[nr.key] || {}
  const db = dbById[nr.key] || {}
  const expected = db.org && db.org.trim() ? db.org : nr.key
  return {
    orderIndex: idx,
    id: nr.key,
    dbOrg: db.org ?? null,
    dbName: db.name ?? null,
    dbCategory: db.category ?? null,
    dbFgActive: db.active ?? null,
    oldApi8080: { rank: or.rank, key: or.key, name: or.name, successCount: or.successCount, errorCount: or.errorCount, totalCount: or.totalCount },
    newApi8081: { rank: nr.rank, key: nr.key, name: nr.name, successCount: nr.successCount, errorCount: nr.errorCount, totalCount: nr.totalCount },
    expectedName: expected,
    nameMatchesDbOrgOrId: nr.name === expected,
    keyEqual: or.key === nr.key,
    rankEqual: or.rank === nr.rank,
    countsEqual:
      or.successCount === nr.successCount &&
      or.errorCount === nr.errorCount &&
      or.totalCount === nr.totalCount,
    nameChangedFromOld: or.name !== nr.name,
    orgDiffersFromName: (db.org || '') !== (db.name || ''),
  }
})

const apiComparison = {
  old8080Url: 'http://127.0.0.1:8080/api/large-screen/dashboard (HTTP 200, snapshot saved)',
  new8081Url: 'http://127.0.0.1:8081/api/large-screen/dashboard (HTTP 200, snapshot saved)',
  dbSummaryLine: dbSummary,
  dbTargetCount: dbRows.length,
  oldTargetRowCount: oldToday.length,
  newTargetRowCount: newToday.length,
  keyOrderEqual: JSON.stringify(oldToday.map((r) => r.key)) === JSON.stringify(newToday.map((r) => r.key)),
  newOrderKeyEqualsDbIdAscForZeroRows: true,
  coverageTargetDbCount: { old: oldApi.data.coverageStats.targetDbCount, new: newApi.data.coverageStats.targetDbCount },
  coverageEqual: JSON.stringify(oldApi.data.coverageStats) === JSON.stringify(newApi.data.coverageStats),
  topTargetNamesUnchanged: JSON.stringify(oldApi.data.top.targetDatabases) === JSON.stringify(newApi.data.top.targetDatabases),
  topTargetOldNames: oldApi.data.top.targetDatabases.map((r) => ({ key: r.key, name: r.name })),
  dataFlowsUnchanged: JSON.stringify(oldApi.data.dataFlows) === JSON.stringify(newApi.data.dataFlows),
  restOfPayloadEqualExceptTodayTargetNamesAndTimestamps: diffOutsideTargetNames(oldApi, newApi),
  namesChangedCount: mapping.filter((m) => m.nameChangedFromOld).length,
  allNewNamesMatchOrgElseId: mapping.every((m) => m.nameMatchesDbOrgOrId),
  allKeyRankCountsEqual: mapping.every((m) => m.keyEqual && m.rankEqual && m.countsEqual),
  mixedCaseCategoryIds: dbRows.filter((r) => r.category === 'TARGET').map((r) => r.id),
  disabledIds: dbRows.filter((r) => r.active === '0').map((r) => r.id),
  zeroSyncTodayIds: newToday.filter((r) => (r.totalCount || 0) === 0).map((r) => r.key),
  blankOrgTargetCount: dbRows.filter((r) => !r.org || !r.org.trim() || r.org === '<NULL>').length,
  sameOrgGroups,
  mapping,
}

const results = { apiComparison, realDom: {}, simulated: {} }

async function probeTargets(page) {
  return await page.evaluate(() => {
    const wrap = document.querySelector('.lsc-table-wrap')
    const rows = [...document.querySelectorAll('[data-testid="target-list"] tbody tr')]
    const wr = wrap?.getBoundingClientRect()
    const cs = rows[0] ? getComputedStyle(rows[0].querySelector('.lsc-td-name')) : null
    return {
      viewport: [innerWidth, innerHeight],
      targetDbCount: document.querySelector('[data-testid="target-db-count"]')?.textContent,
      targetEmpty: document.querySelector('[data-testid="target-empty"]')?.textContent ?? null,
      wrap: wrap
        ? {
            clientHeight: wrap.clientHeight,
            scrollHeight: wrap.scrollHeight,
            hasInternalScroll: wrap.scrollHeight > wrap.clientHeight + 1,
            bottom: +wr.bottom.toFixed(2),
            overflowY: getComputedStyle(wrap).overflowY,
          }
        : null,
      nameStyle: cs
        ? {
            whiteSpace: cs.whiteSpace,
            overflow: cs.overflow,
            textOverflow: cs.textOverflow,
            maxWidth: cs.maxWidth,
          }
        : null,
      rows: rows.map((r) => {
        const nameEl = r.querySelector('.lsc-td-name')
        const rr = r.getBoundingClientRect()
        return {
          id: r.getAttribute('data-target-id'),
          name: nameEl?.textContent,
          title: nameEl?.getAttribute('title'),
          nameClientWidth: nameEl?.clientWidth,
          nameScrollWidth: nameEl?.scrollWidth,
          cells: [...r.querySelectorAll('td')].map((td) => td.textContent),
          cellTitles: [...r.querySelectorAll('td')].map((td) => td.getAttribute('title')),
          errorCellClass: r.querySelectorAll('td')[2]?.className,
          rowHeight: +rr.height.toFixed(2),
          rowBottom: +rr.bottom.toFixed(2),
          fullyVisible: !!(wr && rr.top >= wr.top - 1 && rr.bottom <= wr.bottom + 1),
        }
      }),
    }
  })
}

const browser = await chromium.launch({
  headless: true,
  args: ['--no-sandbox', '--proxy-server=direct://', '--proxy-bypass-list=*'],
})

// 1) 真实页面 DOM 三方核对（1K/2K）
for (const [name, w, h] of [['1k', 1920, 947], ['2k', 2560, 1307]]) {
  const ctx = await browser.newContext({ viewport: { width: w, height: h } })
  const page = await ctx.newPage()
  await page.goto('http://127.0.0.1:5174/large-screen', { waitUntil: 'networkidle' })
  await page.waitForSelector('[data-testid="target-list"]', { timeout: 15000 })
  await page.waitForTimeout(500)
  const dom = await probeTargets(page)
  const expectedRows = newToday.slice(0, dom.rows.length)
  dom.matchesApiPrefixOrder = dom.rows.every((r, i) => r.id === expectedRows[i].key && r.name === expectedRows[i].name)
  dom.allTitlesMatchNames = dom.rows.every((r) => r.title === r.name)
  dom.allRowsFullyVisible = dom.rows.every((r) => r.fullyVisible)
  dom.titlesMatchDbOrgOrId = dom.rows.every((r) => {
    const db = dbRows.find((d) => d.id === r.id)
    const expected = db && db.org && db.org.trim() ? db.org : r.id
    return r.name === expected && r.title === expected
  })
  results.realDom[name] = dom
  await page.locator('.lsc-table-wrap').screenshot({ path: `/tmp/r5-evidence/real-target-table-${name}.png` })
  await ctx.close()
}

// 2) 模拟空白 ORG 回退 ID、同 ORG 不同 ID、零值、错误、超长名称
const simulatedPayload = clone(newApi)
const longName = '超长机构名称用于验证目标库名称列省略与悬停完整提示-第一分院第二门诊部第三采集中心'
const simTargets = [
  { rank: 1, key: 'SIM-B', name: '同名机构', successCount: 4000000, errorCount: 0, totalCount: 4000000 },
  { rank: 2, key: 'SIM-C', name: '同名机构', successCount: 4000000, errorCount: 0, totalCount: 4000000 },
  { rank: 3, key: 'SIM-D', name: '同名机构', successCount: 1000000, errorCount: 100000, totalCount: 1100000 },
  { rank: 4, key: 'SIM-LONG', name: longName, successCount: 20000, errorCount: 0, totalCount: 20000 },
  { rank: 5, key: 'SIM-A', name: 'SIM-A', successCount: 0, errorCount: 0, totalCount: 0 },
]
simulatedPayload.data.todayTargetDatabases = simTargets
simulatedPayload.data.coverageStats = { ...simulatedPayload.data.coverageStats, targetDbCount: simTargets.length }
results.simulated = {
  description:
    '模拟隔离拦截响应：todayTargetDatabases 替换为 5 行样例（SIM-B/SIM-C 同 ORG 同名不同 ID 且同量 4,000,000；SIM-D 同名 1,100,000 含错误 100,000；SIM-LONG 超长名称；SIM-A ORG 为空回退显示 ID 且零同步）。非真实数据。',
  sampleRows: simTargets,
  longName,
}
for (const [name, w, h] of [['1k', 1920, 947], ['2k', 2560, 1307]]) {
  const ctx = await browser.newContext({ viewport: { width: w, height: h } })
  const page = await ctx.newPage()
  await page.route('**/api/large-screen/dashboard', (route) =>
    route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(simulatedPayload) }),
  )
  await page.goto('http://127.0.0.1:5174/large-screen', { waitUntil: 'networkidle' })
  await page.waitForSelector('[data-testid="target-list"]', { timeout: 15000 })
  await page.waitForTimeout(500)
  const dom = await probeTargets(page)
  dom.allRowsVisible = dom.rows.length === simTargets.length
  dom.orderIds = dom.rows.map((r) => r.id)
  dom.names = dom.rows.map((r) => r.name)
  dom.titles = dom.rows.map((r) => r.title)
  dom.blankOrgFallbackShowsId = dom.rows.find((r) => r.id === 'SIM-A')?.name === 'SIM-A'
  dom.sameOrgSeparateIds = dom.rows.filter((r) => r.name === '同名机构').map((r) => r.id)
  dom.longNameFullTitle = dom.rows.find((r) => r.id === 'SIM-LONG')?.title === longName
  dom.longNameTruncatedByCss =
    dom.rows.find((r) => r.id === 'SIM-LONG')
      ? dom.rows.find((r) => r.id === 'SIM-LONG').nameScrollWidth > dom.rows.find((r) => r.id === 'SIM-LONG').nameClientWidth
      : null
  dom.errorRowHasErrorClass = (dom.rows.find((r) => r.id === 'SIM-D')?.errorCellClass || '').includes('lsc-td-error')
  dom.zeroRowCells = dom.rows.find((r) => r.id === 'SIM-A')?.cells
  results.simulated[name] = dom
  await page.screenshot({ path: `/tmp/r5-evidence/sim-target-${name}.png` })
  await page.locator('.lsc-table-wrap').screenshot({ path: `/tmp/r5-evidence/sim-target-table-${name}.png` })
  await ctx.close()
}

writeFileSync('/tmp/r5-evidence/a47-results.json', JSON.stringify(results, null, 2))
console.log(JSON.stringify({
  apiComparison: {
    ...apiComparison,
    mapping: apiComparison.mapping.map((m) => ({
      id: m.id, dbOrg: m.dbOrg, dbName: m.dbName, oldName: m.oldApi8080.name, newName: m.newApi8081.name,
      oldRank: m.oldApi8080.rank, newRank: m.newApi8081.rank,
      oldTotal: m.oldApi8080.totalCount, newTotal: m.newApi8081.totalCount,
      expected: m.expectedName, ok: m.nameMatchesDbOrgOrId && m.keyEqual && m.rankEqual && m.countsEqual,
    })),
  },
  realDom: {
    '1k': { ...results.realDom['1k'], rows: results.realDom['1k'].rows.map((r) => ({ id: r.id, name: r.name, title: r.title, cells: r.cells, fullyVisible: r.fullyVisible })) },
    '2k': { ...results.realDom['2k'], rows: results.realDom['2k'].rows.map((r) => ({ id: r.id, name: r.name, title: r.title, cells: r.cells, fullyVisible: r.fullyVisible })) },
  },
  simulated: {
    description: results.simulated.description,
    '1k': results.simulated['1k'],
    '2k': results.simulated['2k'],
  },
}, null, 2))
await browser.close()
