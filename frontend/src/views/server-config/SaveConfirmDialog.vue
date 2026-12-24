<template>
  <el-dialog
    :model-value="visible"
    :title="'确认保存'"
    width="min(680px, calc(100vw - 32px))"
    top="8vh"
    destroy-on-close
    :close-on-click-modal="!saving"
    :close-on-press-escape="!saving"
    :show-close="!saving"
    @update:model-value="$emit('update:visible', $event)"
  >
    <p class="confirm-tip">即将保存以下配置项修改：</p>
    <div v-if="changes.length === 0" class="change-empty">无变更</div>
    <ul v-else class="change-list">
      <li
        v-for="(change, idx) in changes"
        :key="`${change.idServerConfig}-${idx}`"
        class="change-item"
      >
        <div class="change-head">
          <span class="change-name">{{ change.displayName }}</span>
          <el-tooltip
            v-if="!isBlank(change.configKey)"
            :content="`配置Key：${change.configKey}`"
            placement="top"
            :trigger="['hover', 'focus']"
          >
            <span class="key-icon" tabindex="0" aria-label="配置Key 信息">
              <el-icon :size="14"><InfoFilled /></el-icon>
            </span>
          </el-tooltip>
        </div>
        <div class="change-values">
          <div class="change-value-row">
            <span class="value-label">原值</span>
            <span class="change-from">{{ change.fromRaw === '' ? '（空值）' : change.fromRaw }}</span>
          </div>
          <div class="change-value-row">
            <span class="value-label">新值</span>
            <span class="change-to">{{ change.toValue === '' ? '（空值）' : change.toValue }}</span>
          </div>
        </div>
      </li>
    </ul>
    <template #footer>
      <el-button class="confirm-cancel" :disabled="saving" @click="$emit('update:visible', false)">
        取消
      </el-button>
      <el-button
        type="primary"
        class="confirm-ok"
        :disabled="saving"
        @click="$emit('confirm')"
      >
        {{ saving ? '保存中…' : '确认保存' }}
      </el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { InfoFilled } from '@element-plus/icons-vue'
import { isBlank } from './configRules'
import type { SaveChange } from './types'

defineOptions({ name: 'SaveConfirmDialog' })

defineProps<{
  visible: boolean
  changes: SaveChange[]
  saving?: boolean
}>()

defineEmits<{
  'update:visible': [val: boolean]
  confirm: []
}>()
</script>

<style scoped>
.confirm-tip {
  margin: 0 0 12px;
  font-size: 13px;
  color: var(--el-text-color-regular);
}

.change-empty {
  font-size: 13px;
  color: var(--el-text-color-secondary);
}

.change-list {
  list-style: none;
  margin: 0;
  padding: 0;
  max-height: 50vh;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.change-item {
  min-width: 0;
  padding: 10px 12px;
  border: 1px solid #e2e8f0;
  border-radius: 8px;
  background: #f8fafc;
}

.change-head {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
  min-width: 0;
}

.change-name {
  font-size: 13px;
  font-weight: 600;
  color: #0f172a;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

.key-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  color: #64748b;
  cursor: help;
  border-radius: 4px;
  outline: none;
}

.key-icon:focus-visible {
  outline: 2px solid #2563eb;
  outline-offset: 2px;
}

.change-values {
  display: flex;
  flex-direction: column;
  gap: 4px;
  margin-top: 8px;
  min-width: 0;
}

.change-value-row {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  min-width: 0;
  font-size: 12px;
  line-height: 1.5;
}

.value-label {
  flex: 0 0 auto;
  color: #64748b;
}

.change-from,
.change-to {
  min-width: 0;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  word-break: break-word;
}

.change-from {
  color: #475569;
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, 'Liberation Mono', monospace;
}

.change-to {
  color: #1d4ed8;
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, 'Liberation Mono', monospace;
}
</style>
