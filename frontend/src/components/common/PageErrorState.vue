<template>
  <section class="page-error-state" role="alert">
    <el-icon class="page-error-icon" :size="48" aria-hidden="true">
      <WarningFilled />
    </el-icon>
    <h2 class="page-error-title">{{ title }}</h2>
    <p class="page-error-description">{{ description }}</p>
    <p v-if="suggestion" class="page-error-suggestion">{{ suggestion }}</p>
    <el-button
      type="primary"
      class="page-error-retry app-primary-button"
      :loading="loading"
      :disabled="loading"
      @click="onRetry"
    >
      {{ buttonText }}
    </el-button>
  </section>
</template>

<script setup lang="ts">
import { WarningFilled } from '@element-plus/icons-vue'
import '@/styles/buttons/app-primary-button.css'

const props = withDefaults(
  defineProps<{
    title: string
    description: string
    suggestion?: string
    buttonText?: string
    loading?: boolean
  }>(),
  {
    suggestion: '',
    buttonText: '重新加载',
    loading: false
  }
)

const emit = defineEmits<{
  (e: 'retry'): void
}>()

function onRetry(): void {
  if (props.loading) return
  emit('retry')
}
</script>

<style scoped>
.page-error-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 10px;
  min-height: 360px;
  padding: 96px 16px;
  box-sizing: border-box;
  text-align: center;
}

.page-error-icon {
  color: #dc2626;
}

.page-error-title {
  margin: 4px 0 0;
  font-size: 18px;
  font-weight: 600;
  line-height: 1.4;
  color: #0f172a;
}

.page-error-description {
  margin: 0;
  max-width: 520px;
  font-size: 14px;
  line-height: 1.6;
  color: #475569;
  overflow-wrap: anywhere;
}

.page-error-suggestion {
  margin: 0;
  max-width: 520px;
  font-size: 13px;
  line-height: 1.6;
  color: #64748b;
  overflow-wrap: anywhere;
}

.page-error-retry {
  margin-top: 10px;
  min-width: 96px;
}
</style>
