# CDC_SERVER_CONFIG_CATEGORY — 中心端配置分类

> 文档状态：`APPROVED`
> 2026-12-24 经负责人授权同步。环境为 Oracle 19c 开发库 CDC，依据为[开发库迁移报告](../../features/server-config/reports/SERVER-CONFIG-REDESIGN-DEV-MIGRATION-001/REPORT.md)及[执行脚本](../../features/server-config/reports/SERVER-CONFIG-REDESIGN-DB-PREPARE-001/migration_dev.sql)。

## 1. 基本信息

普通堆表，表注释为“中心端配置分类”。由人工维护分类编码、名称与显示顺序，改版后管理平台只读。分类名称用于右侧表头，颜色由前端决定。

## 2. 字段结构

| # | 字段名 | Oracle 类型 | 可空 | 默认值 | 字段注释 |
|---|---|---|---|---|---|
| 1 | CATEGORY_ID | VARCHAR2(32 BYTE) | N | 无 | 分类编码 |
| 2 | CATEGORY_NAME | VARCHAR2(128 BYTE) | N | 无 | 分类名称 |
| 3 | SORT_NO | NUMBER(5) | N | 无 | 分类序号 |

## 3. 约束与索引

主键 `PK_CDC_SERVER_CONFIG_CATEGORY` 位于 CATEGORY_ID。除非空约束及主键及其索引外，无其他约束或索引。分类名称和序号均无唯一约束。无物理外键。

## 4. 存储与依赖

建表语句未定义分区、LOB、序列或触发器。执行报告未列出完整依赖清单和精确 LAST_DDL_TIME。

## 5. 逻辑关系与读取

[R17](../RELATIONS.md) 从[配置项表](CDC_SERVER_CONFIG.md)的 CATEGORY_ID 引用本表。一个分类可以没有配置项。按[数据库设计 §19](../../features/server-config/DATABASE.md#sc4-database)，查询分别返回字典和全部配置。页面按编码精确匹配，空白或孤立项归入 OTHER，缺少该行时在页面补“其他配置”（90）。隐藏空组，分类按 SORT_NO、CATEGORY_ID 升序。组内排序使用配置项自身的 SORT_NO。回退不写库。

## 6. 开发库迁移后快照（2026-12-24）

| CATEGORY_ID | CATEGORY_NAME | SORT_NO | 配置项数 |
|---|---|---:|---:|
| KAFKA | Kafka 通道配置 | 10 | 2 |
| PERFORMANCE | 快照与写入性能 | 20 | 2 |
| STORAGE | 数据存储与删除策略 | 30 | 2 |
| DDL | 表结构自动化 | 40 | 2 |
| OTHER | 其他配置 | 90 | 0 |

以上为初始化结果。分类可人工调整，程序不得以这五行替代实际字典。

## 7. 文档级变更记录

| 日期 | 变更 | 依据 |
|---|---|---|
| 2026-12-24 | 新增开发库分类表物理基线。 | [开发库迁移报告](../../features/server-config/reports/SERVER-CONFIG-REDESIGN-DEV-MIGRATION-001/REPORT.md) |
