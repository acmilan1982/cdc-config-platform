<template>
  <div ref="pageRef" class="cdc-node-page">
    <PageErrorState
      v-if="errorState"
      :title="errorState.title"
      :description="errorState.description"
      :suggestion="errorState.suggestion"
      :loading="reloadLoading"
      button-text="重新加载"
      @retry="onReload"
    />

    <template v-else>
      <!-- Toolbar -->
      <div class="page-toolbar">
        <div class="toolbar-left">
          <h2 class="page-title">CDC 节点状态</h2>
          <el-tag size="small" class="stat-tag summary-tag--total">客户端 {{ totalCount }}</el-tag>
          <el-tag size="small" class="stat-tag summary-tag--online">在线 {{ onlineCount }}</el-tag>
          <el-tag size="small" class="stat-tag summary-tag--offline">离线 {{ offlineCount }}</el-tag>
          <el-tooltip
            placement="bottom"
            :show-after="300"
            :disabled="unknownReasons.length === 0"
          >
            <template #content>
              <div
                v-for="(reason, idx) in unknownReasons"
                :key="idx"
                class="unknown-reason-line"
              >
                {{ reason }}
              </div>
            </template>
            <el-tag size="small" class="stat-tag summary-tag--unknown">
              未知 {{ unknownCount }}
            </el-tag>
          </el-tooltip>
          <span class="probe-label">探针端</span>
          <el-select
            :model-value="draftSelection"
            multiple
            collapse-tags
            class="probe-select"
            popper-class="zk-probe-popper"
            placeholder="全部"
            @change="onProbeChange"
          >
            <template #label="{ label }">
              <span class="zk-tag-label" :title="label">{{ label }}</span>
            </template>
            <el-option
              v-for="opt in probeOptions"
              :key="opt.value"
              :label="opt.label"
              :value="opt.value"
            >
              <span class="zk-option-label" :title="opt.label">{{ opt.label }}</span>
            </el-option>
          </el-select>
          <el-button
            type="primary"
            class="zk-query-btn"
            :aria-busy="queryLoading ? 'true' : undefined"
            :aria-disabled="loading ? 'true' : undefined"
            :disabled="loading"
            @click="onQuery"
          >
            <span
              class="ql-btn-spinner"
              :class="{ 'is-visible': queryLoading }"
              aria-hidden="true"
            ></span>
            <span class="ql-action-label">查询</span>
          </el-button>
        </div>
        <div class="toolbar-right">
          <span class="refresh-label">自动刷新:</span>
          <el-select
            v-model="refreshInterval"
            size="small"
            style="width: 100px"
            @change="onIntervalChange"
          >
            <el-option :value="60" label="1 分钟" />
            <el-option :value="1800" label="30 分钟" />
            <el-option :value="3600" label="60 分钟" />
          </el-select>
          <span class="last-refresh">
            <span class="last-refresh-prefix">最后刷新: </span>
            <span class="last-refresh-value">
              <span class="last-refresh-reserve" aria-hidden="true">2026-12-29 10:00:00</span>
              <span class="last-refresh-actual">{{ lastRefreshedAt }}</span>
            </span>
          </span>
          <el-button
            class="zk-refresh-btn"
            :aria-busy="refreshLoading ? 'true' : undefined"
            :aria-disabled="loading ? 'true' : undefined"
            :disabled="loading"
            @click="onRefresh"
          >
            <span
              class="ql-btn-spinner"
              :class="{ 'is-visible': refreshLoading }"
              aria-hidden="true"
            ></span>
            <span class="ql-action-label">刷新</span>
          </el-button>
        </div>
      </div>

      <div ref="resultAreaRef" class="result-area" :style="resultAreaStyle">
        <!-- Initial loading / cross-scope request / reload after error -->
        <div v-if="!data" class="state-box">
          <el-icon class="is-loading" :size="28"><Loading /></el-icon>
          <p>正在加载...</p>
        </div>

        <!-- Success empty -->
        <div v-else-if="clients.length === 0" class="state-box">
          <el-empty description="暂无客户端数据" />
        </div>

        <!-- Client cards grid -->
        <div v-else class="client-grid">
          <ClientCard
            v-for="client in sortedClients"
            :key="client.clientName"
            :ref="(el) => setCardRef(client.clientName, el)"
            :client="client"
          />
        </div>
      </div>
    </template>
  </div>
</template>

<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref, shallowRef, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Loading } from '@element-plus/icons-vue'
import ClientCard from '@/components/monitor/ClientCard.vue'
import PageErrorState from '@/components/common/PageErrorState.vue'
import { fetchClients } from '@/api/monitor'
import type { ZooKeeperClientMonitorResponse, ZooKeeperClientVO } from '@/types/monitor'
import {
  ALL_OPTION,
  concreteIds,
  normalizeProbeSelection,
  reconcileAfterSuccess,
  scopeKey,
  toOptionValue
} from './selection'

const PAGE_PATH = '/monitor/cdc-node'

type RequestSource = 'initial' | 'query' | 'refresh' | 'reload' | 'auto' | null

type ErrorKind = 'config' | 'connection' | 'timeout' | 'zk' | 'failure'

interface PageErrorContent {
  title: string
  description: string
  suggestion?: string
}

const ERROR_CONTENT: Record<ErrorKind, PageErrorContent> = {
  config: {
    title: '配置数据加载失败',
    description: '无法读取监控配置数据，请稍后重新加载。',
    suggestion: '如持续失败，请联系管理员检查配置数据库连接。'
  },
  connection: {
    title: '服务器连接失败',
    description: '无法连接后端服务，请检查服务状态后重新加载。'
  },
  timeout: {
    title: '请求超时',
    description: '页面请求超时，请稍后重新加载。'
  },
  zk: {
    title: 'ZooKeeper 连接失败',
    description: 'ZooKeeper 整体不可用，当前无法展示节点状态。'
  },
  failure: {
    title: '加载失败',
    description: '页面请求失败，请稍后重新加载。'
  }
}

interface CardOverlayHandle {
  closeOverlays: () => void
}

const route = useRoute()
const isActive = computed(() => route.path === PAGE_PATH)

const pageRef = ref<HTMLElement | null>(null)
const data = ref<ZooKeeperClientMonitorResponse | null>(null)
const draftSelection = ref<string[]>([ALL_OPTION])
/** 已生效范围（具体 ID；空数组代表动态全部）。 */
const appliedClientIds = ref<string[]>([])
const clientOptions = ref<string[]>([])
// 使用 shallowRef 保持原始对象，避免响应式代理拦截 hasOwnProperty 等 ID 键名
const clientDescriptions = shallowRef<Record<string, string | null>>({})
/** 当前展示结果对应的生效范围键；null 表示无展示结果。 */
const resultScope = ref<string | null>(null)
const loading = ref(false)
const requestSource = ref<RequestSource>(null)
const errorState = ref<PageErrorContent | null>(null)
const lastRefreshedAt = ref('')
const refreshInterval = ref(3600)
const resultAreaRef = ref<HTMLElement | null>(null)
const reservedResultHeight = ref(0)

const cardRefs = new Map<string, CardOverlayHandle>()

let timer: ReturnType<typeof setTimeout> | null = null
let abortController: AbortController | null = null
let requestSeq = 0
let alive = true

const queryLoading = computed(() => loading.value && requestSource.value === 'query')
const refreshLoading = computed(() => loading.value && requestSource.value === 'refresh')
const reloadLoading = computed(() => loading.value && requestSource.value === 'reload')

const resultAreaStyle = computed(() =>
  reservedResultHeight.value > 0 ? { minHeight: `${reservedResultHeight.value}px` } : undefined
)

function clientLabel(id: string): string {
  const descriptions = clientDescriptions.value
  if (!Object.prototype.hasOwnProperty.call(descriptions, id)) return id
  const raw = descriptions[id]
  const desc = typeof raw === 'string' ? raw.trim() : ''
  return desc.length > 0 ? `${id}（${desc}）` : id
}

const probeOptions = computed(() => [
  { value: ALL_OPTION, label: '全部' },
  ...clientOptions.value.map((id) => ({ value: toOptionValue(id), label: clientLabel(id) }))
])

const clients = computed<ZooKeeperClientVO[]>(() => data.value?.clients ?? [])
const totalCount = computed(() => clients.value.length)
const onlineCount = computed(() => clients.value.filter((c) => c.online === true).length)
const offlineCount = computed(() => clients.value.filter((c) => c.online === false).length)
const unknownCount = computed(
  () => clients.value.filter((c) => c.online !== true && c.online !== false).length
)

const unknownReasons = computed<string[]>(() => {
  const result: string[] = []
  for (const client of clients.value) {
    if (client.online === true || client.online === false) continue
    const aggregate = `客户端 ${client.clientName} 存在读取异常`
    const reasons = (Array.isArray(client.warnings) ? client.warnings : [])
      .filter(
        (warning): warning is string =>
          typeof warning === 'string' && warning.trim().length > 0 && warning.trim() !== aggregate
      )
      .map((warning) => warning.trim())
    result.push(`${client.clientName}：${reasons.length > 0 ? reasons.join('；') : '状态未知'}`)
  }
  return result
})

const sortedClients = computed<ZooKeeperClientVO[]>(() =>
  [...clients.value].sort((a, b) => a.clientName.localeCompare(b.clientName))
)

function setCardRef(name: string, el: unknown): void {
  if (el && typeof (el as { closeOverlays?: unknown }).closeOverlays === 'function') {
    cardRefs.set(name, el as CardOverlayHandle)
  } else {
    cardRefs.delete(name)
  }
}

function closeAllCardOverlays(): void {
  for (const card of cardRefs.values()) {
    try {
      card.closeOverlays()
    } catch {
      // 卡片实例可能已卸载
    }
  }
}

function normalizeDescriptions(raw: unknown): Record<string, string | null> {
  const result: Record<string, string | null> = {}
  if (!raw || typeof raw !== 'object') return result
  const source = raw as Record<string, unknown>
  for (const key of Object.keys(source)) {
    const value = source[key]
    const normalized = typeof value === 'string' ? value : null
    Object.defineProperty(result, key, {
      value: normalized,
      enumerable: true,
      writable: true,
      configurable: true
    })
  }
  return result
}

function clearTimer(): void {
  if (timer !== null) {
    clearTimeout(timer)
    timer = null
  }
}

function scheduleTimer(): void {
  clearTimer()
  if (!alive || !isActive.value || loading.value || errorState.value !== null) return
  timer = setTimeout(() => {
    timer = null
    if (!alive || !isActive.value || loading.value || errorState.value !== null) return
    void runRequest([...appliedClientIds.value], 'auto')
  }, refreshInterval.value * 1000)
}

function onIntervalChange(): void {
  if (loading.value || errorState.value !== null) return
  scheduleTimer()
}

function onProbeChange(next: string[]): void {
  draftSelection.value = normalizeProbeSelection(draftSelection.value, next)
}

function isConfigFailure(err: unknown): boolean {
  const e = err as
    | { response?: { status?: number; data?: { code?: number } } }
    | null
    | undefined
  return e?.response?.status === 503 && e?.response?.data?.code === 50301
}

function isTimeout(err: unknown): boolean {
  const e = err as { code?: string; message?: string } | null | undefined
  if (!e) return false
  return (
    e.code === 'ECONNABORTED' ||
    e.code === 'ETIMEDOUT' ||
    /timeout/i.test(e.message ?? '')
  )
}

function isConnectionFailure(err: unknown): boolean {
  const e = err as
    | { isAxiosError?: boolean; response?: unknown; code?: string }
    | null
    | undefined
  if (!e || e.response) return false
  if (e.code === 'ERR_NETWORK' || e.code === 'ECONNREFUSED' || e.code === 'ENOTFOUND') {
    return true
  }
  return e.isAxiosError === true && !isTimeout(err)
}

function scrollPageToTop(): void {
  const area = pageRef.value?.closest('.content-area') as HTMLElement | null
  if (area) area.scrollTop = 0
}

function applySuccess(
  response: ZooKeeperClientMonitorResponse,
  requestScope: string[]
): void {
  const sortedOptions = Array.from(
    new Set((response.clientOptions ?? []).filter((id) => typeof id === 'string'))
  ).sort()
  const reconciled = reconcileAfterSuccess({
    requestScope,
    draft: draftSelection.value,
    appliedClientIds: [...(response.appliedClientIds ?? [])],
    clientOptions: sortedOptions
  })
  clientOptions.value = sortedOptions
  clientDescriptions.value = normalizeDescriptions(response.clientDescriptions)
  appliedClientIds.value = reconciled.applied
  draftSelection.value = reconciled.draft
  data.value = response
  errorState.value = null
  lastRefreshedAt.value = response.refreshedAt || formatNow()
  resultScope.value = scopeKey(reconciled.applied)
  if (response.selectionReset) {
    ElMessage.warning('所选探针端已失效，已切换为全部')
  }
}

function enterError(kind: ErrorKind): void {
  clearTimer()
  requestSeq += 1
  if (abortController) {
    abortController.abort()
    abortController = null
  }
  closeAllCardOverlays()
  loading.value = false
  requestSource.value = null
  data.value = null
  clientOptions.value = []
  clientDescriptions.value = {}
  draftSelection.value = [ALL_OPTION]
  appliedClientIds.value = []
  resultScope.value = null
  lastRefreshedAt.value = ''
  refreshInterval.value = 3600
  reservedResultHeight.value = 0
  errorState.value = ERROR_CONTENT[kind]
  scrollPageToTop()
}

async function runRequest(scopeParam: string[], source: RequestSource): Promise<void> {
  if (!alive || loading.value) return
  clearTimer()
  const seq = ++requestSeq
  const scope = [...scopeParam]
  const reloading = source === 'reload'
  if (!reloading) {
    const targetKey = scopeKey(scope)
    const sameScope = resultScope.value !== null && resultScope.value === targetKey
    if (!sameScope) {
      const previousHeight =
        data.value !== null ? (resultAreaRef.value?.getBoundingClientRect().height ?? 0) : 0
      reservedResultHeight.value = previousHeight > 0 ? previousHeight : 0
      // 新范围请求开始即清除不属于新范围的旧结果，避免失败时旧卡片归给新条件
      data.value = null
      resultScope.value = null
    }
  } else {
    reservedResultHeight.value = 0
  }
  requestSource.value = source
  loading.value = true
  const controller = new AbortController()
  abortController = controller
  try {
    const res = await fetchClients(scope, controller.signal)
    if (!alive || seq !== requestSeq) return
    if (res && res.code === 200 && res.data) {
      if (res.data.zkUnavailable) {
        enterError('zk')
        return
      }
      if (reloading) {
        draftSelection.value = [ALL_OPTION]
        appliedClientIds.value = []
        refreshInterval.value = 3600
      }
      applySuccess(res.data, scope)
      if (reloading) {
        await nextTick()
        scrollPageToTop()
      }
    } else {
      enterError('failure')
    }
  } catch (err) {
    if (!alive || seq !== requestSeq) return
    if (isConfigFailure(err)) {
      enterError('config')
    } else if (isTimeout(err)) {
      enterError('timeout')
    } else if (isConnectionFailure(err)) {
      enterError('connection')
    } else {
      enterError('failure')
    }
  } finally {
    if (alive && seq === requestSeq) {
      loading.value = false
      requestSource.value = null
      reservedResultHeight.value = 0
      if (abortController === controller) abortController = null
      if (errorState.value === null) scheduleTimer()
    }
  }
}

function onQuery(): void {
  if (loading.value) return
  const scope = concreteIds(draftSelection.value)
  appliedClientIds.value = [...scope]
  void runRequest(scope, 'query')
}

function onRefresh(): void {
  if (loading.value) return
  void runRequest([...appliedClientIds.value], 'refresh')
}

function onReload(): void {
  if (loading.value || errorState.value === null) return
  void runRequest([], 'reload')
}

watch(isActive, (active) => {
  if (!alive) return
  closeAllCardOverlays()
  if (active) {
    if (!loading.value && errorState.value === null) scheduleTimer()
  } else {
    clearTimer()
  }
})

function formatNow(): string {
  const d = new Date()
  const pad = (n: number) => n.toString().padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(d.getSeconds())}`
}

onMounted(() => {
  alive = true
  void runRequest([], 'initial')
})

onUnmounted(() => {
  alive = false
  clearTimer()
  closeAllCardOverlays()
  if (abortController) {
    abortController.abort()
    abortController = null
  }
})
</script>

<style scoped>
.cdc-node-page {
  --zk-text: #0F172A;
  --zk-muted: #64748B;

  font-family:
    Inter,
    Roboto,
    "PingFang SC",
    "Microsoft YaHei",
    system-ui,
    -apple-system,
    BlinkMacSystemFont,
    "Segoe UI",
    sans-serif;

  min-height: 100%;
  padding: 16px;

  background:
    radial-gradient(circle at 12% 18%, rgba(99, 102, 241, 0.08), transparent 28%),
    radial-gradient(circle at 88% 12%, rgba(56, 189, 248, 0.10), transparent 30%),
    linear-gradient(135deg, #F8FAFC 0%, #F1F5F9 55%, #EEF2FF 100%);

  /* Page-level glass wrapper */
  border-radius: 16px;
  background-color: rgba(255, 255, 255, 0.94); /* fallback */
}

@supports (backdrop-filter: blur(10px)) {
  .cdc-node-page {
    background-color: transparent;
  }
}

.page-toolbar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
  margin-bottom: 20px;
  padding: 14px 20px;
  border-radius: 16px;
  background: rgba(255, 255, 255, 0.72);
  backdrop-filter: blur(10px);
  -webkit-backdrop-filter: blur(10px);
  border: 1px solid rgba(255, 255, 255, 0.70);
  box-shadow: 0 8px 28px rgba(15, 23, 42, 0.06);
}

@supports not (backdrop-filter: blur(10px)) {
  .page-toolbar {
    background: rgba(255, 255, 255, 0.94);
    border: 1px solid rgba(226, 232, 240, 0.65);
  }
}

.toolbar-left {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}

.page-title {
  margin: 0;
  font-size: 18px;
  font-weight: 600;
  color: var(--zk-text);
  white-space: nowrap;
}

/* Stat tags: glass pill/capsule style */
.stat-tag {
  font-size: 12px;
  padding: 2px 8px;
  border-radius: 999px;
  backdrop-filter: blur(6px);
  -webkit-backdrop-filter: blur(6px);
}
.summary-tag--total {
  background: rgba(243, 244, 246, 0.72);
  border: 1px solid rgba(209, 213, 219, 0.45);
  color: #4B5563;
}
.summary-tag--online {
  background: rgba(236, 253, 245, 0.72);
  border: 1px solid rgba(167, 243, 208, 0.45);
  color: #059669;
}
.summary-tag--offline {
  background: rgba(254, 242, 242, 0.72);
  border: 1px solid rgba(254, 202, 202, 0.45);
  color: #DC2626;
}
.summary-tag--unknown {
  background: rgba(255, 247, 237, 0.80);
  border: 1px solid rgba(253, 186, 116, 0.55);
  color: #D97706;
}

/* Toolbar field labels (UI-06): 14px / 600 / #3F3F46 */
.probe-label,
.refresh-label {
  font-size: 14px;
  font-weight: 600;
  color: #3f3f46;
  white-space: nowrap;
}

.probe-select {
  width: 240px;
  min-width: 240px;
  max-width: 240px;
  flex: 0 0 240px;
}

.toolbar-right {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

/* Last refresh time: fixed-width value slot so first arrival does not shift layout */
.last-refresh {
  display: inline-flex;
  align-items: baseline;
  font-size: 12px;
  color: #94A3B8;
  white-space: nowrap;
}
.last-refresh-value {
  position: relative;
  display: inline-block;
  white-space: nowrap;
}
.last-refresh-reserve {
  visibility: hidden;
  font-variant-numeric: tabular-nums;
}
.last-refresh-actual {
  position: absolute;
  left: 0;
  top: 0;
  white-space: nowrap;
  font-variant-numeric: tabular-nums;
}

/* Query button: reference page dark action button */
.zk-query-btn {
  --el-button-bg-color: #09090b;
  --el-button-border-color: #09090b;
  --el-button-text-color: #ffffff;
  --el-button-hover-bg-color: #27272a;
  --el-button-hover-border-color: #27272a;
  --el-button-hover-text-color: #ffffff;
  --el-button-active-bg-color: #27272a;
  --el-button-active-border-color: #27272a;
  --el-button-active-text-color: #ffffff;
  --el-button-disabled-bg-color: #09090b;
  --el-button-disabled-border-color: #09090b;
  --el-button-disabled-text-color: #ffffff;
  --ql-btn-spinner-inset: 2px;
  position: relative;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 62px;
  min-width: 62px;
  max-width: 62px;
  flex-basis: 62px;
  flex-grow: 0;
  flex-shrink: 0;
  height: 30px;
  box-sizing: border-box;
  padding: 0;
  margin: 0;
  background: #09090b;
  border: 1px solid #09090b;
  border-radius: 6px;
  color: #ffffff;
  font-size: 14px;
  font-weight: 500;
  box-shadow: none;
  transform: none;
}
.zk-query-btn:hover,
.zk-query-btn:focus {
  background: #27272a;
  border-color: #27272a;
  color: #ffffff;
  box-shadow: none;
  transform: none;
}
.zk-query-btn:active {
  background: #27272a;
  border-color: #27272a;
  color: #ffffff;
  box-shadow: none;
  transform: none;
}
.zk-query-btn.is-disabled,
.zk-query-btn.is-disabled:hover,
.zk-query-btn.is-disabled:focus,
.zk-query-btn.is-disabled:active {
  background: #09090b;
  border-color: #09090b;
  color: #ffffff;
}

/* Refresh button: reference page white action button */
.zk-refresh-btn {
  --el-button-bg-color: #ffffff;
  --el-button-border-color: #e4e4e7;
  --el-button-text-color: #3f3f46;
  --el-button-hover-bg-color: #f4f4f5;
  --el-button-hover-border-color: #e4e4e7;
  --el-button-hover-text-color: #3f3f46;
  --el-button-active-bg-color: #f4f4f5;
  --el-button-active-border-color: #e4e4e7;
  --el-button-active-text-color: #3f3f46;
  --el-button-disabled-bg-color: #ffffff;
  --el-button-disabled-border-color: #e4e4e7;
  --el-button-disabled-text-color: #3f3f46;
  --ql-btn-spinner-inset: 3px;
  position: relative;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 62px;
  min-width: 62px;
  max-width: 62px;
  flex-basis: 62px;
  flex-grow: 0;
  flex-shrink: 0;
  height: 30px;
  box-sizing: border-box;
  padding: 0;
  margin: 0;
  background: #ffffff;
  border: 1px solid #e4e4e7;
  border-radius: 6px;
  color: #3f3f46;
  font-size: 14px;
  font-weight: 500;
  box-shadow: none;
  transform: none;
}
.zk-refresh-btn:hover,
.zk-refresh-btn:focus {
  background: #f4f4f5;
  border-color: #e4e4e7;
  color: #3f3f46;
  box-shadow: none;
  transform: none;
}
.zk-refresh-btn:active {
  background: #f4f4f5;
  border-color: #e4e4e7;
  color: #3f3f46;
  box-shadow: none;
  transform: none;
}
.zk-refresh-btn.is-disabled,
.zk-refresh-btn.is-disabled:hover,
.zk-refresh-btn.is-disabled:focus,
.zk-refresh-btn.is-disabled:active {
  background: #ffffff;
  border-color: #e4e4e7;
  color: #3f3f46;
}

.zk-query-btn:focus-visible,
.zk-refresh-btn:focus-visible {
  outline: 2px solid rgba(37, 99, 235, 0.5);
  outline-offset: 1px;
}

/* Select wrapper keeps original glass look */
.cdc-node-page :deep(.el-select .el-input__wrapper) {
  border-color: rgba(226, 232, 240, 0.65);
  border-radius: 8px;
  background: rgba(255, 255, 255, 0.72);
}
.cdc-node-page :deep(.el-select .el-input.is-focus .el-input__wrapper) {
  border-color: #38BDF8;
  box-shadow: 0 0 0 1px rgba(56, 189, 248, 0.35) inset;
}

/* Probe select: collapse-tags + ellipsis for long ID（描述） labels */
.probe-select :deep(.el-select__selection) {
  min-width: 0;
}
.probe-select :deep(.el-select__selected-item) {
  max-width: 100%;
  overflow: hidden;
}
.probe-select :deep(.el-select__selected-item .el-tag) {
  max-width: 100%;
  overflow: hidden;
}
.probe-select :deep(.el-select__tags-text) {
  display: inline-block;
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.zk-tag-label {
  display: inline-block;
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.result-area {
  min-width: 0;
}

.client-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 16px;
}

@media (max-width: 1500px) {
  .client-grid {
    grid-template-columns: 1fr;
  }
}

.state-box {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 60px 0;
  color: var(--zk-muted);
}
</style>

<!-- Probe dropdown popper (teleported to body): fixed max width + single-line ellipsis -->
<style>
.el-popper.zk-probe-popper {
  width: min(360px, calc(100vw - 16px));
  min-width: min(360px, calc(100vw - 16px));
  max-width: min(360px, calc(100vw - 16px));
}
.zk-probe-popper .el-select-dropdown__item {
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.zk-probe-popper .zk-option-label {
  display: block;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.el-select-dropdown.zk-probe-popper {
  border: none;
  border-radius: 8px;
  box-shadow: 0 6px 20px rgba(9, 9, 11, 0.12);
}
</style>

<style scoped src="../../components/query-list/query-list-spinner.css"></style>
