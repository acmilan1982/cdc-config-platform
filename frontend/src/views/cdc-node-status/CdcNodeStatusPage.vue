<template>
  <div class="cdc-node-page">
    <!-- Toolbar -->
    <div class="page-toolbar">
      <div class="toolbar-left">
        <h2 class="page-title">CDC 节点状态</h2>
        <el-tag size="small" class="stat-tag summary-tag--total">客户端 {{ totalCount }}</el-tag>
        <el-tag size="small" class="stat-tag summary-tag--online">在线 {{ onlineCount }}</el-tag>
        <el-tag size="small" class="stat-tag summary-tag--offline">离线 {{ offlineCount }}</el-tag>
        <el-tag size="small" class="stat-tag summary-tag--unknown">未知 {{ unknownCount }}</el-tag>
        <span class="probe-label">探针端</span>
        <el-select
          :model-value="draftSelection"
          multiple
          collapse-tags
          class="probe-select"
          placeholder="全部"
          @change="onProbeChange"
        >
          <el-option
            v-for="opt in probeOptions"
            :key="opt.value"
            :label="opt.label"
            :value="opt.value"
          />
        </el-select>
        <el-button
          size="small"
          type="primary"
          :loading="loading"
          :disabled="loading"
          @click="onQuery"
        >
          查询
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
        <span v-if="lastRefreshedAt" class="last-refresh">最后刷新: {{ lastRefreshedAt }}</span>
        <el-button
          size="small"
          type="primary"
          :loading="loading"
          :disabled="loading"
          @click="onRefresh"
        >
          <el-icon><Refresh /></el-icon>
          刷新
        </el-button>
      </div>
    </div>

    <!-- ZK unavailable alert -->
    <el-alert
      v-if="data?.zkUnavailable"
      title="ZooKeeper 不可用"
      type="error"
      :closable="false"
      show-icon
      class="global-alert"
    />

    <!-- Partial failure alert -->
    <el-alert
      v-if="data?.partialFailure"
      :title="'部分节点读取失败: ' + (data.warnings?.join('; ') || '未知错误')"
      type="warning"
      :closable="false"
      show-icon
      class="global-alert"
    />

    <!-- Request failure with retained results -->
    <el-alert
      v-if="failureBanner"
      :title="failureBanner"
      type="error"
      :closable="false"
      show-icon
      class="global-alert"
    >
      <el-button size="small" :disabled="loading" @click="onRetry">重试</el-button>
    </el-alert>

    <!-- Loading indicator while retaining same-scope results -->
    <el-alert
      v-if="loading && data"
      title="正在加载..."
      type="info"
      :closable="false"
      show-icon
      class="global-alert"
    />

    <!-- Initial loading / cross-scope request -->
    <div v-if="!data && !errorState" class="state-box">
      <el-icon class="is-loading" :size="28"><Loading /></el-icon>
      <p>正在加载...</p>
    </div>

    <!-- Config failure -->
    <div v-else-if="errorState?.kind === 'config' && !data" class="state-box">
      <el-empty description="配置数据加载失败">
        <el-button
          type="primary"
          :loading="loading"
          :disabled="loading"
          @click="onRetry"
        >
          重试
        </el-button>
      </el-empty>
    </div>

    <!-- Request failure without retained results -->
    <div
      v-else-if="errorState?.kind === 'failure' && !data"
      class="state-box"
    >
      <el-empty :description="errorState.message">
        <el-button
          type="primary"
          :loading="loading"
          :disabled="loading"
          @click="onRetry"
        >
          重试
        </el-button>
      </el-empty>
    </div>

    <!-- Success empty -->
    <div v-else-if="data && data.clients.length === 0" class="state-box">
      <el-empty description="暂无客户端数据" />
    </div>

    <!-- Client cards grid -->
    <div v-else class="client-grid">
      <ClientCard
        v-for="client in sortedClients"
        :key="client.clientName"
        :client="client"
      />
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Refresh, Loading } from '@element-plus/icons-vue'
import ClientCard from '@/components/monitor/ClientCard.vue'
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

const route = useRoute()
const isActive = computed(() => route.path === PAGE_PATH)

const data = ref<ZooKeeperClientMonitorResponse | null>(null)
const draftSelection = ref<string[]>([ALL_OPTION])
/** 已生效范围（具体 ID；空数组代表动态全部）。 */
const appliedClientIds = ref<string[]>([])
const clientOptions = ref<string[]>([])
/** 当前展示结果对应的生效范围键；null 表示无展示结果。 */
const resultScope = ref<string | null>(null)
const loading = ref(false)
const errorState = ref<null | { kind: 'config' } | { kind: 'failure'; message: string }>(null)
const lastRefreshedAt = ref('')
const refreshInterval = ref(3600)

let timer: ReturnType<typeof setTimeout> | null = null
let abortController: AbortController | null = null
let requestSeq = 0
let alive = true

const probeOptions = computed(() => [
  { value: ALL_OPTION, label: '全部' },
  ...clientOptions.value.map((id) => ({ value: toOptionValue(id), label: id }))
])

const clients = computed<ZooKeeperClientVO[]>(() => data.value?.clients ?? [])
const totalCount = computed(() => clients.value.length)
const onlineCount = computed(() => clients.value.filter((c) => c.online === true).length)
const offlineCount = computed(() => clients.value.filter((c) => c.online === false).length)
const unknownCount = computed(
  () => clients.value.filter((c) => c.online !== true && c.online !== false).length
)

const sortedClients = computed<ZooKeeperClientVO[]>(() =>
  [...clients.value].sort((a, b) => a.clientName.localeCompare(b.clientName))
)

const failureBanner = computed(() => {
  if (errorState.value?.kind === 'failure' && data.value) {
    return `${errorState.value.message}，当前结果未更新`
  }
  return ''
})

function clearTimer(): void {
  if (timer !== null) {
    clearTimeout(timer)
    timer = null
  }
}

function scheduleTimer(): void {
  clearTimer()
  if (!alive || !isActive.value || loading.value) return
  timer = setTimeout(() => {
    timer = null
    if (!alive || !isActive.value || loading.value) return
    void runRequest([...appliedClientIds.value])
  }, refreshInterval.value * 1000)
}

function onIntervalChange(): void {
  if (loading.value) return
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

function applyConfigFailure(): void {
  data.value = null
  clientOptions.value = []
  resultScope.value = null
  errorState.value = { kind: 'config' }
}

function applyFailure(message: string): void {
  errorState.value = { kind: 'failure', message }
}

async function runRequest(scopeParam: string[]): Promise<void> {
  if (!alive || loading.value) return
  clearTimer()
  const seq = ++requestSeq
  const scope = [...scopeParam]
  const targetKey = scopeKey(scope)
  const sameScope = resultScope.value !== null && resultScope.value === targetKey
  if (!sameScope) {
    // 新范围请求开始即清除不属于新范围的旧结果，避免失败时旧卡片归给新条件
    data.value = null
    resultScope.value = null
  }
  errorState.value = null
  loading.value = true
  const controller = new AbortController()
  abortController = controller
  try {
    const res = await fetchClients(scope, controller.signal)
    if (!alive || seq !== requestSeq) return
    if (res && res.code === 200 && res.data) {
      applySuccess(res.data, scope)
    } else {
      applyFailure('加载失败')
    }
  } catch (err) {
    if (!alive || seq !== requestSeq) return
    if (isConfigFailure(err)) {
      applyConfigFailure()
    } else {
      applyFailure(isTimeout(err) ? '请求超时' : '加载失败')
    }
  } finally {
    if (alive && seq === requestSeq) {
      loading.value = false
      if (abortController === controller) abortController = null
      scheduleTimer()
    }
  }
}

function onQuery(): void {
  if (loading.value) return
  const scope = concreteIds(draftSelection.value)
  appliedClientIds.value = [...scope]
  void runRequest(scope)
}

function onRefresh(): void {
  if (loading.value) return
  void runRequest([...appliedClientIds.value])
}

function onRetry(): void {
  if (loading.value) return
  void runRequest([...appliedClientIds.value])
}

watch(isActive, (active) => {
  if (!alive) return
  if (active) {
    if (!loading.value) scheduleTimer()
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
  void runRequest([])
})

onUnmounted(() => {
  alive = false
  clearTimer()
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

.probe-label {
  font-size: 13px;
  color: var(--zk-muted);
  white-space: nowrap;
}

.probe-select {
  width: 220px;
}

.toolbar-right {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.refresh-label {
  font-size: 13px;
  color: var(--zk-muted);
}

.last-refresh {
  font-size: 12px;
  color: #94A3B8;
}

.global-alert {
  margin-bottom: 12px;
}

/* Refresh button: sky blue glass */
.cdc-node-page :deep(.el-button--primary) {
  --el-button-bg-color: transparent;
  --el-button-border-color: transparent;
  --el-button-hover-bg-color: transparent;
  --el-button-hover-border-color: transparent;

  background: linear-gradient(135deg, rgba(56, 189, 248, 0.95), rgba(37, 99, 235, 0.92));
  border: none;
  border-radius: 11px;
  box-shadow: 0 6px 16px rgba(37, 99, 235, 0.18);
  color: #fff;
  font-weight: 500;
  transition: all 0.2s ease;
}
.cdc-node-page :deep(.el-button--primary:hover) {
  background: linear-gradient(135deg, rgba(14, 165, 233, 1), rgba(29, 78, 216, 1));
  box-shadow: 0 8px 20px rgba(37, 99, 235, 0.26);
}
.cdc-node-page :deep(.el-button--primary:active) {
  transform: scale(0.97);
}
.cdc-node-page :deep(.el-button--primary.is-loading),
.cdc-node-page :deep(.el-button--primary.is-disabled) {
  background: linear-gradient(135deg, rgba(56, 189, 248, 0.60), rgba(37, 99, 235, 0.55));
  box-shadow: none;
}

/* Select dropdown */
.cdc-node-page :deep(.el-select .el-input__wrapper) {
  border-color: rgba(226, 232, 240, 0.65);
  border-radius: 8px;
  background: rgba(255, 255, 255, 0.72);
}
.cdc-node-page :deep(.el-select .el-input.is-focus .el-input__wrapper) {
  border-color: #38BDF8;
  box-shadow: 0 0 0 1px rgba(56, 189, 248, 0.35) inset;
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
