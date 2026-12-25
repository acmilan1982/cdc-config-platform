# 公共主操作按钮样式

2026-12-25 · 方案 B · [实现版本 c7f72061](https://github.com/acmilan1982/cdc-config-platform/commit/c7f720616ab66f0c046e8cb84b8a24f545bb4141) 已通过远端复审。负责人已确认[中心端配置界面](../../features/server-config/UI.md#sc4-ui)的视觉效果。当前只有该功能接入，其他页面的接入范围保持不变。

## 1. 何时使用

在页面或弹窗中，先确定用户此时要完成的主要操作，再给对应按钮添加黑底白字样式。次要操作保留原有外观。不要根据按钮文字或 Element Plus 的 `type="primary"` 批量替换。

| 场景 | 接入公共主按钮 | 保留次按钮 |
|---|---|---|
| 页面底栏 | 保存全部 | 撤销修改 |
| 保存确认弹窗 | 确认保存 | 取消 |
| 控件定义异常（40212） | 重新加载 | 无 |
| 普通查询失败 | 重试 | 无 |
| 保存成功后重载失败 | 无 | 重试加载，只重新查询 |

本预设只控制按钮外观。开关、选中卡片、未保存徽标、错误提示和危险操作仍使用各自的状态样式。

## 2. 接入示例

在实际渲染按钮的 Vue 组件中显式引入[样式文件](../../../frontend/src/styles/buttons/app-primary-button.css)，给目标 `el-button` 添加 `.app-primary-button`。示例沿用页面已有的计算属性、加载状态和事件处理函数。

~~~vue
<script setup lang="ts">
import '@/styles/buttons/app-primary-button.css'
</script>

<template>
  <el-button
    type="primary"
    class="save-btn app-primary-button"
    :disabled="!canSave"
    :loading="saving"
    @click="openConfirm"
  >
    {{ saving ? '保存中…' : '保存全部' }}
  </el-button>
</template>
~~~

参考[页面底栏](../../../frontend/src/views/server-config/ServerConfigPage.vue)与[确认弹窗](../../../frontend/src/views/server-config/SaveConfirmDialog.vue)。样式只依赖按钮自身的类，可用于传送到 body 的弹窗。CSS 加载后对所有带该类的元素有效，因此每个使用组件都要显式引入，仅在目标按钮上挂类。不要在 main.ts 全局引入、覆盖 .el-button、改主题变量或依赖特定页面祖先。

## 3. 视觉状态

全部状态采用 6px 圆角、字重 500。表中颜色对应 CSS 声明。Element Plus 保留自身的加载遮罩和交互控制。

| 按钮状态 | 背景 | 边框 | 文字 |
|---|---|---|---|
| 正常 | `#09090b` | `#09090b` | 白色 |
| 悬停或聚焦 | `#27272a` | `#27272a` | 白色 |
| 按下 | `#18181b` | `#18181b` | 白色 |
| 禁用 `.is-disabled` | `#f4f4f5` | `#d4d4d8` | `#71717a` |
| 加载 `.is-loading`，含同时禁用 | `#52525b` | `#52525b` | 白色 |

可操作按钮在 `:focus-visible` 时额外显示 2px 实线蓝色轮廓（`#2563eb`），偏移 2px。加载优先于禁用，两种状态均不随悬停或按下变色。通过 Element Plus 的 disabled、loading 属性设置状态。组件继续负责按钮文案、可用条件、焦点行为、请求与防重复提交。

## 4. 与既有模板的关系

[管理列表页模板](../list-management-page-template/README.md)的 `.lmt-add-button` 继续用于已接入的新增按钮。[新增／编辑弹窗模板](../create-edit-dialog-visual-template/README.md)的 `.ced-dialog .ced-submit` 继续负责已有主提交按钮。两者的适用范围和禁用、加载规则各自独立，不要在同一按钮叠加这些预设。数据源管理与探针端管理本次均未迁移。

## 5. 新页面接入与回归

1. 按[功能调整流程](../FEATURE_DEVELOPMENT_AND_ADJUSTMENT_PROCESS.md)明确页面与具体按钮的授权范围，核对原有类、尺寸、事件、禁用和加载逻辑。
2. [现有接入范围测试](../../../frontend/src/views/server-config/ServerConfigPage.spec.ts)扫描 views 下的 Vue 文件，并断言使用类和引入文件的组件恰好为 ServerConfigPage.vue、SaveConfirmDialog.vue。新增使用方会触发该断言。获批扩展时同步更新预期名单，或把全仓检查迁至公共样式测试，保留对未授权接入及全局引入的检查。
3. 从 frontend 运行 `npx vitest run src/views/server-config src/api/serverConfig.spec.ts`、新增使用方的定向测试、`npm test` 和 `npm run build`。复核主次按钮、键盘焦点、加载与禁用同时出现、快速重复点击和弹窗传送。
4. 在浏览器对比进入目标路由前后、切离后其他页面的按钮颜色、尺寸及交互。记录实际测试与模拟范围。可参考[首个使用方的 R3 报告](../../features/server-config/reports/SERVER-CONFIG-REDESIGN-UI-ADJUSTMENT-001-R3/REPORT.md)。

返回[项目级基线入口](../README.md)。
