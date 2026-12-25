<template>
  <el-dialog
    :model-value="visible"
    :title="'确认保存'"
    class="save-confirm-dialog"
    width="min(860px, calc(100vw - 32px))"
    top="8vh"
    destroy-on-close
    :close-on-click-modal="!saving"
    :close-on-press-escape="!saving"
    :show-close="!saving"
    @update:model-value="$emit('update:visible', $event)"
  >
    <p class="confirm-tip">即将保存以下 {{ changes.length }} 项配置修改，请核对变更内容。</p>
    <div v-if="changes.length === 0" class="change-empty">无变更</div>
    <div v-else class="change-table-wrap">
      <table class="change-table">
        <colgroup>
          <col class="change-col change-col--name" />
          <col class="change-col change-col--detail" />
        </colgroup>
        <thead>
          <tr>
            <th scope="col" class="change-th change-th--name">配置项</th>
            <th scope="col" class="change-th change-th--detail">变更内容</th>
          </tr>
        </thead>
        <tbody>
          <tr
            v-for="(change, idx) in changes"
            :key="`${change.idServerConfig}-${idx}`"
            class="change-item"
          >
            <td class="change-cell change-cell--name">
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
            </td>
            <td class="change-cell change-cell--detail">
              <div class="change-value-row">
                <span class="value-label">原值</span>
                <span class="change-from">{{ change.fromRaw === '' ? '（空值）' : change.fromRaw }}</span>
              </div>
              <div class="change-value-row">
                <span class="value-label">新值</span>
                <span class="change-to">{{ change.toValue === '' ? '（空值）' : change.toValue }}</span>
              </div>
            </td>
          </tr>
        </tbody>
      </table>
    </div>
    <template #footer>
      <el-button class="confirm-cancel" :disabled="saving" @click="$emit('update:visible', false)">
        取消
      </el-button>
      <el-button
        type="primary"
        class="confirm-ok app-primary-button"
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
import '@/styles/buttons/app-primary-button.css'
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

<style>
/* 仅服务于本确认弹窗的两列变更明细与限高滚动；全部选择器以 `.save-confirm-dialog`
 * 限定，不套用主列表固定行高/截断规则或新增编辑表单模板，也不影响其他弹窗。 */
.save-confirm-dialog {
  display: flex;
  flex-direction: column;
  max-height: calc(100vh - 8vh - 24px);
  margin-bottom: 24px;
}

.save-confirm-dialog .el-dialog__header {
  flex: 0 0 auto;
}

.save-confirm-dialog .el-dialog__title {
  font-size: 18px;
  font-weight: 600;
  color: #0f172a;
}

.save-confirm-dialog .el-dialog__body {
  flex: 1 1 auto;
  min-height: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.save-confirm-dialog .el-dialog__footer {
  flex: 0 0 auto;
}

.save-confirm-dialog .confirm-tip {
  flex: 0 0 auto;
  margin: 0 0 12px;
  font-size: 13px;
  color: var(--el-text-color-regular);
}

.save-confirm-dialog .change-empty {
  font-size: 13px;
  color: var(--el-text-color-secondary);
}

.save-confirm-dialog .change-table-wrap {
  flex: 1 1 auto;
  min-height: 0;
  overflow-y: auto;
  background: #ffffff;
  border: 1px solid #e2e8f0;
  border-radius: 8px;
}

.save-confirm-dialog .change-table {
  width: 100%;
  table-layout: fixed;
  border-collapse: separate;
  border-spacing: 0;
  font-size: 14px;
}

.save-confirm-dialog .change-col--name {
  width: 40%;
}

.save-confirm-dialog .change-col--detail {
  width: 60%;
}

.save-confirm-dialog .change-th {
  position: sticky;
  top: 0;
  z-index: 1;
  padding: 10px 16px;
  background: #ffffff;
  color: #0f172a;
  font-size: 14px;
  font-weight: 600;
  text-align: left;
  border-bottom: 1px solid #e2e8f0;
}

.save-confirm-dialog .change-item {
  height: 64px;
}

.save-confirm-dialog .change-cell {
  box-sizing: border-box;
  padding: 8px 16px;
  vertical-align: middle;
  text-align: left;
  border-bottom: 1px solid #e2e8f0;
}

.save-confirm-dialog .change-item:last-child .change-cell {
  border-bottom: none;
}

.save-confirm-dialog .change-item:hover > .change-cell {
  background: #f4f4f5;
}

.save-confirm-dialog .change-head {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
  min-width: 0;
}

.save-confirm-dialog .change-name {
  font-size: 15px;
  font-weight: 600;
  color: #0f172a;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  word-break: break-word;
}

.save-confirm-dialog .key-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  color: #64748b;
  cursor: help;
  border-radius: 4px;
  outline: none;
}

.save-confirm-dialog .key-icon:focus-visible {
  outline: 2px solid #2563eb;
  outline-offset: 2px;
}

.save-confirm-dialog .change-value-row {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  min-width: 0;
  font-size: 14px;
  line-height: 1.5;
}

.save-confirm-dialog .change-value-row + .change-value-row {
  margin-top: 4px;
}

.save-confirm-dialog .value-label {
  flex: 0 0 32px;
  width: 32px;
  color: #64748b;
  white-space: nowrap;
}

.save-confirm-dialog .change-from,
.save-confirm-dialog .change-to {
  flex: 1 1 auto;
  min-width: 0;
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, 'Liberation Mono', monospace;
  font-size: 14px;
  line-height: 1.5;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  word-break: break-word;
}

.save-confirm-dialog .change-from {
  color: #475569;
  font-weight: 400;
}

.save-confirm-dialog .change-to {
  color: #1d4ed8;
  font-weight: 700;
}
</style>
