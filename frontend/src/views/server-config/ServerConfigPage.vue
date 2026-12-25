<template>
  <div ref="pageRoot" class="server-config-page">
    <!-- 首次加载 -->
    <div
      v-if="loading && !page && !definitionErrors && !loadError"
      class="page-state loading-state"
    >
      <el-icon class="is-loading" :size="22"><Loading /></el-icon>
      <p>正在加载中心端配置…</p>
    </div>

    <!-- 40212 控件定义错误：整页阻断，隐藏摘要、分类、正常项与底栏 -->
    <template v-else-if="definitionErrors">
      <section class="definition-error-page" role="alert">
        <div class="definition-error-card">
          <div class="definition-error-head">
            <el-icon class="definition-error-icon" :size="24"><WarningFilled /></el-icon>
            <div class="definition-error-heading">
              <h2 class="definition-error-title">中心端配置加载失败</h2>
              <p class="definition-error-desc">
                请检查 CDC_SERVER_CONFIG 表的 CONTROL_CONFIG 字段，修复后重新加载。
              </p>
            </div>
          </div>

          <div v-if="savedBeforeDefinitionError" class="definition-saved-notice">
            修改已保存，最新配置加载失败。
          </div>
          <div v-if="definitionRetryFailure" class="definition-retry-error">
            重新加载失败：{{ definitionRetryFailure }}
          </div>

          <ul class="definition-error-list">
            <li
              v-for="(err, idx) in definitionErrors"
              :key="`${err.idServerConfig}-${idx}`"
              class="definition-error-item"
            >
              <div class="definition-error-meta">
                <span class="definition-error-id">{{ err.idServerConfig }}</span>
                <span class="definition-error-name">{{ err.displayName }}</span>
              </div>
              <ul class="definition-error-reasons">
                <li
                  v-for="(reason, rIdx) in err.reasons"
                  :key="rIdx"
                  class="definition-error-reason"
                >
                  {{ reason }}
                </li>
              </ul>
            </li>
          </ul>

          <div class="definition-error-actions">
            <el-button
              type="primary"
              class="retry-load-btn app-primary-button"
              :disabled="loading"
              :loading="loading"
              @click="reloadAfterDefinitionError"
            >
              重新加载
            </el-button>
          </div>
        </div>
      </section>
    </template>

    <!-- 中心端未注册（40210） -->
    <div v-else-if="loadError && loadError.code === 40210" class="page-state">
      <el-icon class="state-icon"><WarningFilled /></el-icon>
      <p class="state-text">中心端尚未注册</p>
      <p class="state-desc">请先启动 sync-server，使唯一中心端完成注册后再查看配置。</p>
    </div>

    <!-- 检测到多个中心端（40211） -->
    <div v-else-if="loadError && loadError.code === 40211" class="page-state">
      <el-icon class="state-icon"><WarningFilled /></el-icon>
      <p class="state-text">检测到多个中心端</p>
      <p class="state-desc">当前功能仅支持唯一中心端，请联系管理员确认中心端部署情况。</p>
    </div>

    <!-- 普通加载失败（网络/其他业务错误） -->
    <div v-else-if="loadError && !page" class="page-state">
      <el-icon class="state-icon"><WarningFilled /></el-icon>
      <p class="state-text">配置加载失败</p>
      <p class="state-desc">{{ loadError.message }}</p>
      <el-button
        size="small"
        type="primary"
        class="retry-load-btn app-primary-button"
        @click="loadPage"
      >
        重试
      </el-button>
    </div>

    <!-- 正常页面 -->
    <template v-else-if="page">
      <!-- 摘要 -->
      <header class="summary-card">
        <div class="summary-left">
          <h1 class="summary-title">中心端参数配置</h1>
          <span v-if="dirtyCount > 0" class="summary-dirty-pill">
            {{ dirtyCount }} 项未保存
          </span>
        </div>
        <div class="summary-meta">
          <span class="meta-item meta-id">
            <span class="meta-label">中心端 ID</span>
            <code class="server-id">{{ page.serverId }}</code>
          </span>
          <span class="meta-item">共 <strong class="meta-num">{{ totalCount }}</strong> 项</span>
          <span class="meta-item">可编辑 <strong class="meta-num">{{ editableCount }}</strong> 项</span>
          <span class="meta-item">只读 <strong class="meta-num">{{ readonlyCount }}</strong> 项</span>
        </div>
      </header>

      <div class="page-alerts">
        <!-- 保存成功但重载失败：保持锁定，仅可重试 GET -->
        <div v-if="reloadFailedAfterSave" class="save-reload-error" role="alert">
          <span class="save-reload-text">
            修改已保存，最新配置加载失败，请重试加载{{
              reloadFailedMessage ? `：${reloadFailedMessage}` : ''
            }}
          </span>
          <el-button
            size="small"
            class="retry-load-btn"
            :disabled="loading"
            :loading="loading"
            @click="reloadAfterSave"
          >
            重试加载
          </el-button>
        </div>

        <!-- 保存失败：保留编辑 -->
        <div v-if="saveError" class="save-error" role="alert">
          保存失败：{{ saveError }}
        </div>

        <!-- 全页实际变更超过单次保存上限 -->
        <div v-if="saveLimitExceeded" class="save-limit-warning" role="alert">
          当前有 {{ dirtyCount }} 项配置变更，超过单次保存上限 {{ MAX_SAVE_ITEMS }} 项，请减少修改后再保存。
        </div>
      </div>

      <!-- 正常空配置 -->
      <div v-if="!currentGroup" class="empty-config-card">
        <p class="empty-config-text">暂无配置项</p>
      </div>

      <!-- 分类导航 + 当前组 -->
      <div v-else class="config-workspace">
        <nav class="category-nav" aria-label="配置分类">
          <div class="nav-title">配置分类</div>
          <div class="nav-list">
            <button
              v-for="group in groups"
              :key="group.categoryId"
              type="button"
              class="category-nav-item"
              :class="[
                categoryClass(group.categoryId),
                { 'is-active': group.categoryId === activeCategoryId },
              ]"
              :disabled="controlsDisabled"
              :aria-current="group.categoryId === activeCategoryId ? 'true' : undefined"
              @click="selectCategory(group.categoryId)"
            >
              <span class="nav-name">{{ group.categoryName }}</span>
              <span class="nav-meta">
                <span class="nav-dirty-slot" :class="dirtySlotClass(group.items.length)">
                  <span
                    v-if="group.dirtyCount > 0"
                    class="nav-dirty"
                    :title="`${group.dirtyCount} 项未保存`"
                    :aria-label="`${group.dirtyCount} 项未保存`"
                  >{{ group.dirtyCount }}</span>
                </span>
                <span class="nav-error-slot">
                  <span
                    v-if="group.invalidCount > 0"
                    class="nav-error"
                    :title="`${group.invalidCount} 项配置值无效`"
                    :aria-label="`${group.invalidCount} 项配置值无效`"
                  >
                    <el-icon :size="13"><WarningFilled /></el-icon>
                  </span>
                </span>
                <span
                  class="nav-count"
                  :title="`共 ${group.items.length} 项`"
                  :aria-label="`共 ${group.items.length} 项`"
                >{{ group.items.length }}</span>
              </span>
            </button>
          </div>
        </nav>

        <section class="category-panel" :class="categoryClass(currentGroup.categoryId)">
          <header class="category-header">
            <div class="category-header-left">
              <h2 class="category-title">{{ currentGroup.categoryName }}</h2>
              <span v-if="currentGroup.dirtyCount > 0" class="group-dirty">
                {{ currentGroup.dirtyCount }} 项未保存
              </span>
            </div>
            <span class="category-count">{{ currentGroup.items.length }} 项</span>
          </header>

          <div class="config-rows">
            <div
              v-for="row in currentGroup.items"
              :key="row.idServerConfig"
              class="config-row"
              :class="{
                'is-dirty': isRowDirty(row),
                'is-card-row': isCardRow(row),
              }"
              :data-row-id="row.idServerConfig"
            >
              <div class="row-body">
                <div class="row-title-line">
                  <span class="item-name row-title">{{ resolveDisplayName(row) }}</span>
                  <span v-if="!isRowEditable(row)" class="row-tag row-tag--readonly">
                    只读
                  </span>
                  <span v-else-if="isRowDirty(row)" class="row-tag row-tag--dirty">
                    已修改
                  </span>
                  <el-tooltip
                    v-if="!isBlank(row.configKey)"
                    :content="`配置Key：${row.configKey}`"
                    placement="top"
                    :trigger="['hover', 'focus']"
                  >
                    <span class="key-icon" tabindex="0" aria-label="配置Key 信息">
                      <el-icon :size="14"><InfoFilled /></el-icon>
                    </span>
                  </el-tooltip>
                </div>
                <p v-if="resolveDisplayDescription(row)" class="row-desc">
                  {{ resolveDisplayDescription(row) }}
                </p>
              </div>

              <div class="row-control" :class="{ 'row-control--full': isCardRow(row) }">
                <ConfigValueEditor
                  :item="row"
                  :value="rowValue(row)"
                  :disabled="controlsDisabled"
                  @update:value="onEdit(row.idServerConfig, $event)"
                />
              </div>
            </div>
          </div>
        </section>
      </div>

      <!-- 吸底操作栏 -->
      <footer class="page-footer" role="region" aria-label="保存操作">
        <div class="footer-left">
          <button
            v-if="invalidCount > 0"
            type="button"
            class="invalid-locate"
            @click="locateFirstError"
          >
            <el-icon :size="14"><WarningFilled /></el-icon>
            共 {{ invalidCount }} 项配置值无效，定位错误
          </button>
          <span v-else class="footer-status">
            {{ dirtyCount > 0 ? `有 ${dirtyCount} 项配置未保存` : '暂无未保存的修改' }}
          </span>
        </div>
        <div class="footer-actions">
          <el-button class="revert-btn" :disabled="!canRevert" @click="revert">
            撤销修改
          </el-button>
          <el-button
            type="primary"
            class="save-btn app-primary-button"
            :disabled="!canSave"
            :loading="saving"
            @click="openConfirm"
          >
            {{ saving ? '保存中…' : '保存全部' }}
          </el-button>
        </div>
      </footer>
    </template>

    <SaveConfirmDialog
      v-if="page && !definitionErrors"
      :visible="confirmVisible"
      :changes="changes"
      :saving="saving"
      @update:visible="onConfirmVisibleChange"
      @confirm="doSave"
    />
  </div>
</template>

<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { InfoFilled, Loading, WarningFilled } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import '@/styles/buttons/app-primary-button.css'
import { fetchServerConfigPage, saveServerConfig } from '@/api/serverConfig'
import type {
  ServerConfigItemVO,
  ServerConfigLoadErrorVO,
  ServerConfigPageVO,
} from '@/types/serverConfig'
import ConfigValueEditor from './ConfigValueEditor.vue'
import SaveConfirmDialog from './SaveConfirmDialog.vue'
import {
  MAX_SAVE_ITEMS,
  createRequestSequence,
  exceedsSaveLimit,
  expectedControlType,
  groupConfigItems,
  isBlank,
  isItemEditable,
  resolveDisplayDescription,
  resolveDisplayName,
  validateAndNormalize,
} from './configRules'
import type { ConfigCategoryGroup } from './configRules'
import type { SaveChange } from './types'

interface RowState {
  editable: boolean
  dirty: boolean
  invalid: boolean
  value: string
  canonical: string | null
}

interface CategoryGroupView extends ConfigCategoryGroup {
  dirtyCount: number
  invalidCount: number
}

const pageRoot = ref<HTMLElement | null>(null)

const page = ref<ServerConfigPageVO | null>(null)
const loading = ref(false)
const loadError = ref<{ code: number; message: string } | null>(null)
const definitionErrors = ref<ServerConfigLoadErrorVO[] | null>(null)
const definitionRetryFailure = ref('')
const savedBeforeDefinitionError = ref(false)

/** 未保存输入，按 idServerConfig 字符串精确索引；仅保存与原始值不等价的输入。 */
const edits = ref<Map<string, string>>(new Map())
const currentCategoryId = ref<string | null>(null)

const saving = ref(false)
const saveError = ref('')
const reloadFailedAfterSave = ref(false)
const reloadFailedMessage = ref('')
const confirmVisible = ref(false)

const requestSequence = createRequestSequence()

const categories = computed(() => page.value?.categories ?? [])
const items = computed(() => page.value?.items ?? [])

function sameValue(item: ServerConfigItemVO, edit: string): boolean {
  const cEdit = canonicalOrNullFor(item.configKey, edit)
  const cRaw = canonicalOrNullFor(item.configKey, item.configValue)
  if (cEdit !== null && cRaw !== null) {
    return cEdit === cRaw
  }
  return edit === (item.configValue ?? '')
}

function canonicalOrNullFor(
  configKey: string | null | undefined,
  value: string | null | undefined,
): string | null {
  const result = validateAndNormalize(configKey, value)
  return result.ok ? (result.canonical as string) : null
}

const rowStates = computed<Map<string, RowState>>(() => {
  const map = new Map<string, RowState>()
  for (const item of items.value) {
    const id = String(item.idServerConfig)
    const editable = isItemEditable(item)
    const edit = edits.value.get(id)
    const value = editable
      ? edit ?? item.configValue ?? ''
      : item.configValue ?? ''
    const validation = validateAndNormalize(item.configKey, value)
    const dirty = editable && edit !== undefined && !sameValue(item, edit)
    const invalid = editable && !validation.ok
    map.set(id, {
      editable,
      dirty,
      invalid,
      value,
      canonical: validation.ok ? (validation.canonical as string) : null,
    })
  }
  return map
})

function stateFor(item: ServerConfigItemVO): RowState | undefined {
  return rowStates.value.get(String(item.idServerConfig))
}

function isRowEditable(item: ServerConfigItemVO): boolean {
  return stateFor(item)?.editable === true
}

function isRowDirty(item: ServerConfigItemVO): boolean {
  return stateFor(item)?.dirty === true
}

function isCardRow(item: ServerConfigItemVO): boolean {
  const state = stateFor(item)
  if (!state?.editable) {
    return false
  }
  const type = expectedControlType(item.configKey)
  return type === 'RADIO' || type === 'CHECKBOX'
}

function rowValue(item: ServerConfigItemVO): string {
  const state = stateFor(item)
  return state ? state.value : item.configValue ?? ''
}

const groups = computed<CategoryGroupView[]>(() =>
  groupConfigItems(categories.value, items.value).map((group) => {
    let dirtyCount = 0
    let invalidCount = 0
    for (const item of group.items) {
      const state = stateFor(item)
      if (state?.dirty) {
        dirtyCount += 1
      }
      if (state?.invalid) {
        invalidCount += 1
      }
    }
    return { ...group, dirtyCount, invalidCount }
  }),
)

const activeCategoryId = computed<string | null>(() => {
  const list = groups.value
  if (
    currentCategoryId.value !== null &&
    list.some((group) => group.categoryId === currentCategoryId.value)
  ) {
    return currentCategoryId.value
  }
  return list[0]?.categoryId ?? null
})

const currentGroup = computed<CategoryGroupView | null>(
  () => groups.value.find((group) => group.categoryId === activeCategoryId.value) ?? null,
)

const orderedItems = computed<ServerConfigItemVO[]>(() =>
  groups.value.flatMap((group) => group.items),
)

const dirtyRows = computed<ServerConfigItemVO[]>(() =>
  orderedItems.value.filter((item) => isRowDirty(item)),
)

const totalCount = computed(() => items.value.length)
const dirtyCount = computed(() => dirtyRows.value.length)
const editableCount = computed(
  () => items.value.filter((item) => isRowEditable(item)).length,
)
const readonlyCount = computed(() => totalCount.value - editableCount.value)
const invalidCount = computed(
  () => orderedItems.value.filter((item) => stateFor(item)?.invalid).length,
)

const controlsDisabled = computed(
  () => saving.value || reloadFailedAfterSave.value || loading.value,
)

const canRevert = computed(
  () =>
    dirtyCount.value > 0 &&
    !saving.value &&
    !reloadFailedAfterSave.value &&
    !loading.value,
)

const saveLimitExceeded = computed(() => exceedsSaveLimit(dirtyCount.value))

const canSave = computed(
  () =>
    dirtyCount.value > 0 &&
    invalidCount.value === 0 &&
    !saveLimitExceeded.value &&
    !saving.value &&
    !reloadFailedAfterSave.value &&
    !loading.value,
)

const changes = computed<SaveChange[]>(() =>
  dirtyRows.value.map((item) => {
    const id = String(item.idServerConfig)
    const state = stateFor(item)
    const edit = edits.value.get(id) ?? item.configValue ?? ''
    return {
      idServerConfig: item.idServerConfig,
      displayName: resolveDisplayName(item),
      configKey: item.configKey ?? null,
      fromRaw: item.configValue ?? '',
      toValue: state?.canonical ?? edit,
    }
  }),
)

function dirtySlotClass(total: number): string {
  const digits = Math.min(Math.max(String(total).length, 1), 4)
  return `nav-dirty-slot--d${digits}`
}

function categoryClass(categoryId: string | null | undefined): string {
  switch (categoryId) {
    case 'KAFKA':
    case 'PERFORMANCE':
    case 'STORAGE':
    case 'DDL':
    case 'OTHER':
      return `category--${categoryId}`
    default:
      return 'category--OTHER'
  }
}

function selectCategory(categoryId: string) {
  if (controlsDisabled.value) {
    return
  }
  if (!groups.value.some((group) => group.categoryId === categoryId)) {
    return
  }
  currentCategoryId.value = categoryId
}

function onEdit(id: string, value: string) {
  if (saving.value || reloadFailedAfterSave.value || loading.value || definitionErrors.value) {
    return
  }
  const item = items.value.find((row) => row.idServerConfig === id)
  if (!item || !isItemEditable(item)) {
    return
  }
  const key = String(item.idServerConfig)
  if (sameValue(item, value)) {
    edits.value.delete(key)
  } else {
    edits.value.set(key, value)
  }
}

function revert() {
  if (!canRevert.value) {
    return
  }
  edits.value.clear()
}

function openConfirm() {
  if (!canSave.value) {
    return
  }
  confirmVisible.value = true
}

function onConfirmVisibleChange(visible: boolean) {
  if (saving.value && !visible) {
    return
  }
  confirmVisible.value = visible
}

function applyPageData(data: ServerConfigPageVO, preserveCategory: boolean) {
  const nextGroups = groupConfigItems(data.categories ?? [], data.items ?? [])
  const previousId = currentCategoryId.value
  const keepPrevious =
    preserveCategory &&
    previousId !== null &&
    nextGroups.some((group) => group.categoryId === previousId)
  page.value = data
  edits.value.clear()
  loadError.value = null
  definitionErrors.value = null
  definitionRetryFailure.value = ''
  savedBeforeDefinitionError.value = false
  reloadFailedAfterSave.value = false
  reloadFailedMessage.value = ''
  saveError.value = ''
  confirmVisible.value = false
  currentCategoryId.value = keepPrevious ? previousId : nextGroups[0]?.categoryId ?? null
}

function showDefinitionErrors(errors: ServerConfigLoadErrorVO[], afterSave: boolean) {
  page.value = null
  edits.value.clear()
  currentCategoryId.value = null
  confirmVisible.value = false
  saveError.value = ''
  reloadFailedAfterSave.value = false
  reloadFailedMessage.value = ''
  loadError.value = null
  definitionRetryFailure.value = ''
  definitionErrors.value = errors
  savedBeforeDefinitionError.value = afterSave
}

function clearLoadedState() {
  page.value = null
  edits.value.clear()
  currentCategoryId.value = null
  definitionErrors.value = null
  definitionRetryFailure.value = ''
  savedBeforeDefinitionError.value = false
  reloadFailedAfterSave.value = false
  reloadFailedMessage.value = ''
  saveError.value = ''
  confirmVisible.value = false
}

async function loadPage() {
  if (loading.value) {
    return
  }
  const seq = requestSequence.begin()
  loading.value = true
  confirmVisible.value = false
  loadError.value = null
  saveError.value = ''
  try {
    const res = await fetchServerConfigPage()
    if (!requestSequence.isCurrent(seq)) {
      return
    }
    if (res.kind === 'success') {
      applyPageData(res.data, false)
    } else if (res.kind === 'controlConfigInvalid') {
      showDefinitionErrors(res.errors, false)
    } else {
      clearLoadedState()
      loadError.value = { code: res.code, message: res.message || '加载失败' }
    }
  } catch (e) {
    if (!requestSequence.isCurrent(seq)) {
      return
    }
    clearLoadedState()
    loadError.value = { code: 0, message: resolveHttpMessage(e) }
  } finally {
    if (requestSequence.isCurrent(seq)) {
      loading.value = false
    }
  }
}

async function reloadAfterSave() {
  if (loading.value) {
    return
  }
  const seq = requestSequence.begin()
  loading.value = true
  saveError.value = ''
  try {
    const res = await fetchServerConfigPage()
    if (!requestSequence.isCurrent(seq)) {
      return
    }
    if (res.kind === 'success') {
      applyPageData(res.data, true)
    } else if (res.kind === 'controlConfigInvalid') {
      showDefinitionErrors(res.errors, true)
    } else {
      reloadFailedAfterSave.value = true
      reloadFailedMessage.value = res.message || '加载失败'
    }
  } catch (e) {
    if (!requestSequence.isCurrent(seq)) {
      return
    }
    reloadFailedAfterSave.value = true
    reloadFailedMessage.value = resolveHttpMessage(e)
  } finally {
    if (requestSequence.isCurrent(seq)) {
      loading.value = false
    }
  }
}

async function reloadAfterDefinitionError() {
  if (loading.value) {
    return
  }
  const seq = requestSequence.begin()
  loading.value = true
  definitionRetryFailure.value = ''
  try {
    const res = await fetchServerConfigPage()
    if (!requestSequence.isCurrent(seq)) {
      return
    }
    if (res.kind === 'success') {
      applyPageData(res.data, false)
    } else if (res.kind === 'controlConfigInvalid') {
      definitionErrors.value = res.errors
    } else {
      definitionRetryFailure.value = res.message || '加载失败'
    }
  } catch (e) {
    if (!requestSequence.isCurrent(seq)) {
      return
    }
    definitionRetryFailure.value = resolveHttpMessage(e)
  } finally {
    if (requestSequence.isCurrent(seq)) {
      loading.value = false
    }
  }
}

async function doSave() {
  if (saving.value || !canSave.value) {
    return
  }
  const payload = dirtyRows.value.map((item) => {
    const state = stateFor(item)
    const id = String(item.idServerConfig)
    const edit = edits.value.get(id) ?? item.configValue ?? ''
    return {
      idServerConfig: item.idServerConfig,
      configValue: state?.canonical ?? edit,
    }
  })
  if (payload.length === 0 || exceedsSaveLimit(payload.length)) {
    confirmVisible.value = false
    return
  }
  saving.value = true
  saveError.value = ''
  try {
    const res = await saveServerConfig({ items: payload })
    if (res.code === 200) {
      ElMessage.success('保存成功')
      edits.value.clear()
      confirmVisible.value = false
      await reloadAfterSave()
    } else {
      confirmVisible.value = false
      saveError.value = res.message || '保存失败，请稍后重试'
    }
  } catch (e) {
    confirmVisible.value = false
    saveError.value = resolveHttpMessage(e)
  } finally {
    saving.value = false
  }
}

async function locateFirstError() {
  const targetGroup = groups.value.find((group) => group.invalidCount > 0)
  if (!targetGroup) {
    return
  }
  if (activeCategoryId.value !== targetGroup.categoryId) {
    currentCategoryId.value = targetGroup.categoryId
  }
  await nextTick()
  const firstInvalid = targetGroup.items.find((item) => stateFor(item)?.invalid)
  if (!firstInvalid) {
    return
  }
  const rows = pageRoot.value?.querySelectorAll<HTMLElement>('.config-row') ?? []
  let targetRow: HTMLElement | null = null
  for (const row of Array.from(rows)) {
    if (row.dataset.rowId === String(firstInvalid.idServerConfig)) {
      targetRow = row
      break
    }
  }
  if (!targetRow) {
    return
  }
  const focusTarget =
    targetRow.querySelector<HTMLElement>('[data-editor-focus]:not([disabled])') ?? targetRow
  if (typeof focusTarget.scrollIntoView === 'function') {
    focusTarget.scrollIntoView({ block: 'center', behavior: 'smooth' })
  }
  focusTarget.focus()
}

function resolveHttpMessage(e: unknown): string {
  return e instanceof Error && e.message ? e.message : '网络请求失败'
}

onMounted(() => {
  loadPage()
})

onBeforeUnmount(() => {
  requestSequence.invalidate()
})
</script>

<style scoped>
/* P01：仅当前页存在时把系统白卡设为纵向 flex，使短页吸底栏贴齐卡片底部内边距；
   页面切走后 :has 不再命中，不向其他页面外溢。 */
:global(.content-card:has(> .server-config-page)) {
  display: flex;
  flex-direction: column;
}

.server-config-page {
  container-type: inline-size;
  container-name: server-config;
  display: flex;
  flex-direction: column;
  flex: 1 0 auto;
  gap: 20px;
  min-width: 0;
  min-height: 0;
}

/* ---- 状态页 ---- */
.page-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 80px 0;
  gap: 8px;
  color: #909399;
}

.state-icon {
  font-size: 26px;
  color: #f56c6c;
}

.state-text {
  margin: 0;
  font-size: 15px;
  font-weight: 600;
  color: #303133;
}

.state-desc {
  margin: 0;
  font-size: 13px;
  color: #606266;
  text-align: center;
  overflow-wrap: anywhere;
}

/* ---- 40212 定义错误整页阻断 ---- */
.definition-error-page {
  min-width: 0;
}

.definition-error-card {
  padding: 24px;
  background: #fff;
  border: 1px solid #e2e8f0;
  border-radius: 12px;
  box-shadow: 0 1px 2px rgba(15, 23, 42, 0.04);
  min-width: 0;
}

.definition-error-head {
  display: flex;
  align-items: flex-start;
  gap: 12px;
  min-width: 0;
}

.definition-error-icon {
  flex: 0 0 auto;
  color: #dc2626;
  margin-top: 2px;
}

.definition-error-heading {
  min-width: 0;
}

.definition-error-title {
  margin: 0;
  font-size: 17px;
  font-weight: 600;
  color: #0f172a;
  line-height: 1.4;
  overflow-wrap: anywhere;
}

.definition-error-desc {
  margin: 6px 0 0;
  font-size: 13px;
  line-height: 1.6;
  color: #475569;
  overflow-wrap: anywhere;
}

.definition-saved-notice {
  margin-top: 12px;
  padding: 8px 12px;
  border: 1px solid #bfdbfe;
  border-radius: 8px;
  background: #eff6ff;
  color: #1e40af;
  font-size: 13px;
  line-height: 1.5;
  overflow-wrap: anywhere;
}

.definition-retry-error {
  margin-top: 12px;
  padding: 8px 12px;
  border: 1px solid #fecaca;
  border-radius: 8px;
  background: #fef2f2;
  color: #991b1b;
  font-size: 13px;
  line-height: 1.5;
  overflow-wrap: anywhere;
}

.definition-error-list {
  list-style: none;
  margin: 16px 0 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 10px;
  min-width: 0;
}

.definition-error-item {
  padding: 10px 12px;
  border: 1px solid #e2e8f0;
  border-radius: 8px;
  background: #f8fafc;
  min-width: 0;
}

.definition-error-meta {
  display: flex;
  align-items: flex-start;
  flex-wrap: wrap;
  gap: 8px;
  min-width: 0;
}

.definition-error-id {
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, 'Liberation Mono', monospace;
  font-size: 12px;
  color: #475569;
  overflow-wrap: anywhere;
  word-break: break-all;
}

.definition-error-name {
  font-size: 13px;
  font-weight: 600;
  color: #0f172a;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  word-break: break-word;
}

.definition-error-reasons {
  list-style: none;
  margin: 6px 0 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
}

.definition-error-reason {
  font-size: 12px;
  line-height: 1.5;
  color: #b91c1c;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  word-break: break-word;
}

.definition-error-actions {
  margin-top: 16px;
}

/* ---- 摘要 ---- */
.summary-card {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 12px 16px;
  padding: 16px 20px;
  background: #fff;
  border: 1px solid #e2e8f0;
  border-radius: 12px;
  box-shadow: 0 1px 2px rgba(15, 23, 42, 0.04);
  min-width: 0;
}

.summary-left {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
  min-width: 0;
}

.summary-title {
  margin: 0;
  font-size: 18px;
  font-weight: 600;
  color: #0f172a;
  line-height: 1.4;
}

.summary-dirty-pill {
  display: inline-flex;
  align-items: center;
  padding: 2px 10px;
  border: 1px solid #bfdbfe;
  border-radius: 999px;
  background: #eff6ff;
  color: #1d4ed8;
  font-size: 12px;
  font-weight: 500;
  line-height: 1.5;
  white-space: nowrap;
}

.summary-meta {
  display: flex;
  align-items: center;
  flex-wrap: nowrap;
  gap: 14px;
  font-size: 13px;
  color: #64748b;
  min-width: 0;
}

.meta-item {
  position: relative;
  display: inline-flex;
  align-items: center;
  gap: 6px;
  flex: 0 0 auto;
  min-width: 0;
  white-space: nowrap;
}

.meta-item.meta-id {
  flex: 0 1 auto;
  white-space: normal;
}

.meta-item + .meta-item {
  padding-left: 14px;
}

.meta-item + .meta-item::before {
  content: '';
  position: absolute;
  left: 0;
  top: 50%;
  width: 1px;
  height: 14px;
  background: #e2e8f0;
  transform: translateY(-50%);
}

.meta-num {
  font-weight: 600;
  color: #334155;
}

.server-id {
  display: inline-block;
  max-width: 100%;
  padding: 1px 6px;
  border-radius: 4px;
  background: #f1f5f9;
  color: #475569;
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, 'Liberation Mono', monospace;
  font-size: 12px;
  overflow-wrap: anywhere;
  word-break: break-all;
}

/* ---- 提示条 ---- */
.page-alerts {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.page-alerts:empty {
  display: none;
}

.save-reload-error,
.save-error,
.save-limit-warning {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  padding: 8px 12px;
  border-radius: 8px;
  font-size: 13px;
  line-height: 1.5;
  overflow-wrap: anywhere;
}

.save-reload-error {
  color: #92400e;
  background: #fffbeb;
  border: 1px solid #fde68a;
}

.save-reload-text {
  overflow-wrap: anywhere;
}

.save-error {
  color: #b91c1c;
  background: #fef2f2;
  border: 1px solid #fecaca;
}

.save-limit-warning {
  color: #92400e;
  background: #fffbeb;
  border: 1px solid #fde68a;
}

.retry-load-btn {
  margin-left: auto;
}

/* ---- 空配置 ---- */
.empty-config-card {
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 180px;
  padding: 24px;
  background: #fff;
  border: 1px solid #e2e8f0;
  border-radius: 12px;
  box-shadow: 0 1px 2px rgba(15, 23, 42, 0.04);
}

.empty-config-text {
  margin: 0;
  font-size: 13px;
  color: #64748b;
}

/* ---- 分类导航与当前组 ---- */
.config-workspace {
  display: grid;
  grid-template-columns: 280px minmax(0, 1fr);
  gap: 20px;
  align-items: start;
  min-width: 0;
}

.category-nav {
  position: sticky;
  top: 16px;
  padding: 10px;
  background: #fff;
  border: 1px solid #e2e8f0;
  border-radius: 12px;
  box-shadow: 0 1px 2px rgba(15, 23, 42, 0.04);
  min-width: 0;
  box-sizing: border-box;
}

.nav-title {
  padding: 4px 8px 8px;
  font-size: 13px;
  font-weight: 600;
  color: #64748b;
}

.nav-list {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
}

.category-nav-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  width: 100%;
  min-width: 0;
  min-height: 44px;
  padding: 10px 12px;
  box-sizing: border-box;
  border: 1px solid transparent;
  border-radius: 8px;
  background: transparent;
  color: #475569;
  font-size: 14px;
  font-weight: 500;
  line-height: 1.4;
  text-align: left;
  cursor: pointer;
  outline: none;
}

.category-nav-item:hover:not(:disabled) {
  background: #f8fafc;
}

.category-nav-item:focus-visible {
  outline: 2px solid #2563eb;
  outline-offset: 2px;
}

.category-nav-item:disabled {
  cursor: not-allowed;
  opacity: 0.7;
}

.category-nav-item.is-active {
  background: var(--cat-bg);
  border-color: var(--cat-border);
  color: var(--cat-text);
}

.nav-name {
  min-width: 0;
  flex: 1 1 auto;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  word-break: break-word;
}

.nav-meta {
  flex: 0 0 auto;
  display: inline-grid;
  grid-auto-flow: column;
  align-items: center;
  gap: 6px;
  font-size: 11px;
  font-weight: 400;
}

.nav-dirty-slot {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 0;
}

.nav-dirty-slot--d1 {
  width: 20px;
}

.nav-dirty-slot--d2 {
  width: 28px;
}

.nav-dirty-slot--d3 {
  width: 36px;
}

.nav-dirty-slot--d4 {
  width: 44px;
}

.nav-dirty {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 20px;
  height: 20px;
  padding: 0 6px;
  box-sizing: border-box;
  border-radius: 999px;
  background: #2563eb;
  color: #fff;
  font-size: 11px;
  font-weight: 600;
  line-height: 1;
  white-space: nowrap;
}

.nav-error-slot {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 16px;
}

.nav-error {
  display: inline-flex;
  align-items: center;
  color: #d97706;
}

.nav-count {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 22px;
  padding: 1px 7px;
  border-radius: 999px;
  background: #f1f5f9;
  color: #64748b;
  font-size: 12px;
  line-height: 1.5;
  white-space: nowrap;
}

/* 分类配色（按 categoryId，未知归 OTHER） */
.category--KAFKA {
  --cat-bg: #eff6ff;
  --cat-border: #bfdbfe;
  --cat-text: #1e40af;
  --cat-stripe: #2563eb;
}

.category--PERFORMANCE {
  --cat-bg: #fffbeb;
  --cat-border: #fde68a;
  --cat-text: #92400e;
  --cat-stripe: #d97706;
}

.category--STORAGE {
  --cat-bg: #eef2ff;
  --cat-border: #c7d2fe;
  --cat-text: #3730a3;
  --cat-stripe: #4f46e5;
}

.category--DDL {
  --cat-bg: #ecfdf5;
  --cat-border: #a7f3d0;
  --cat-text: #065f46;
  --cat-stripe: #059669;
}

.category--OTHER {
  --cat-bg: #f1f5f9;
  --cat-border: #cbd5e1;
  --cat-text: #334155;
  --cat-stripe: #64748b;
}

.category-panel {
  min-width: 0;
  background: #fff;
  border: 1px solid #e2e8f0;
  border-radius: 12px;
  box-shadow: 0 1px 2px rgba(15, 23, 42, 0.04);
  overflow: hidden;
}

.category-header {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 8px 12px;
  padding: 14px 24px;
  background: #e6ecf3;
  min-width: 0;
}

.category-header::before {
  content: '';
  position: absolute;
  left: 0;
  top: 0;
  bottom: 0;
  width: 4px;
  background: var(--cat-stripe);
}

.category-header-left {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  min-width: 0;
}

.category-title {
  margin: 0;
  font-size: 17px;
  font-weight: 600;
  color: var(--cat-text);
  line-height: 1.4;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

.group-dirty {
  display: inline-flex;
  align-items: center;
  padding: 1px 8px;
  border-radius: 999px;
  background: #eff6ff;
  border: 1px solid #bfdbfe;
  color: #1d4ed8;
  font-size: 11px;
  font-weight: 500;
  line-height: 1.5;
  white-space: nowrap;
}

.category-count {
  font-size: 12px;
  color: #475569;
  white-space: nowrap;
}

/* ---- 配置行 ---- */
.config-rows {
  min-width: 0;
}

.config-row {
  display: grid;
  grid-template-columns: minmax(0, 58fr) minmax(0, 42fr);
  column-gap: 24px;
  align-items: start;
  padding: 18px 24px;
  border-bottom: 1px solid #f1f5f9;
  min-width: 0;
  box-sizing: border-box;
}

.config-row:last-child {
  border-bottom: none;
}

.config-row.is-dirty {
  background: #f0f7ff;
  box-shadow: inset 3px 0 0 #2563eb;
}

.config-row.is-card-row {
  grid-template-columns: minmax(0, 1fr);
  row-gap: 0;
}

.row-body {
  min-width: 0;
}

.row-title-line {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  min-width: 0;
}

.row-title {
  min-width: 0;
  font-size: 16px;
  font-weight: 600;
  line-height: 1.5;
  color: #0f172a;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  word-break: break-word;
}

.row-tag {
  display: inline-flex;
  align-items: center;
  padding: 1px 6px;
  border-radius: 999px;
  font-size: 11px;
  font-weight: 500;
  line-height: 1.5;
  white-space: nowrap;
}

.row-tag--readonly {
  color: #475569;
  background: #f1f5f9;
  border: 1px solid #e2e8f0;
}

.row-tag--dirty {
  color: #1d4ed8;
  background: #dbeafe;
  border: 1px solid #bfdbfe;
}

.key-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex: 0 0 auto;
  color: #64748b;
  cursor: help;
  border-radius: 4px;
  outline: none;
}

.key-icon:focus-visible {
  outline: 2px solid #2563eb;
  outline-offset: 2px;
}

.row-desc {
  margin: 8px 0 0;
  font-size: 14px;
  font-weight: 400;
  line-height: 1.6;
  color: #64748b;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  word-break: break-word;
}

.row-control {
  width: 100%;
  min-width: 0;
  display: flex;
  align-items: flex-start;
  justify-content: flex-start;
}

.row-control :deep(.config-value-editor) {
  width: 100%;
  min-width: 0;
}

.row-control--full,
.config-row.is-card-row .row-control {
  width: 100%;
  max-width: 100%;
  margin-top: 12px;
}

/* ---- 吸底操作栏 ---- */
.page-footer {
  position: sticky;
  bottom: 0;
  z-index: 10;
  flex: 0 0 auto;
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 10px 16px;
  min-height: 60px;
  padding: 12px 24px;
  box-sizing: border-box;
  background: #fff;
  border-top: 1px solid #e2e8f0;
  margin-top: auto;
  min-width: 0;
}

.footer-left {
  display: flex;
  align-items: center;
  min-width: 0;
  flex: 1 1 auto;
}

.footer-status {
  font-size: 13px;
  color: #64748b;
}

.invalid-locate {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 4px 0;
  border: none;
  background: transparent;
  color: #b45309;
  font-size: 13px;
  font-weight: 500;
  line-height: 1.5;
  text-align: left;
  cursor: pointer;
  outline: none;
  overflow-wrap: anywhere;
}

.invalid-locate:hover {
  color: #92400e;
  text-decoration: underline;
}

.invalid-locate:focus-visible {
  outline: 2px solid #d97706;
  outline-offset: 2px;
  border-radius: 4px;
}

.footer-actions {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: 8px;
  flex: 0 0 auto;
}

.footer-actions .el-button + .el-button {
  margin-left: 0;
}

/* ---- 窄屏（按实际内容宽度） ---- */
@container server-config (max-width: 960px) {
  .summary-meta {
    flex-wrap: wrap;
    gap: 6px 14px;
  }

  .meta-item + .meta-item {
    padding-left: 0;
  }

  .meta-item + .meta-item::before {
    display: none;
  }

  .config-workspace {
    grid-template-columns: minmax(0, 1fr);
  }

  .category-nav {
    position: static;
    top: auto;
  }

  .nav-list {
    flex-direction: row;
    flex-wrap: wrap;
  }

  .category-nav-item {
    width: auto;
    flex: 1 1 180px;
  }

  .config-row {
    grid-template-columns: minmax(0, 1fr);
    row-gap: 12px;
  }

  .config-row.is-card-row {
    row-gap: 0;
  }

  .row-control {
    width: 100%;
    max-width: 100%;
    justify-content: flex-start;
  }
}

@container server-config (max-width: 640px) {
  .summary-card {
    align-items: flex-start;
    padding: 14px 16px;
  }

  .summary-meta {
    gap: 10px;
  }

  .category-header {
    padding: 12px 16px;
  }

  .config-row {
    padding: 16px;
  }

  .page-footer {
    padding: 12px 16px;
  }

  .footer-left {
    flex-basis: 100%;
  }

  .footer-actions {
    width: 100%;
    justify-content: flex-end;
  }

  .definition-error-card {
    padding: 16px;
  }
}
</style>
