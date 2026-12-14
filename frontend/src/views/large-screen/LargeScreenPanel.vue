<template>
  <div class="bsp-panel">
    <div class="bsp-panel-header">
      <!-- 梯形加宽到约 54% / 46%，保证最长标题单行完整落在梯形内（R18） -->
      <svg class="bsp-trap" viewBox="0 0 1000 44" preserveAspectRatio="none" xmlns="http://www.w3.org/2000/svg">
        <line x1="16" y1="36" x2="180" y2="36" stroke="var(--ls-border-panel)" stroke-width="1" vector-effect="non-scaling-stroke" />
        <line x1="820" y1="36" x2="984" y2="36" stroke="var(--ls-border-panel)" stroke-width="1" vector-effect="non-scaling-stroke" />
        <polygon points="184,13 194,13 210,33 200,33" fill="var(--ls-primary)" fill-opacity="0.22" />
        <polygon points="200,13 210,13 226,33 216,33" fill="var(--ls-primary)" fill-opacity="0.34" />
        <polygon points="800,13 810,13 794,33 784,33" fill="var(--ls-primary)" fill-opacity="0.22" />
        <polygon points="784,13 794,13 778,33 768,33" fill="var(--ls-primary)" fill-opacity="0.34" />
        <polygon points="230,0 770,0 732,36 268,36" fill="var(--ls-primary)" fill-opacity="0.12" />
        <polyline points="230,0 268,36 732,36 770,0" fill="none" stroke="var(--ls-border-glow)" stroke-opacity="0.78" stroke-width="1.4" vector-effect="non-scaling-stroke" />
        <rect x="422" y="0" width="156" height="3" rx="1.5" fill="var(--ls-border-glow)" />
      </svg>
      <div class="bsp-panel-title">
        <span class="bsp-title-wing"></span>
        <span>{{ title }}</span>
        <span class="bsp-title-wing right"></span>
      </div>
      <span v-if="unit" class="bsp-panel-unit" :class="`unit-${unitAlign}`">{{ unit }}</span>
    </div>
    <div class="bsp-panel-body" :class="bodyClass">
      <slot />
    </div>
  </div>
</template>

<script setup lang="ts">
withDefaults(defineProps<{
  title: string
  unit?: string
  bodyClass?: string
  // 单位标题默认贴右上角；趋势图需要与左侧纵轴刻度对齐时改为左上角（R4-补充02）。
  unitAlign?: 'left' | 'right'
}>(), {
  unitAlign: 'right',
})
</script>

<style scoped>
.bsp-panel {
  position: relative;
  display: flex;
  flex-direction: column;
  background: var(--ls-bg-panel);
  border: 1px solid var(--ls-border-panel);
  border-radius: 10px;
  padding: 0 18px 14px;
  min-height: 0;
  box-shadow: var(--ls-panel-inset), 0 10px 28px rgba(0, 0, 0, 0.4);
  transition: background 0.35s ease, border-color 0.35s ease;
}
.bsp-panel::before,
.bsp-panel::after {
  content: '';
  position: absolute;
  width: 18px;
  height: 18px;
  pointer-events: none;
}
.bsp-panel::before {
  top: -1px;
  left: -1px;
  border-top: 2.5px solid var(--ls-border-glow);
  border-left: 2.5px solid var(--ls-border-glow);
  border-top-left-radius: 10px;
}
.bsp-panel::after {
  bottom: -1px;
  right: -1px;
  border-bottom: 2.5px solid var(--ls-border-glow);
  border-right: 2.5px solid var(--ls-border-glow);
  border-bottom-right-radius: 10px;
}
.bsp-panel-header {
  position: relative;
  height: 44px;
  margin: 0 -18px 8px;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}
.bsp-trap {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  pointer-events: none;
}
.bsp-panel-title {
  position: relative;
  z-index: 1;
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 36px;
  margin-top: -6px;
  font-size: 16px;
  font-weight: 600;
  letter-spacing: 0.5px;
  color: var(--ls-text-main);
  text-shadow: 0 0 12px var(--ls-primary-soft);
  white-space: nowrap;
}
.bsp-title-wing {
  width: 14px;
  height: 2px;
  background: linear-gradient(90deg, transparent, var(--ls-border-glow));
}
.bsp-title-wing.right {
  background: linear-gradient(90deg, var(--ls-border-glow), transparent);
}
.bsp-panel-unit {
  position: absolute;
  top: 50%;
  right: 14px;
  transform: translateY(-50%);
  z-index: 1;
  font-size: 13px;
  font-weight: 500;
  color: var(--ls-text-sub);
  letter-spacing: 0.5px;
  white-space: nowrap;
  pointer-events: none;
}
/* 趋势图单位移至左上角：left 与下方纵轴刻度区域左缘对齐，
   同时保证与左侧梯形斜杠装饰保持净距（R4-补充02）。 */
.bsp-panel-unit.unit-left {
  left: 22px;
  right: auto;
}

.bsp-panel-body {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}
</style>
