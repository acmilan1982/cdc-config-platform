# LARGE-SCREEN-DISPLAY-OPTIMIZATION-001-R1

## 接手现有工作区

在 /agent/cdc-config-platform 的 develop 继续[初版](./LARGE-SCREEN-DISPLAY-OPTIMIZATION-001.md)，不要重做。按 CLAUDE.md 和[大屏进度](../README.md)核对同步前后 SHA、分支、远端与差异。登记提交的父提交为 `14d4ca61698c83036fdbbe737d0a716536de6eae`，仅新增本提示词并修改大屏 README、REQUIREMENTS、ACCEPTANCE。确认不覆盖本地修改后仅安全快进至启动指令指定的登记提交。若已到该提交，跳过同步。分叉、初版成果缺失或覆盖风险即停并报告。不得 reset、clean、stash 或丢弃工作区，不读写 .claude/settings.local.json。

限定 frontend/src/views/large-screen/ 下已有改动的 format.ts、peakLabel.ts、LargeScreenCenter.vue、LargeScreenLeft.vue、LargeScreenRight.vue 及各自的 .spec.ts，共 10 个文件，按需改动。以[修订需求 R47～R49](../REQUIREMENTS.md#display-optimization)和[用例 A65～A70](../ACCEPTANCE.md#display-checks)为准，保留其他已实现效果。

## 修正与验证

1. 中央两个指标等宽，中线固定在整组中心，各标题和其下数值含单位共用各自的水平中心。检查长短数字及单位互换时的位置，不按样例写死偏移。
2. 左侧固定区只留「今日有同步」「今日无同步」，等宽、等高，保持区域总高度与绿、灰白配色。中央接入机构总数保留。继续按全量清单计算，滚动区不受影响。
3. 七日和分时复用一致的峰值格式及黄底黑字样式，计量后缀「万」计入宽度与碰撞计算。保留分时当前小时绿色、虚线和时间文字。对齐 R49 的正峰、并列、全零规则。
4. 鼠标在峰值标签文字、背景、对应柱或节点上均能查看日期或小时与原始整数条数。不要从四舍五入的万值换算。轴提示可能跟随横坐标，标签偏移后须仍指向真正峰值，避免重复浮层、指针闪烁及刷新后旧数据残留。保留非峰值提示。
5. 更新直接受影响的断言，运行大屏定向测试及 npm run build。用现有 5173 页面热更新与模拟快照复核 A65～A70，尤其用真实鼠标或浏览器指针移动验证两图标签中心、边缘及避让后的位置，记录标签文本和实际浮层内容。保留全屏截图和两张含提示的局部截图到仓库外受限目录。不能验证的项目如实标记。

不调整最近更新时间、成功率、七日 smooth=0.2、目标库整数错误量及刷新规则。不操作数据库、Kafka、ZooKeeper，不改后端、静态包、配置、依赖或文档，不启停服务。检查 git diff --check 和最终文件范围，按 CLAUDE.md §22 回传结果块、测试与构建结果、样例、证据位置及目测 URL。保持工作区和服务，禁止暂存、提交、推送，等待负责人目测及另行发布授权。
