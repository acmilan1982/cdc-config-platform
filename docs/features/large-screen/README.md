# 数据同步统计大屏

[项目基线入口](../../baseline/README.md) → [功能总索引](../README.md) → 数据同步统计大屏

## 当前功能与验收范围

平台通过独立路由 `/large-screen` 展示数据同步统计，见[路由定义](../../../frontend/src/router/index.ts)和[大屏页面](../../../frontend/src/views/large-screen/LargeScreenPage.vue)。当前仓库的[侧栏菜单配置](../../../frontend/src/config/menu.ts)中没有大屏入口。

功能总索引已记录页面实现和视觉验收通过。本轮建立文档导航。历史盘点列出的 AS-IS-R3 版 README、REQUIREMENTS 为服务器本地候选，待取得原件后独立复核；本页不改变其批准状态。

## 本轮步骤与进度

| 步骤 | 任务或完成条件 | 状态 |
|---|---|---|
| 建立功能入口 | [入口建档提示词](./prompts/LARGE-SCREEN-README-001.md)，登记现有资料并接入功能总索引 | 已完成 |
| 分组整理资料 | [迁移 TASK 3、4 报告](./prompts/LARGE-SCREEN-TASK3-4-REPORTS-001.md)，核对统计实现及归档引用 | 已完成 |

## 当前仓库中的统计实现

- **统计维度。** TABLE 键由源数据源 ID、源 Schema、源表名去除首尾空白后用英文句点连接。任一项缺失时归入 `__UNIDENTIFIED_TABLE__`，组合键长度超过 256 时抛出异常。见[维度键实现](../../../backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/config/DimKeyBuilder.java)。
- **批次与恢复。** 正确日志和错误日志分别调整批大小。有积压且本轮成功跑满批次数时，在未超时的情况下增加批大小；超时结束时，仅对仍有积压、未失败且完成过非空批次的流减少批大小。统计结果写入和水位条件更新在同一批次事务中提交，恢复从已提交的水位继续。见[批大小调整](../../../backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/lifecycle/DynamicBatchSizeManager.java)和[单批事务](../../../backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/executor/BatchTransactionExecutor.java)。
- **调度与告警。** 正常启动时按配置的启动延迟和固定间隔调度。启动配置加载失败时记录 ERROR，统计任务不启动，60 秒后开始按 60 秒固定延迟记录 WARN。见[调度实现](../../../backend/src/main/java/com/bsoft/cdcconfig/largescreen/stats/lifecycle/StatsScheduler.java)。

## 资料导航

| 资料 | 查阅目的 |
|---|---|
| [TASK 3 最终修订](./reports/task-3/TASK3_FINAL_REVISION_REPORT_20260806.md) | 追溯统计维度组合键的修订 |
| [TASK 4 执行报告](./reports/task-4/TASK4_EXECUTION_REPORT_20260807.md)、[周期 WARN 测试收尾](./reports/task-4/TASK4_WARN_TEST_FINAL_REPORT_20260807.md) | 追溯统计任务实现、调度与告警验证 |
| [TASK 5 查询接口修订](../../task-reports/large-screen/TASK5_LARGE_SCREEN_QUERY_API_SECOND_CORRECTION_REPORT_20260807_141022.md)、[TASK 6 回归报告](../../task-reports/large-screen/TASK6_BOUNDARY_FIX_AND_FINAL_REGRESSION_20260810_103000.md)、[TASK 7 视口修复](../../task-reports/large-screen/TASK7_STAGE_A_VIEWPORT_FIX_20260810_142034/REPORT.md) | 按需追溯接口修订、回归与页面适配 |
| [项目数据库文档入口](../../database/README.md) | 查阅六张 `CDC_STATS_*` 表的单表物理基线 |
