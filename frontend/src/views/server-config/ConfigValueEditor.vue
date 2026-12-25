<template>
  <div class="config-value-editor">
    <!-- 只读：等宽胶囊展示，空值占位；非空值悬停或聚焦显示完整原文 -->
    <el-tooltip
      v-if="!editable"
      :disabled="!hasRawValue"
      :content="rawDisplay"
      placement="top"
      :trigger="['hover', 'focus']"
    >
      <span
        class="raw-value raw-pill"
        :tabindex="hasRawValue ? 0 : undefined"
      >{{ displayRaw }}</span>
    </el-tooltip>

    <!-- SWITCH：已开启 / 已关闭；非法值呈未确定态，点击可修正到任一合法值 -->
    <template v-else-if="controlType === 'SWITCH'">
      <button
        type="button"
        class="switch-control"
        :class="{
          'is-on': switchState === 'true',
          'is-off': switchState === 'false',
          'is-invalid': switchState === null,
        }"
        role="switch"
        :aria-checked="switchAriaChecked"
        :aria-invalid="switchState === null ? 'true' : undefined"
        :disabled="disabled"
        data-editor-focus
        @click="onSwitchClick"
      >
        <span class="switch-track" aria-hidden="true"><span class="switch-thumb"></span></span>
        <span class="switch-text">{{ switchText }}</span>
      </button>
    </template>

    <!-- RADIO / CHECKBOX：选项卡片严格按 controlConfig.options 数组顺序展示 -->
    <template v-else-if="controlType === 'RADIO' || controlType === 'CHECKBOX'">
      <div
        class="option-grid"
        :class="options.length >= 3 ? 'option-grid--three' : 'option-grid--two'"
      >
        <label
          v-for="(opt, idx) in options"
          :key="`${opt.value}-${idx}`"
          class="option-card"
          :class="{
            'is-selected': isOptionSelected(opt.value),
            'is-caution-selected': isOptionSelected(opt.value) && opt.tagType === 'warning',
            'is-disabled': disabled,
          }"
        >
          <input
            v-if="controlType === 'RADIO'"
            type="radio"
            class="option-input"
            :name="radioName"
            :value="opt.value"
            :checked="isRadioSelected(opt.value)"
            :disabled="disabled"
            data-editor-focus
            @change="onRadioChange(opt.value)"
          />
          <input
            v-else
            type="checkbox"
            class="option-input"
            :value="opt.value"
            :checked="isCheckboxSelected(opt.value)"
            :disabled="disabled"
            data-editor-focus
            @change="onCheckboxChange($event, opt.value)"
          />
          <span
            class="option-mark"
            :class="controlType === 'CHECKBOX' ? 'option-mark--checkbox' : 'option-mark--radio'"
            aria-hidden="true"
          ></span>
          <span class="option-top">
            <span class="option-label">{{ opt.label }}</span>
            <span v-if="!isBlank(opt.tag)" class="option-tag" :class="tagClass(opt.tagType)">
              {{ opt.tag }}
            </span>
          </span>
          <span v-if="!isBlank(opt.description)" class="option-desc">{{ opt.description }}</span>
        </label>
      </div>
    </template>

    <!-- INTEGER：保留原始字符串，不截断/舍入/吸附；步进 100，越界方向禁用 -->
    <template v-else>
      <div class="integer-editor">
        <button
          type="button"
          class="integer-step integer-step--minus"
          aria-label="减少 100"
          :disabled="disabled || !canDecrement"
          @click="stepInteger(-1)"
        >−</button>
        <input
          class="integer-input"
          type="text"
          inputmode="numeric"
          autocomplete="off"
          :value="value"
          :disabled="disabled"
          :aria-invalid="invalidReason ? 'true' : undefined"
          data-editor-focus
          @input="onIntegerInput"
        />
        <button
          type="button"
          class="integer-step integer-step--plus"
          aria-label="增加 100"
          :disabled="disabled || !canIncrement"
          @click="stepInteger(1)"
        >+</button>
      </div>
    </template>

    <div v-if="editable && invalidReason" class="invalid-hint" role="alert">
      {{ invalidReason }}
    </div>
    <!-- P01：定义正常但当前值非法时展示原始字符串；有效时不渲染 -->
    <div v-if="showRawEcho" class="invalid-raw">
      <span class="invalid-raw-label">原值</span>
      <code class="invalid-raw-value" :class="{ 'is-empty': rawEchoIsEmpty }">{{ rawEchoText }}</code>
      <span v-if="rawEchoIsWhitespaceOnly" class="invalid-raw-note">（纯空白字符）</span>
    </div>
    <div v-if="editable && checkHint" class="invalid-hint" role="alert">
      {{ checkHint }}
    </div>
    <div
      v-if="editable && controlType === 'CHECKBOX' && unknownTokens.length > 0"
      class="unknown-tokens"
    >
      未知类型：{{ unknownTokens.join('、') }}
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import type { ServerConfigItemVO, ServerConfigOptionVO } from '@/types/serverConfig'
import {
  DB_TYPE_ORDER,
  expectedControlType,
  isBlank,
  isItemEditable,
  orderDbTypes,
  splitDbTypeTokens,
  validateAndNormalize,
} from './configRules'

defineOptions({ name: 'ConfigValueEditor' })

const props = defineProps<{
  item: ServerConfigItemVO
  /** 当前展示值（编辑值优先，否则原始值）。 */
  value: string
  /** 保存中/阻断态等禁编辑场景。 */
  disabled?: boolean
}>()

const emit = defineEmits<{
  (e: 'update:value', value: string): void
}>()

const ALLOWED_TAG_TYPES = new Set(['success', 'warning', 'danger', 'info'])

const editable = computed(() => isItemEditable(props.item))
const controlType = computed(() => (editable.value ? expectedControlType(props.item.configKey) : null))

const rawDisplay = computed(() => props.item.configValue ?? '')
const hasRawValue = computed(() => rawDisplay.value !== '')
const displayRaw = computed(() => (hasRawValue.value ? rawDisplay.value : '（空值）'))

const options = computed<ServerConfigOptionVO[]>(() => {
  const list = props.item.controlConfig?.options
  if (!Array.isArray(list)) {
    return []
  }
  return list.filter((item): item is ServerConfigOptionVO => item != null && typeof item === 'object')
})

const validation = computed(() =>
  validateAndNormalize(props.item.configKey, props.value),
)

const invalidReason = computed(() => {
  if (!editable.value || validation.value.ok) {
    return ''
  }
  if (controlType.value === 'CHECKBOX' && isBlank(props.value)) {
    return '至少选择一种'
  }
  return `当前值无效：${validation.value.reason ?? '配置值不符合要求'}`
})

// ---- P01 非法原值回显（仅展示原始字符串，不 trim、不拆分、不反推）----
const showRawEcho = computed(
  () => editable.value && !validation.value.ok && controlType.value !== 'INTEGER',
)
const rawEchoIsEmpty = computed(() => {
  const raw: unknown = props.value
  return raw == null || raw === ''
})
const rawEchoText = computed(() => (rawEchoIsEmpty.value ? '（空值）' : String(props.value)))
const rawEchoIsWhitespaceOnly = computed(
  () => !rawEchoIsEmpty.value && isBlank(props.value),
)

// ---- SWITCH ----
const switchState = computed(() => (validation.value.ok ? (validation.value.canonical as string) : null))
const switchText = computed(() => {
  if (switchState.value === 'true') {
    return '已开启'
  }
  if (switchState.value === 'false') {
    return '已关闭'
  }
  return '未确定'
})
const switchAriaChecked = computed(() => {
  if (switchState.value === 'true') {
    return 'true'
  }
  if (switchState.value === 'false') {
    return 'false'
  }
  return 'mixed'
})

function onSwitchClick() {
  if (props.disabled) {
    return
  }
  emit('update:value', switchState.value === 'true' ? 'false' : 'true')
}

// ---- RADIO ----
const radioName = computed(() => `server-config-radio-${String(props.item.idServerConfig)}`)
const selectedRadio = computed(() => (validation.value.ok ? (validation.value.canonical as string) : null))

function isRadioSelected(optionValue: string): boolean {
  return selectedRadio.value === optionValue
}

function onRadioChange(optionValue: string) {
  if (props.disabled) {
    return
  }
  emit('update:value', optionValue)
}

// ---- CHECKBOX ----
const checkHint = ref('')
const knownDbTypes = new Set(DB_TYPE_ORDER)
const selectedCheckbox = computed(() => {
  const selected = new Set<string>()
  for (const token of splitDbTypeTokens(props.value)) {
    if (knownDbTypes.has(token)) {
      selected.add(token)
    }
  }
  return selected
})
const unknownTokens = computed(() => {
  if (controlType.value !== 'CHECKBOX') {
    return []
  }
  return splitDbTypeTokens(props.value).filter((token) => !knownDbTypes.has(token))
})

watch(
  () => props.value,
  () => {
    checkHint.value = ''
  },
)

function isCheckboxSelected(optionValue: string): boolean {
  return selectedCheckbox.value.has(optionValue)
}

function onCheckboxChange(event: Event, optionValue: string) {
  const input = event.target as HTMLInputElement
  if (props.disabled) {
    input.checked = isCheckboxSelected(optionValue)
    return
  }
  const selected = new Set(selectedCheckbox.value)
  if (input.checked) {
    selected.add(optionValue)
  } else {
    if (selected.size <= 1 && selected.has(optionValue)) {
      input.checked = true
      checkHint.value = '至少选择一种'
      return
    }
    selected.delete(optionValue)
  }
  checkHint.value = ''
  emit('update:value', orderDbTypes(selected))
}

function isOptionSelected(optionValue: string): boolean {
  return controlType.value === 'CHECKBOX'
    ? isCheckboxSelected(optionValue)
    : isRadioSelected(optionValue)
}

function tagClass(tagType: string | null | undefined): string {
  if (tagType != null && ALLOWED_TAG_TYPES.has(tagType)) {
    return `option-tag--${tagType}`
  }
  return 'option-tag--default'
}

// ---- INTEGER ----
const integerCanonical = computed(() => {
  if (controlType.value !== 'INTEGER' || !validation.value.ok) {
    return null
  }
  return Number(validation.value.canonical)
})
const canDecrement = computed(
  () => integerCanonical.value !== null && integerCanonical.value - 100 >= 100,
)
const canIncrement = computed(
  () => integerCanonical.value !== null && integerCanonical.value + 100 <= 500,
)

function stepInteger(delta: -1 | 1) {
  if (props.disabled) {
    return
  }
  const current = integerCanonical.value
  if (current === null) {
    return
  }
  const next = current + delta * 100
  if (next < 100 || next > 500) {
    return
  }
  emit('update:value', String(next))
}

function onIntegerInput(event: Event) {
  if (props.disabled) {
    return
  }
  emit('update:value', (event.target as HTMLInputElement).value)
}
</script>

<style scoped>
.config-value-editor {
  width: 100%;
  min-width: 0;
}

.raw-value {
  display: block;
  width: 100%;
  max-width: 400px;
  padding: 4px 10px;
  box-sizing: border-box;
  border: 1px solid #e2e8f0;
  border-radius: 6px;
  background: #f8fafc;
  color: #334155;
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, 'Liberation Mono', monospace;
  font-size: 13px;
  line-height: 1.5;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  word-break: break-word;
  cursor: default;
  outline: none;
}

.raw-value:focus-visible {
  border-color: #2563eb;
  box-shadow: 0 0 0 2px rgba(37, 99, 235, 0.2);
}

/* ---- SWITCH ---- */
.switch-control {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 4px 8px 4px 4px;
  border: 1px solid transparent;
  border-radius: 999px;
  background: #fff;
  color: #334155;
  font-size: 13px;
  cursor: pointer;
  outline: none;
}

.switch-control:focus-visible {
  border-color: #2563eb;
  box-shadow: 0 0 0 2px rgba(37, 99, 235, 0.22);
}

.switch-control:disabled {
  opacity: 0.6;
  cursor: not-allowed;
}

.switch-track {
  position: relative;
  flex: 0 0 auto;
  width: 36px;
  height: 20px;
  border-radius: 999px;
  background: #cbd5e1;
  transition: background-color 0.15s;
}

.switch-thumb {
  position: absolute;
  top: 2px;
  left: 2px;
  width: 16px;
  height: 16px;
  border-radius: 50%;
  background: #fff;
  box-shadow: 0 1px 2px rgba(15, 23, 42, 0.2);
  transition: transform 0.15s;
}

.switch-control.is-on .switch-track {
  background: #2563eb;
}

.switch-control.is-on .switch-thumb {
  transform: translateX(16px);
}

.switch-control.is-invalid {
  border-color: #fbbf24;
  background: #fffbeb;
  color: #92400e;
}

.switch-control.is-invalid .switch-track {
  background: repeating-linear-gradient(45deg, #fde68a, #fde68a 4px, #fef3c7 4px, #fef3c7 8px);
}

.switch-control.is-invalid .switch-thumb {
  transform: translateX(8px);
  background: #fff7ed;
  border: 1px solid #d97706;
  box-sizing: border-box;
}

/* ---- RADIO / CHECKBOX ---- */
.option-grid {
  display: grid;
  align-items: stretch;
  gap: 8px;
  width: 100%;
  min-width: 0;
}

.option-grid--two {
  grid-template-columns: repeat(2, minmax(0, 1fr));
}

.option-grid--three {
  grid-template-columns: repeat(3, minmax(0, 1fr));
}

.option-card {
  position: relative;
  display: grid;
  grid-template-columns: 14px minmax(0, 1fr);
  grid-template-areas:
    'mark top'
    '. desc';
  column-gap: 8px;
  row-gap: 4px;
  align-items: center;
  min-width: 0;
  padding: 12px 14px;
  border: 1px solid #e2e8f0;
  border-radius: 8px;
  background: #fff;
  cursor: pointer;
  outline: none;
  transition: border-color 0.15s, background-color 0.15s;
}

.option-card:hover {
  border-color: #94a3b8;
}

.option-card.is-selected {
  border-color: #2563eb;
  background: #eff6ff;
}

.option-card.is-selected.is-caution-selected {
  border-color: #d97706;
  background: #fffbeb;
}

.option-card.is-disabled {
  opacity: 0.7;
  cursor: not-allowed;
}

.option-card:focus-within {
  outline: 2px solid #2563eb;
  outline-offset: 2px;
}

.option-card.is-caution-selected:focus-within {
  outline-color: #d97706;
}

.option-input {
  position: absolute;
  width: 1px;
  height: 1px;
  margin: -1px;
  padding: 0;
  border: 0;
  clip: rect(0 0 0 0);
  clip-path: inset(50%);
  overflow: hidden;
  white-space: nowrap;
}

.option-mark {
  grid-area: mark;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 14px;
  height: 14px;
  box-sizing: border-box;
  border: 1px solid #94a3b8;
  background: #fff;
}

.option-mark--radio {
  border-radius: 50%;
}

.option-mark--checkbox {
  border-radius: 3px;
}

.option-card.is-selected .option-mark--radio {
  border-color: #2563eb;
}

.option-card.is-selected .option-mark--radio::after {
  content: '';
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #2563eb;
}

.option-card.is-selected.is-caution-selected .option-mark--radio {
  border-color: #d97706;
}

.option-card.is-selected.is-caution-selected .option-mark--radio::after {
  background: #d97706;
}

.option-card.is-selected .option-mark--checkbox {
  border-color: #2563eb;
  background: #2563eb;
}

.option-card.is-selected .option-mark--checkbox::after {
  content: '✓';
  color: #fff;
  font-size: 10px;
  font-weight: 700;
  line-height: 1;
}

.option-card.is-selected.is-caution-selected .option-mark--checkbox {
  border-color: #d97706;
  background: #d97706;
}

.option-top {
  grid-area: top;
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
  min-width: 0;
}

.option-label {
  min-width: 0;
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, 'Liberation Mono', monospace;
  font-size: 14px;
  font-weight: 600;
  color: #0f172a;
  overflow-wrap: anywhere;
}

.option-tag {
  display: inline-flex;
  align-items: center;
  max-width: 100%;
  padding: 1px 6px;
  box-sizing: border-box;
  border: 1px solid transparent;
  border-radius: 999px;
  font-size: 12px;
  line-height: 1.5;
  white-space: normal;
  overflow-wrap: anywhere;
  word-break: break-word;
}

.option-tag--success {
  color: #065f46;
  background: #ecfdf5;
  border-color: #a7f3d0;
}

.option-tag--warning {
  color: #92400e;
  background: #fffbeb;
  border-color: #fde68a;
}

.option-tag--danger {
  color: #991b1b;
  background: #fef2f2;
  border-color: #fecaca;
}

.option-tag--info {
  color: #1e40af;
  background: #eff6ff;
  border-color: #bfdbfe;
}

.option-tag--default {
  color: #334155;
  background: #f1f5f9;
  border-color: #cbd5e1;
}

.option-desc {
  grid-area: desc;
  font-size: 14px;
  line-height: 1.5;
  color: #64748b;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

/* ---- INTEGER：约 180px 的连体步进器，输入居中 14px ---- */
.integer-editor {
  display: flex;
  align-items: stretch;
  width: 180px;
  max-width: 100%;
  gap: 0;
  min-width: 0;
}

.integer-input {
  flex: 1 1 auto;
  width: auto;
  min-width: 0;
  height: 32px;
  padding: 0 8px;
  box-sizing: border-box;
  border: 1px solid #cbd5e1;
  border-left: none;
  border-right: none;
  border-radius: 0;
  background: #fff;
  color: #0f172a;
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, 'Liberation Mono', monospace;
  font-size: 14px;
  text-align: center;
  outline: none;
}

.integer-input:focus-visible {
  position: relative;
  z-index: 1;
  border-color: #2563eb;
  box-shadow: 0 0 0 2px rgba(37, 99, 235, 0.2);
}

.integer-input:disabled {
  background: #f1f5f9;
  color: #94a3b8;
  cursor: not-allowed;
}

.integer-step {
  flex: 0 0 auto;
  width: 36px;
  height: 32px;
  padding: 0;
  border: 1px solid #cbd5e1;
  border-radius: 0;
  background: #fff;
  color: #334155;
  font-size: 16px;
  line-height: 1;
  cursor: pointer;
  outline: none;
}

.integer-step--minus {
  border-radius: 6px 0 0 6px;
}

.integer-step--plus {
  border-radius: 0 6px 6px 0;
}

.integer-step:focus-visible {
  position: relative;
  z-index: 1;
  border-color: #2563eb;
  box-shadow: 0 0 0 2px rgba(37, 99, 235, 0.2);
}

.integer-step:disabled {
  color: #cbd5e1;
  background: #f8fafc;
  cursor: not-allowed;
}

.invalid-hint {
  margin-top: 6px;
  font-size: 12px;
  line-height: 1.5;
  color: #dc2626;
  overflow-wrap: anywhere;
}

.unknown-tokens {
  margin-top: 4px;
  font-size: 12px;
  line-height: 1.5;
  color: #b45309;
  overflow-wrap: anywhere;
}

.invalid-raw {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  gap: 6px;
  margin-top: 6px;
  min-width: 0;
}

.invalid-raw-label {
  flex: 0 0 auto;
  font-size: 12px;
  line-height: 1.5;
  color: #64748b;
}

.invalid-raw-value {
  display: inline-block;
  max-width: 100%;
  min-width: 0;
  padding: 2px 8px;
  box-sizing: border-box;
  border: 1px solid #fde68a;
  border-radius: 6px;
  background: #fffbeb;
  color: #92400e;
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, 'Liberation Mono', monospace;
  font-size: 12px;
  line-height: 1.5;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  word-break: break-word;
}

.invalid-raw-value.is-empty {
  border-color: #e2e8f0;
  background: #f8fafc;
  color: #64748b;
  font-family: inherit;
}

.invalid-raw-note {
  flex: 0 0 auto;
  font-size: 12px;
  line-height: 1.5;
  color: #b45309;
}

@container server-config (max-width: 640px) {
  .option-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
