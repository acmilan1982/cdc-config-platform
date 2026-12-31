<template>
  <el-dialog
    :model-value="modelValue"
    title="异常详情"
    width="min(860px, calc(100vw - 32px))"
    append-to-body
    class="sm-detail-dialog"
    @update:model-value="onVisibleChange"
    @closed="onClosed"
  >
    <div v-if="snapshot" class="sm-detail-body">
      <div class="sm-detail-meta">
        <div class="sm-detail-row">
          <span class="sm-detail-label">源库 ID：</span>
          <span class="sm-detail-value">{{ snapshot.jobName }}</span>
        </div>
        <div class="sm-detail-row">
          <span class="sm-detail-label">{{ eventTimeLabel }}：</span>
          <span class="sm-detail-value">{{ eventTimeValue }}</span>
        </div>
      </div>

      <template v-if="sm.status === 'PARSE_FAILED'">
        <div class="sm-detail-count">共 {{ errors.length }} 项订阅配置错误</div>
        <div
          v-for="(err, idx) in errors"
          :key="idx"
          class="sm-detail-error-item"
        >
          <div class="sm-detail-row">
            <span class="sm-detail-label">源库 ID：</span>
            <span class="sm-detail-value">{{ err.sourceId }}</span>
          </div>
          <div class="sm-detail-row">
            <span class="sm-detail-label">订阅记录 ID：</span>
            <span class="sm-detail-value">{{ err.subscriptionId }}</span>
          </div>
          <div class="sm-detail-row">
            <span class="sm-detail-label">原位置：</span>
            <span class="sm-detail-value">{{ errorPosition(err) }}</span>
          </div>
          <div class="sm-detail-row">
            <span class="sm-detail-label">原始内容：</span>
            <span class="sm-detail-value sm-detail-pre">{{ errorExcerpt(err) }}</span>
          </div>
          <div class="sm-detail-row">
            <span class="sm-detail-label">原因：</span>
            <span class="sm-detail-value sm-detail-pre">{{ err.reason }}</span>
          </div>
        </div>
      </template>

      <template v-else-if="sm.status === 'FAILED'">
        <div v-if="reasonLines.length > 0" class="sm-detail-block">
          <div class="sm-detail-label">原因：</div>
          <div
            v-for="(line, idx) in reasonLines"
            :key="idx"
            class="sm-detail-reason-line"
          >{{ line }}</div>
        </div>
        <div v-if="sm.failureStage" class="sm-detail-row sm-detail-block">
          <span class="sm-detail-label">失败分类：</span>
          <span class="sm-detail-value">{{ stageDisplay(sm.failureStage) }}</span>
        </div>
        <div v-if="sm.exceptionType" class="sm-detail-row sm-detail-block">
          <span class="sm-detail-label">异常类型：</span>
          <span class="sm-detail-value sm-detail-pre">{{ sm.exceptionType }}</span>
        </div>
        <div v-if="sm.exceptionMessage" class="sm-detail-block">
          <div class="sm-detail-label">异常消息：</div>
          <div class="sm-detail-value sm-detail-pre">{{ sm.exceptionMessage }}</div>
        </div>
        <div v-if="hasStackTrace" class="sm-detail-block">
          <button
            type="button"
            class="sm-detail-toggle"
            :aria-expanded="stackExpanded ? 'true' : 'false'"
            @click="stackExpanded = !stackExpanded"
          >
            {{ stackExpanded ? '收起堆栈' : '展开堆栈' }}
          </button>
          <pre v-if="stackExpanded" class="sm-detail-stack">{{ sm.stackTrace }}</pre>
        </div>
      </template>
    </div>
    <template #footer>
      <el-button
        type="primary"
        class="sm-detail-copy-btn"
        :disabled="!snapshot"
        @click="copyAll"
      >
        复制全部
      </el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import type {
  SourceModificationDetailSnapshot,
  SourceModificationErrorVO,
  SourceModificationFailureStage,
  SourceModificationVO
} from '@/types/monitor'

const props = defineProps<{
  modelValue: boolean
  snapshot: SourceModificationDetailSnapshot | null
}>()

const emit = defineEmits<{
  (e: 'update:modelValue', value: boolean): void
  (e: 'closed'): void
}>()

const STAGE_LABELS: Record<SourceModificationFailureStage, string> = {
  CONFIG: '数据源配置错误',
  SUBMIT: '后台任务提交失败',
  CONNECT: '源库连接失败',
  QUERY: '源库查询失败',
  UNKNOWN: '未知阶段'
}

const stackExpanded = ref(false)

watch(
  () => [props.modelValue, props.snapshot] as const,
  () => {
    stackExpanded.value = false
  }
)

const sm = computed<SourceModificationVO>(() => {
  const sourceModification = props.snapshot?.sourceModification
  if (sourceModification) return sourceModification
  return {
    status: 'PENDING',
    latestModifiedTime: null,
    queryEndedAt: null,
    failedAt: null,
    reason: null,
    failureStage: null,
    exceptionType: null,
    exceptionMessage: null,
    stackTrace: null,
    errors: []
  }
})

const errors = computed<SourceModificationErrorVO[]>(() => sm.value.errors ?? [])

const reasonLines = computed<string[]>(() => splitReasonLines(sm.value.reason))

const hasStackTrace = computed(
  () => typeof sm.value.stackTrace === 'string' && sm.value.stackTrace.trim().length > 0
)

const eventTimeLabel = computed(() => {
  if (sm.value.status === 'PARSE_FAILED') return '失败时间'
  if (sm.value.status === 'FAILED') {
    return sm.value.queryEndedAt ? '查询结束时间' : '失败时间'
  }
  return '事件时间'
})

const eventTimeValue = computed(() => {
  if (sm.value.status === 'PARSE_FAILED') return sm.value.failedAt || '—'
  if (sm.value.status === 'FAILED') {
    return sm.value.queryEndedAt || sm.value.failedAt || '—'
  }
  return sm.value.queryEndedAt || sm.value.failedAt || '—'
})

function splitReasonLines(reason: string | null | undefined): string[] {
  if (!reason) return []
  return reason
    .split(/\r?\n/)
    .map((line) => line.trim())
    .filter((line) => line.length > 0)
}

function errorPosition(err: SourceModificationErrorVO): string {
  if (err.position !== null && err.position !== undefined) return String(err.position)
  return err.field || 'DATA_SOURCE_TABLE'
}

function errorExcerpt(err: SourceModificationErrorVO): string {
  if (err.excerpt === null || err.excerpt === undefined) return '(整条为空)'
  return err.excerpt
}

function stageDisplay(stage: string): string {
  const label = STAGE_LABELS[stage as SourceModificationFailureStage]
  return label ? `${label}（${stage}）` : stage
}

function buildCopyText(snapshot: SourceModificationDetailSnapshot): string {
  const value = snapshot.sourceModification
  const lines: string[] = []
  lines.push(`源库 ID：${snapshot.jobName}`)
  lines.push(`${eventTimeLabel.value}：${eventTimeValue.value}`)
  if (value.status === 'PARSE_FAILED') {
    const items = value.errors ?? []
    lines.push(`共 ${items.length} 项订阅配置错误`)
    for (const err of items) {
      lines.push('')
      lines.push(`源库 ID：${err.sourceId}`)
      lines.push(`订阅记录 ID：${err.subscriptionId}`)
      lines.push(`原位置：${errorPosition(err)}`)
      lines.push(`原始内容：${errorExcerpt(err)}`)
      lines.push(`原因：${err.reason}`)
    }
  } else if (value.status === 'FAILED') {
    const reason = splitReasonLines(value.reason)
    if (reason.length > 0) {
      lines.push('原因：')
      lines.push(...reason)
    }
    if (value.failureStage) {
      lines.push(`失败分类：${stageDisplay(value.failureStage)}`)
    }
    if (value.exceptionType) {
      lines.push(`异常类型：${value.exceptionType}`)
    }
    if (value.exceptionMessage) {
      lines.push('异常消息：')
      lines.push(value.exceptionMessage)
    }
    if (hasStackTrace.value) {
      lines.push('堆栈：')
      lines.push(value.stackTrace ?? '')
    }
  }
  return lines.join('\n')
}

async function writeClipboardText(text: string): Promise<void> {
  const clipboard = typeof navigator !== 'undefined' ? navigator.clipboard : undefined
  if (clipboard && typeof clipboard.writeText === 'function') {
    try {
      await clipboard.writeText(text)
      return
    } catch {
      // 非安全上下文或权限受限时回退到传统复制方式
    }
  }
  const textarea = document.createElement('textarea')
  textarea.value = text
  textarea.setAttribute('readonly', '')
  textarea.style.position = 'fixed'
  textarea.style.top = '0'
  textarea.style.left = '-9999px'
  textarea.style.opacity = '0'
  document.body.appendChild(textarea)
  try {
    textarea.focus()
    textarea.select()
    textarea.setSelectionRange(0, textarea.value.length)
    const ok = typeof document.execCommand === 'function' && document.execCommand('copy')
    if (!ok) throw new Error('copy command failed')
  } finally {
    document.body.removeChild(textarea)
  }
}

async function copyAll(): Promise<void> {
  if (!props.snapshot) return
  const text = buildCopyText(props.snapshot)
  try {
    await writeClipboardText(text)
    ElMessage.success('已复制到剪贴板')
  } catch {
    ElMessage.error('复制失败')
  }
}

function onVisibleChange(value: boolean): void {
  emit('update:modelValue', value)
}

function onClosed(): void {
  emit('closed')
}
</script>

<style scoped>
.sm-detail-body {
  max-height: 65vh;
  overflow-y: auto;
  padding-right: 4px;
  font-size: 13px;
  line-height: 1.6;
  color: #334155;
}

.sm-detail-meta {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding-bottom: 12px;
  margin-bottom: 12px;
  border-bottom: 1px solid #f0f0f1;
}

.sm-detail-row {
  display: flex;
  align-items: flex-start;
}

.sm-detail-label {
  flex: 0 0 auto;
  color: #64748b;
  white-space: nowrap;
}

.sm-detail-value {
  color: #0f172a;
  word-break: break-word;
}

.sm-detail-pre {
  white-space: pre-wrap;
  word-break: break-word;
}

.sm-detail-count {
  margin-bottom: 8px;
  font-weight: 600;
  color: #0f172a;
}

.sm-detail-error-item {
  margin-bottom: 8px;
  padding: 10px 12px;
  border: 1px solid #e4e4e7;
  border-radius: 6px;
  background: #fafafa;
}
.sm-detail-error-item:last-child {
  margin-bottom: 0;
}

.sm-detail-block {
  margin-bottom: 10px;
}
.sm-detail-block:last-child {
  margin-bottom: 0;
}

.sm-detail-reason-line {
  white-space: pre-wrap;
  word-break: break-word;
}

.sm-detail-toggle {
  padding: 0;
  border: none;
  background: transparent;
  color: #2563eb;
  font: inherit;
  cursor: pointer;
}
.sm-detail-toggle:hover {
  text-decoration: underline;
}
.sm-detail-toggle:focus-visible {
  outline: 2px solid rgba(37, 99, 235, 0.5);
  outline-offset: 2px;
}

.sm-detail-stack {
  margin: 8px 0 0;
  padding: 10px 12px;
  border: 1px solid #e4e4e7;
  border-radius: 6px;
  background: #f8fafc;
  color: #334155;
  font-family: Consolas, "Courier New", monospace;
  font-size: 12px;
  line-height: 1.5;
  white-space: pre-wrap;
  word-break: break-word;
}
</style>
