<template>
  <el-card
    class="client-card"
    :class="{ offline: statusKey === 'offline', unknown: statusKey === 'unknown' }"
    shadow="never"
  >
    <!-- Left color bar + card header -->
    <div class="card-header">
      <span class="online-dot" :class="statusKey"></span>
      <span class="online-text">{{ statusText }}</span>
      <span class="client-name">{{ client.clientName }}</span>
      <el-tooltip :content="client.clientPath" placement="top" :show-after="500">
        <el-icon class="path-icon"><InfoFilled /></el-icon>
      </el-tooltip>
    </div>

    <!-- Warnings -->
    <el-alert
      v-if="client.readStatus === 'ERROR' || (client.warnings && client.warnings.length > 0)"
      :title="client.warnings?.join('; ') || '读取异常'"
      type="warning"
      :closable="false"
      show-icon
      class="card-alert"
    />

    <!-- Info: fixed three-row layout -->
    <el-descriptions :column="2" size="small" border class="client-descriptions">
      <el-descriptions-item label="IP">
        {{ client.ip || '—' }}
      </el-descriptions-item>
      <el-descriptions-item label="PID">
        {{ client.pid }}
      </el-descriptions-item>
      <el-descriptions-item label="状态码">
        {{ client.statusCode || '—' }}
      </el-descriptions-item>
      <el-descriptions-item label="状态">
        {{ client.statusMessage || '—' }}
      </el-descriptions-item>
      <el-descriptions-item label="启动时间">
        {{ client.startTime }}
      </el-descriptions-item>
      <el-descriptions-item label="更新时间">
        {{ client.updateTime || '—' }}
      </el-descriptions-item>
    </el-descriptions>

    <!-- detailInfo section -->
    <div class="detail-section">
      <div class="detail-header">
        <span class="detail-title">详细信息</span>
        <el-button size="small" text type="primary" @click="copyDetailInfo">
          <el-icon><CopyDocument /></el-icon>
          复制
        </el-button>
      </div>
      <el-popover
        placement="bottom"
        :width="700"
        trigger="hover"
        :disabled="!client.detailInfo"
        :show-after="300"
      >
        <template #reference>
          <div
            class="detail-content"
            :class="{
              empty: !client.detailInfo,
              'terminal-text--error': statusKey === 'offline' && client.detailInfo,
              'terminal-text--normal': statusKey !== 'offline' && client.detailInfo
            }"
          >
            {{ client.detailInfo || '(无详细信息)' }}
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
      <el-alert
        v-if="jobWarnings.length > 0"
        :title="jobWarnings.join('; ')"
        type="warning"
        :closable="false"
        show-icon
        class="jobs-alert"
      />
      <div class="jobs-table-wrap" :class="{ scrollable: client.jobs.length > 8 }">
        <el-table
          :data="sortedJobs"
          size="small"
          stripe
          style="width: 100%"
          :empty-text="'(无采集任务)'"
        >
          <el-table-column label="任务名称" width="220" show-overflow-tooltip>
            <template #default="{ row }">
              <span class="job-name-cell">
                <span class="job-name-text">{{ row.displayName || row.jobName }}</span>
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
          <el-table-column prop="statusMessage" label="状态描述" min-width="150" />
          <el-table-column label="SCN" width="200" align="right">
            <template #default="{ row }">
              <el-tooltip v-if="row.scn" placement="top" :show-after="500" :content="row.scn">
                <span class="scn-value">{{ row.scn }}</span>
              </el-tooltip>
              <span v-else class="scn-value scn-value--empty">—</span>
            </template>
          </el-table-column>
          <el-table-column label="SCN 更新时间" width="170">
            <template #default="{ row }">
              <el-tooltip v-if="row.scnStale" placement="top" :show-after="500">
                <template #content>
                  <div>SCN长时间未更新</div>
                  <div>告警阈值：{{ row.scnStaleThresholdHours }}小时</div>
                  <div>最后更新时间：{{ row.scnUpdateTime }}</div>
                  <div>已持续：{{ formatDuration(row.scnStaleDurationSeconds) }}</div>
                </template>
                <span class="scn-time-value scn-time-stale">{{ row.scnUpdateTime || '' }}</span>
              </el-tooltip>
              <span v-else class="scn-time-value">{{ row.scnUpdateTime || '' }}</span>
            </template>
          </el-table-column>
          <el-table-column label="订阅表最近修改时间" width="170">
            <template #default="{ row }">
              <el-popover
                v-if="row.sourceModification"
                placement="top"
                :width="420"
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
                <div class="sm-popover-content">
                  <template
                    v-if="
                      row.sourceModification.status === 'PENDING' ||
                      row.sourceModification.status === 'NO_SUBSCRIPTION'
                    "
                  >
                    <div>无查询时间</div>
                  </template>
                  <template v-else-if="row.sourceModification.status === 'SUCCESS'">
                    <div>源库查询完成时间：{{ row.sourceModification.queryEndedAt || '—' }}</div>
                  </template>
                  <template v-else-if="row.sourceModification.status === 'PARSE_FAILED'">
                    <div>失败时间：{{ row.sourceModification.failedAt || '—' }}</div>
                    <div
                      v-for="(err, idx) in row.sourceModification.errors || []"
                      :key="idx"
                      class="sm-error-item"
                    >
                      <div>源库 ID：{{ err.sourceId }}</div>
                      <div>订阅记录 ID：{{ err.subscriptionId }}</div>
                      <div>原位置：{{ smErrorPosition(err) }}</div>
                      <div>脱敏内容：{{ err.excerpt }}</div>
                      <div>原因：{{ err.reason }}</div>
                    </div>
                  </template>
                  <template v-else-if="row.sourceModification.status === 'FAILED'">
                    <div>
                      {{ smFailedTimeLabel(row.sourceModification) }}：{{
                        smFailedTimeValue(row.sourceModification)
                      }}
                    </div>
                    <div
                      v-if="reasonLines(row.sourceModification.reason).length > 0"
                      class="sm-reason"
                    >
                      <div class="sm-reason-label">原因：</div>
                      <div
                        v-for="(line, idx) in reasonLines(row.sourceModification.reason)"
                        :key="idx"
                        class="sm-reason-line"
                      >{{ line }}</div>
                    </div>
                  </template>
                </div>
              </el-popover>
              <span v-else class="sm-cell sm-text--muted">—</span>
            </template>
          </el-table-column>
        </el-table>
      </div>
    </div>
  </el-card>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { ElMessage } from 'element-plus'
import { InfoFilled, CopyDocument } from '@element-plus/icons-vue'
import type {
  SourceModificationErrorVO,
  SourceModificationVO,
  ZooKeeperClientVO,
  ZooKeeperJobVO
} from '@/types/monitor'

const props = defineProps<{
  client: ZooKeeperClientVO
}>()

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

const sortedJobs = computed<ZooKeeperJobVO[]>(() => {
  if (!props.client.jobs || props.client.jobs.length === 0) return []
  return [...props.client.jobs].sort((a, b) => a.jobName.localeCompare(b.jobName))
})

const jobWarnings = computed<string[]>(() =>
  sortedJobs.value.flatMap((job) => job.warnings ?? [])
)

interface SmDisplay {
  text: string
  variant: 'normal' | 'muted' | 'error'
}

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

function smErrorPosition(err: SourceModificationErrorVO): string {
  if (err.position !== null && err.position !== undefined) return String(err.position)
  return err.field || 'DATA_SOURCE_TABLE'
}

function smFailedTimeLabel(sm: SourceModificationVO): string {
  return sm.queryEndedAt ? '查询结束时间' : '失败时间'
}

function smFailedTimeValue(sm: SourceModificationVO): string {
  return sm.queryEndedAt || sm.failedAt || '—'
}

function reasonLines(reason: string | null): string[] {
  if (!reason) return []
  return reason
    .split(/\r?\n/)
    .map((line) => line.trim())
    .filter((line) => line.length > 0)
}

function copyDetailInfo() {
  if (props.client.detailInfo) {
    navigator.clipboard.writeText(props.client.detailInfo).then(() => {
      ElMessage.success('已复制到剪贴板')
    }).catch(() => {
      ElMessage.error('复制失败')
    })
  }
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
.online-dot.unknown ~ .online-text { color: #D97706; }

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

.card-alert {
  margin-bottom: 12px;
}

.jobs-alert {
  margin-bottom: 8px;
}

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
  max-height: 360px;
  overflow-y: auto;
}

.job-name-cell {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  max-width: 100%;
}

.job-name-text {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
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
  white-space: pre-wrap;
  word-break: break-word;
  line-height: 1.6;
  font-size: 12px;
  color: #334155;
  max-height: 320px;
  overflow-y: auto;
}
.sm-error-item {
  margin-top: 8px;
  padding-top: 8px;
  border-top: 1px dashed rgba(226, 232, 240, 0.8);
}
.sm-reason-line {
  white-space: pre-wrap;
  word-break: break-word;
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

/* Copy button — lightweight secondary action */
.client-card :deep(.detail-header .el-button--primary) {
  background: rgba(255, 255, 255, 0.38);
  color: #64748B;
  border: 1px solid rgba(226, 232, 240, 0.72);
  box-shadow: none;
  border-radius: 8px;
  font-size: 12px;
  padding: 2px 8px;
  transition: all 0.18s ease;
}
.client-card :deep(.detail-header .el-button--primary:hover) {
  color: #2563EB;
  border-color: rgba(37, 99, 235, 0.35);
  background: rgba(239, 246, 255, 0.72);
  box-shadow: 0 2px 8px rgba(37, 99, 235, 0.08);
}
.client-card :deep(.detail-header .el-button--primary:focus-visible) {
  outline: 2px solid rgba(37, 99, 235, 0.45);
  outline-offset: 2px;
}
</style>
