<template>
  <el-card
    class="client-card"
    :class="{ offline: statusKey === 'offline', unknown: statusKey === 'unknown' }"
    shadow="never"
  >
    <!-- Left color bar + card header -->
    <div class="card-header">
      <span class="online-dot" :class="statusKey"></span>
      <el-tooltip
        v-if="statusKey === 'unknown'"
        placement="top"
        :show-after="300"
        :content="unknownReason"
        popper-class="zk-reason-tooltip"
      >
        <span class="online-text online-text--unknown">{{ statusText }}</span>
      </el-tooltip>
      <span v-else class="online-text">{{ statusText }}</span>
      <span class="client-name">{{ client.clientName }}</span>
      <el-tooltip :content="client.clientPath" placement="top" :show-after="500">
        <el-icon class="path-icon"><InfoFilled /></el-icon>
      </el-tooltip>
    </div>

    <!-- Info: fixed three-row layout -->
    <el-descriptions :column="2" size="small" border class="client-descriptions">
      <el-descriptions-item label="IP">
        {{ displayValue(client.ip) }}
      </el-descriptions-item>
      <el-descriptions-item label="PID">
        {{ displayValue(client.pid) }}
      </el-descriptions-item>
      <el-descriptions-item label="状态码">
        {{ displayValue(client.statusCode) }}
      </el-descriptions-item>
      <el-descriptions-item label="状态">
        {{ displayValue(client.statusMessage) }}
      </el-descriptions-item>
      <el-descriptions-item label="启动时间">
        {{ displayValue(client.startTime) }}
      </el-descriptions-item>
      <el-descriptions-item label="更新时间">
        {{ displayValue(client.updateTime) }}
      </el-descriptions-item>
    </el-descriptions>

    <!-- detailInfo section -->
    <div class="detail-section">
      <div class="detail-header">
        <span class="detail-title">详细信息</span>
      </div>
      <el-popover
        ref="detailPopoverRef"
        placement="bottom"
        :width="700"
        trigger="hover"
        :disabled="!hasDetailInfo"
        :show-after="300"
      >
        <template #reference>
          <div
            class="detail-content"
            :class="{
              empty: !hasDetailInfo,
              'terminal-text--error': statusKey === 'offline' && hasDetailInfo,
              'terminal-text--normal': statusKey !== 'offline' && hasDetailInfo
            }"
          >
            {{ hasDetailInfo ? client.detailInfo : '(无详细信息)' }}
          </div>
        </template>
        <div
          class="detail-popover-content"
          :class="{
            'terminal-text--error': statusKey === 'offline',
            'terminal-text--normal': statusKey !== 'offline'
          }"
        >
          {{ client.detailInfo }}
        </div>
      </el-popover>
    </div>

    <!-- Jobs table -->
    <div class="jobs-section">
      <div class="jobs-title">采集任务 ({{ client.jobs.length }})</div>
      <div class="jobs-table-wrap" :class="{ scrollable: client.jobs.length > 8 }">
        <el-table
          :data="sortedJobs"
          size="small"
          stripe
          style="width: 100%"
          :empty-text="'(无采集任务)'"
        >
          <el-table-column label="任务名称" min-width="90">
            <template #default="{ row }">
              <span class="job-name-cell">
                <el-tooltip
                  placement="top"
                  :show-after="500"
                  :disabled="!jobDisplayName(row)"
                  :content="jobDisplayName(row)"
                >
                  <span
                    class="job-name-text"
                    :class="{ 'job-name-text--empty': !jobDisplayName(row) }"
                  >{{ jobDisplayName(row) || '--' }}</span>
                </el-tooltip>
                <el-tooltip placement="top" :show-after="500">
                  <template #content>
                    <div>任务标识：{{ row.jobName }}</div>
                    <div>节点路径：{{ row.jobPath }}</div>
                    <div v-if="row.statusCode">状态码：{{ row.statusCode }}</div>
                  </template>
                  <el-icon class="path-icon-small"><InfoFilled /></el-icon>
                </el-tooltip>
              </span>
            </template>
          </el-table-column>
          <el-table-column label="状态描述" min-width="55" class-name="status-col">
            <template #default="{ row }">
              <el-tooltip
                placement="top"
                :show-after="500"
                :disabled="!jobStatusInfo(row).tooltip"
                :content="jobStatusInfo(row).tooltip"
                popper-class="zk-reason-tooltip"
              >
                <span
                  class="status-text"
                  :class="{ 'status-text--error': jobStatusInfo(row).failed }"
                >{{ jobStatusInfo(row).text }}</span>
              </el-tooltip>
            </template>
          </el-table-column>
          <el-table-column label="SCN" min-width="80" align="right">
            <template #default="{ row }">
              <el-tooltip
                v-if="hasValidScn(row)"
                placement="top"
                :show-after="500"
                :content="row.scn"
              >
                <span class="scn-value">{{ row.scn }}</span>
              </el-tooltip>
              <span v-else class="scn-value scn-value--empty">--</span>
            </template>
          </el-table-column>
          <el-table-column label="SCN 更新时间" width="160">
            <template #default="{ row }">
              <template v-if="hasValidScnTime(row)">
                <el-tooltip v-if="isScnStale(row)" placement="top" :show-after="500">
                  <template #content>
                    <div>SCN长时间未更新</div>
                    <div>告警阈值：{{ row.scnStaleThresholdHours }}小时</div>
                    <div>最后更新时间：{{ row.scnUpdateTime }}</div>
                    <div>已持续：{{ formatDuration(row.scnStaleDurationSeconds) }}</div>
                  </template>
                  <span class="scn-time-value scn-time-stale">{{ row.scnUpdateTime }}</span>
                </el-tooltip>
                <span v-else class="scn-time-value">{{ row.scnUpdateTime }}</span>
              </template>
              <span v-else class="scn-time-value scn-time-value--empty">--</span>
            </template>
          </el-table-column>
          <el-table-column label="订阅表最近修改时间" width="170">
            <template #default="{ row }">
              <el-popover
                v-if="row.sourceModification"
                :ref="smPopoverRefFor(row.jobName)"
                placement="top"
                width="auto"
                trigger="hover"
                :show-after="300"
                :enterable="true"
                popper-class="sm-popover"
              >
                <template #reference>
                  <span
                    class="sm-cell"
                    :class="`sm-text--${smDisplay(row).variant}`"
                  >{{ smDisplay(row).text }}</span>
                </template>
                <template #default="{ hide }">
                  <div class="sm-popover-content">
                    <template
                      v-if="
                        row.sourceModification.status === 'PENDING' ||
                        row.sourceModification.status === 'NO_SUBSCRIPTION'
                      "
                    >
                      <div class="sm-popover-line">无查询时间</div>
                    </template>
                    <template v-else-if="row.sourceModification.status === 'SUCCESS'">
                      <div class="sm-popover-line">
                        源库查询完成时间：{{ row.sourceModification.queryEndedAt || '—' }}
                      </div>
                    </template>
                    <template v-else-if="row.sourceModification.status === 'PARSE_FAILED'">
                      <div class="sm-popover-line">
                        失败时间：{{ row.sourceModification.failedAt || '—' }}
                      </div>
                      <div class="sm-popover-line">
                        共 {{ (row.sourceModification.errors || []).length }} 项订阅配置错误
                      </div>
                      <div class="sm-popover-line">
                        <button
                          type="button"
                          class="sm-detail-link"
                          @click="openDetail(row, hide)"
                        >
                          查看详情
                        </button>
                      </div>
                    </template>
                    <template v-else-if="row.sourceModification.status === 'FAILED'">
                      <div class="sm-popover-line">
                        {{ failedTimeLabel(row.sourceModification) }}：{{
                          failedTimeValue(row.sourceModification)
                        }}
                      </div>
                      <div
                        v-if="failedSummary(row.sourceModification)"
                        class="sm-popover-line"
                      >
                        {{ failedSummary(row.sourceModification) }}
                      </div>
                      <div class="sm-popover-line">
                        <button
                          type="button"
                          class="sm-detail-link"
                          @click="openDetail(row, hide)"
                        >
                          查看详情
                        </button>
                      </div>
                    </template>
                  </div>
                </template>
              </el-popover>
              <span v-else class="sm-cell sm-text--muted">—</span>
            </template>
          </el-table-column>
        </el-table>
      </div>
    </div>
  </el-card>

  <SourceModificationDetailDialog
    v-model="detailVisible"
    :snapshot="detailSnapshot"
    @closed="detailSnapshot = null"
  />
</template>

<script setup lang="ts">
import { computed, ref } from 'vue'
import { InfoFilled } from '@element-plus/icons-vue'
import SourceModificationDetailDialog from './SourceModificationDetailDialog.vue'
import type {
  SourceModificationDetailSnapshot,
  SourceModificationVO,
  ZooKeeperClientVO,
  ZooKeeperJobVO
} from '@/types/monitor'

const props = defineProps<{
  client: ZooKeeperClientVO
}>()

const STATUS_NOT_RUNNING = '未运行'
const STATUS_GET_FAILED = '状态获取失败'

interface OverlayHandle {
  hide?: () => void
}

const detailVisible = ref(false)
const detailSnapshot = ref<SourceModificationDetailSnapshot | null>(null)
const detailPopoverRef = ref<OverlayHandle | null>(null)
const smPopoverRefs = new Map<string, OverlayHandle>()

const statusKey = computed<'online' | 'offline' | 'unknown'>(() => {
  if (props.client.online === true) return 'online'
  if (props.client.online === false) return 'offline'
  return 'unknown'
})

const statusText = computed(() => {
  if (statusKey.value === 'online') return '在线'
  if (statusKey.value === 'offline') return '离线'
  return '未知'
})

const unknownReason = computed(() => {
  if (statusKey.value !== 'unknown') return ''
  const aggregate = `客户端 ${props.client.clientName} 存在读取异常`
  const cleaned = (props.client.warnings ?? [])
    .filter((warning) => hasValue(warning) && warning.trim() !== aggregate)
    .map((warning) => warning.trim())
  return Array.from(new Set(cleaned)).join('；') || '状态未知'
})

const sortedJobs = computed<ZooKeeperJobVO[]>(() => {
  if (!props.client.jobs || props.client.jobs.length === 0) return []
  return [...props.client.jobs].sort((a, b) => a.jobName.localeCompare(b.jobName))
})

const hasDetailInfo = computed(() => hasValue(props.client.detailInfo))

function hasValue(value: string | null | undefined): value is string {
  return typeof value === 'string' && value.trim().length > 0
}

function displayValue(value: string | null | undefined): string {
  return hasValue(value) ? value : '--'
}

interface SmDisplay {
  text: string
  variant: 'normal' | 'muted' | 'error'
}

function jobDisplayName(job: ZooKeeperJobVO): string {
  return hasValue(job.displayName) ? job.displayName.trim() : ''
}

interface JobStatusInfo {
  text: string
  failed: boolean
  tooltip: string
}

function joinReasons(warnings: string[] | null | undefined): string {
  const cleaned = (warnings ?? [])
    .filter((warning) => hasValue(warning))
    .map((warning) => warning.trim())
  return Array.from(new Set(cleaned)).join('；')
}

function jobStatusInfo(job: ZooKeeperJobVO): JobStatusInfo {
  if (job.running === false) {
    return { text: STATUS_NOT_RUNNING, failed: false, tooltip: '' }
  }
  const reasons = joinReasons(job.warnings)
  if (job.running === null) {
    return {
      text: STATUS_GET_FAILED,
      failed: true,
      tooltip: reasons || '任务运行状态无法判定'
    }
  }
  const message = hasValue(job.statusMessage) ? job.statusMessage : ''
  const statusReadFailed =
    job.readStatus === 'ERROR' || job.readStatus === 'PARTIAL' || reasons.length > 0
  if (statusReadFailed || !message) {
    return {
      text: STATUS_GET_FAILED,
      failed: true,
      tooltip: reasons || (!message ? '任务状态描述缺失' : '任务状态读取异常')
    }
  }
  return { text: message, failed: false, tooltip: message }
}

function hasValidScn(job: ZooKeeperJobVO): boolean {
  return hasValue(job.scn)
}

function hasValidScnTime(job: ZooKeeperJobVO): boolean {
  return hasValidScn(job) && hasValue(job.scnUpdateTime)
}

function isScnStale(job: ZooKeeperJobVO): boolean {
  return job.scnStale === true && hasValidScnTime(job)
}

function setSmPopoverRef(jobName: string, el: unknown): void {
  if (!el) {
    smPopoverRefs.delete(jobName)
    return
  }
  smPopoverRefs.set(jobName, el as OverlayHandle)
}

const smPopoverSetters = new Map<string, (el: unknown) => void>()

function smPopoverRefFor(jobName: string): (el: unknown) => void {
  let setter = smPopoverSetters.get(jobName)
  if (!setter) {
    setter = (el: unknown) => setSmPopoverRef(jobName, el)
    smPopoverSetters.set(jobName, setter)
  }
  return setter
}

function closeOverlays(): void {
  if (detailPopoverRef.value?.hide) {
    detailPopoverRef.value.hide()
  }
  smPopoverRefs.forEach((handle) => {
    try {
      handle.hide?.()
    } catch {
      // ignore stale popper handles
    }
  })
  detailVisible.value = false
  detailSnapshot.value = null
}

defineExpose({ closeOverlays })

function smDisplay(job: ZooKeeperJobVO): SmDisplay {
  const sm = job.sourceModification
  if (!sm) return { text: '—', variant: 'muted' }
  switch (sm.status) {
    case 'PENDING':
      return { text: '查询中', variant: 'muted' }
    case 'NO_SUBSCRIPTION':
      return { text: '暂无订阅表', variant: 'muted' }
    case 'SUCCESS':
      return sm.latestModifiedTime
        ? { text: sm.latestModifiedTime, variant: 'normal' }
        : { text: '暂无修改监控记录', variant: 'muted' }
    case 'PARSE_FAILED':
      return { text: '订阅表解析失败', variant: 'error' }
    case 'FAILED':
      return { text: '查询失败', variant: 'error' }
    default:
      return { text: '—', variant: 'muted' }
  }
}

function failedTimeLabel(sm: SourceModificationVO): string {
  return sm.queryEndedAt ? '查询结束时间' : '失败时间'
}

function failedTimeValue(sm: SourceModificationVO): string {
  return sm.queryEndedAt || sm.failedAt || '—'
}

function reasonLines(reason: string | null): string[] {
  if (!reason) return []
  return reason
    .split(/\r?\n/)
    .map((line) => line.trim())
    .filter((line) => line.length > 0)
}

function failedSummary(sm: SourceModificationVO): string {
  const lines = reasonLines(sm.reason)
  if (lines.length > 1) return `共 ${lines.length} 项数据源配置错误`
  if (lines.length === 1) return lines[0]
  return ''
}

function openDetail(job: ZooKeeperJobVO, hide?: () => void): void {
  if (hide) hide()
  const sm = job.sourceModification
  if (!sm) return
  detailSnapshot.value = JSON.parse(
    JSON.stringify({ jobName: job.jobName, sourceModification: sm })
  ) as SourceModificationDetailSnapshot
  detailVisible.value = true
}

function formatDuration(totalSeconds: number | null): string {
  if (totalSeconds == null || totalSeconds < 0) return ''
  const days = Math.floor(totalSeconds / 86400)
  const hours = Math.floor((totalSeconds % 86400) / 3600)
  const minutes = Math.floor((totalSeconds % 3600) / 60)
  if (days >= 1) {
    return `${days}天${hours}小时`
  }
  if (hours >= 1) {
    return `${hours}小时${minutes}分钟`
  }
  return `${minutes}分钟`
}
</script>

<style scoped>
/* ========================================
   Card: glass morphism
   ======================================== */

/* Base card — online tint */
.client-card {
  margin-bottom: 0;
  border: 1px solid rgba(255, 255, 255, 0.68);
  border-radius: 16px;
  box-shadow: 0 10px 30px rgba(15, 23, 42, 0.06);
  background:
    linear-gradient(
      135deg,
      rgba(236, 253, 245, 0.30),
      rgba(255, 255, 255, 0.58)
    );
  backdrop-filter: blur(12px);
  -webkit-backdrop-filter: blur(12px);
  transition: box-shadow 0.18s ease, transform 0.18s ease;
}
/* fallback */
@supports not (backdrop-filter: blur(12px)) {
  .client-card {
    background:
      linear-gradient(
        135deg,
        rgba(236, 253, 245, 0.55),
        rgba(255, 255, 255, 0.88)
      );
    border: 1px solid rgba(226, 232, 240, 0.55);
  }
}

/* Offline card — red tint */
.client-card.offline {
  background: rgba(254, 242, 242, 0.56);
}
@supports not (backdrop-filter: blur(12px)) {
  .client-card.offline {
    background: rgba(254, 242, 242, 0.82);
  }
}

/* Unknown card — light orange tint */
.client-card.unknown {
  background: rgba(255, 247, 237, 0.60);
}
@supports not (backdrop-filter: blur(12px)) {
  .client-card.unknown {
    background: rgba(255, 247, 237, 0.88);
  }
}

.client-card:hover {
  box-shadow: 0 14px 36px rgba(15, 23, 42, 0.08);
  transform: translateY(-1px);
}
@media (prefers-reduced-motion: reduce) {
  .client-card:hover {
    transform: none;
  }
}

/* ========================================
   Card header
   ======================================== */
.card-header {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 14px;
  font-size: 15px;
}

/* Status dot: 8px, semi-transparent */
.online-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  display: inline-block;
  flex-shrink: 0;
}
.online-dot.online {
  background-color: rgba(16, 185, 129, 0.82);
}
.online-dot.offline {
  background-color: rgba(248, 113, 113, 0.82);
}
.online-dot.unknown {
  background-color: rgba(245, 158, 11, 0.85);
}

.online-text {
  font-size: 13px;
  font-weight: 500;
}
.online-dot.online ~ .online-text { color: #10B981; }
.online-dot.offline ~ .online-text { color: #F87171; }
.online-dot.unknown ~ .online-text,
.online-text--unknown { color: #D97706; }

.client-name {
  font-weight: 700;
  color: #0F172A;
}

/* Info icon — muted semi-transparent */
.path-icon {
  color: rgba(100, 116, 139, 0.72);
  cursor: pointer;
  font-size: 15px;
  transition: color 0.15s;
}
.path-icon:hover { color: #2563EB; }

/* ========================================
   el-descriptions: light glass cells
   ======================================== */
.client-card :deep(.el-descriptions__label) {
  background-color: rgba(248, 250, 252, 0.72);
  color: #64748B;
}
.client-card :deep(.el-descriptions__content) {
  background-color: rgba(255, 255, 255, 0.52);
  color: #334155;
}
.client-card :deep(.el-descriptions) {
  --el-descriptions-border-color: rgba(226, 232, 240, 0.65);
}
.client-descriptions {
  margin-bottom: 16px;
  border-radius: 10px;
  overflow: hidden;
}

/* ========================================
   Breathing animation (offline dot only)
   ======================================== */
@keyframes breathe {
  0%, 100% { opacity: 1; }
  50% { opacity: 0.35; }
}

.online-dot.offline {
  animation: breathe 2s ease-in-out infinite;
}

@media (prefers-reduced-motion: reduce) {
  .online-dot.offline {
    animation: none;
  }
}

/* ========================================
   detailInfo: light glass block
   ======================================== */
.detail-section {
  margin-bottom: 16px;
  border: 1px solid rgba(226, 232, 240, 0.72);
  border-radius: 10px;
  overflow: hidden;
  backdrop-filter: blur(8px);
  -webkit-backdrop-filter: blur(8px);
}

.detail-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 6px 12px;
  background: rgba(248, 250, 252, 0.72);
  border-bottom: 1px solid rgba(226, 232, 240, 0.55);
}

.detail-title {
  font-size: 13px;
  font-weight: 600;
  color: #334155;
}

/* Log content — light monospace */
.detail-content {
  font-family: Consolas, "Courier New", monospace;
  font-size: 12px;
  line-height: 1.55;
  padding: 10px 12px;
  white-space: pre-wrap;
  word-break: break-all;
  color: #475569;
  background: rgba(248, 250, 252, 0.72);
  display: -webkit-box;
  -webkit-line-clamp: 3;
  -webkit-box-orient: vertical;
  overflow: hidden;
  cursor: default;
}
.detail-content.empty {
  color: #94A3B8;
  -webkit-line-clamp: unset;
  display: block;
  background: rgba(248, 250, 252, 0.48);
}

/* Terminal text colors: normal vs error (offline) — light bg variants */
.terminal-text--normal {
  color: #475569;
}
.terminal-text--error {
  color: #B91C1C;
}

/* Popover: light glass */
.detail-popover-content {
  font-family: Consolas, "Courier New", monospace;
  font-size: 12px;
  line-height: 1.55;
  white-space: pre-wrap;
  word-break: break-all;
  max-height: 450px;
  overflow-y: auto;
  color: #475569;
  background: rgba(248, 250, 252, 0.92);
  border: 1px solid rgba(226, 232, 240, 0.55);
  padding: 10px 12px;
  border-radius: 10px;
}

/* ========================================
   Jobs table
   ======================================== */
.jobs-section {
  margin-top: 4px;
}

.jobs-title {
  font-size: 13px;
  font-weight: 600;
  color: #0F172A;
  margin-bottom: 8px;
}

/* Table header: glass */
.client-card :deep(.el-table__header-wrapper th) {
  background-color: rgba(248, 250, 252, 0.72);
  color: #64748B;
  font-weight: 500;
  border-bottom-color: rgba(226, 232, 240, 0.55);
}
.client-card :deep(.el-table__body-wrapper td) {
  color: #334155;
  background-color: rgba(255, 255, 255, 0.36);
  border-bottom-color: rgba(226, 232, 240, 0.45);
}
.client-card :deep(.el-table__body tr:hover > td) {
  background-color: rgba(239, 246, 255, 0.55);
}
.client-card :deep(.el-table--striped .el-table__body tr.el-table__row--striped td) {
  background-color: rgba(248, 250, 252, 0.50);
}

/* Table border-radius */
.client-card :deep(.el-table) {
  border-radius: 10px;
  overflow: hidden;
}

.jobs-table-wrap.scrollable {
  max-height: 288px;
  overflow-y: auto;
}

.job-name-cell {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  max-width: 100%;
  min-width: 0;
}

.job-name-text {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.job-name-text--empty {
  color: #94A3B8;
}

.client-card :deep(.status-col .cell) {
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.status-text {
  display: block;
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}

.status-text--error {
  color: var(--el-color-danger, #F56C6C);
}

/* SCN value: single-line ellipsis with monospace */
.scn-value {
  display: block;
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
  font-family: Consolas, "Courier New", monospace;
  font-variant-numeric: tabular-nums;
}
.scn-value--empty {
  color: #94A3B8;
}

/* SCN time: no wrap */
.scn-time-value {
  white-space: nowrap;
}
.scn-time-value--empty {
  color: #94A3B8;
}

/* Source modification time cell */
.sm-cell {
  white-space: nowrap;
  cursor: default;
}
.sm-text--normal {
  color: #334155;
}
.sm-text--muted {
  color: #94A3B8;
}
.sm-text--error {
  color: var(--el-color-danger, #F56C6C);
}

.sm-popover-content {
  white-space: nowrap;
  line-height: 1.6;
  font-size: 12px;
  color: #334155;
  max-width: min(520px, calc(100vw - 32px));
}
.sm-popover-line {
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.sm-detail-link {
  padding: 0;
  border: none;
  background: transparent;
  color: #2563eb;
  font: inherit;
  cursor: pointer;
}
.sm-detail-link:hover {
  text-decoration: underline;
}
.sm-detail-link:focus-visible {
  outline: 2px solid rgba(37, 99, 235, 0.5);
  outline-offset: 2px;
}

/* SCN stale alert: red pulsing */
.scn-time-stale {
  color: var(--el-color-danger, #F56C6C);
  font-weight: 600;
  animation: scn-time-stale-pulse 1.8s ease-in-out infinite;
}
@keyframes scn-time-stale-pulse {
  0%, 100% { opacity: 1; }
  50% { opacity: 0.45; }
}
@media (prefers-reduced-motion: reduce) {
  .scn-time-stale {
    animation: none;
  }
}

/* Small info icon — muted */
.path-icon-small {
  font-size: 13px;
  color: rgba(100, 116, 139, 0.72);
  cursor: pointer;
  transition: color 0.15s;
}
.path-icon-small:hover { color: #2563EB; }
</style>

<style>
.sm-popover {
  max-width: min(520px, calc(100vw - 16px));
}
.el-popper.zk-reason-tooltip {
  max-width: min(520px, calc(100vw - 32px));
  white-space: normal;
  overflow-wrap: anywhere;
  word-break: break-word;
}
.el-popper.zk-reason-tooltip .el-popper__content {
  white-space: normal;
  overflow-wrap: anywhere;
  word-break: break-word;
}
</style>
