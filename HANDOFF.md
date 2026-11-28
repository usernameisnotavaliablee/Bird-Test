# HANDOFF — 会话续接入口

本文件是工作区的首读入口。详细事实、操作过程和历史分开维护。
最新用户指令与当前工作树优先于任何旧计划或快照。
按需查阅，不必逐份通读所有历史资料。

## 续接顺序

1. 阅读 [当前状态](docs/handoff/CURRENT_STATE.md)，区分已完成、未完成和未验证事项。
2. 查看 [执行日志](docs/handoff/EXECUTION_LOG.md) 最末条，确认最近操作与下一步。
3. 核对工作树与最新提交：

   ```bash
   git status --short
   git log -5 --oneline
   ```

4. 根据用户本次目标，查看相关源码、说明或证据，确认现状没有漂移。
5. 如需追溯历史决策，从 [历史索引](docs/handoff/archive/README.md) 按日期与行号查固定版本。
6. 开始工作；每步追加执行日志，状态变化时更新当前状态。
7. 验证修改，按工作流提交，并说明结果和仍未验证的部分。

有未提交改动时先辨认归属，保留其他工作的修改。
忽略目录中的文件和历史记录里的路径都可能变化；使用前核实。

## 交接文件怎么用

| 文件 | 用途 | 何时更新 |
|---|---|---|
| [当前状态](docs/handoff/CURRENT_STATE.md) | 当前交付、证据、缺口 | 事实或验证状态变化 |
| [执行日志](docs/handoff/EXECUTION_LOG.md) | 本轮起按时间追加的操作 | 每步操作后 |
| [历史索引](docs/handoff/archive/README.md) | 旧日志的固定版本、日期、主题、行号 | 增加历史定位或更正索引时 |
| [AGENTS.md](AGENTS.md) | 代理续接与工作流约定 | 约定变化时 |
| [CLAUDE.md](CLAUDE.md) | 工作区背景、方法和环境 | 相关事实或规范变化时 |

入口只保留导航和少量稳定概况；事实详情以当前状态为准。
历史是当时的记录，不自动覆盖后续更正或当前证据。

## 当前交付概况

独立 Android 应用 `qx.offline` 支持手动导入本人课表、离线查看和冷启动。
合成数据已在飞行模式模拟器验证；真机触控未测。
官方 App 接入、后台刷新与整学期自动预取仍未完成。
这些功能需要有授权的数据源和应用入口；详见 [当前状态](docs/handoff/CURRENT_STATE.md)。

## 离线课表：目录与前提

- [离线应用说明](timetable/offline/README.md)：构建、安装和导入说明的权威入口。
- [应用目录](timetable/offline/)：原生页面、存储、清单、资源与构建脚本。
- [导出脚本](timetable/export_offline.py)：从本地周课表生成导入文件。
- `timetable/runs/offline-android/`：本地构建输出与默认 SDK，属于忽略目录。
- 构建需要 JDK、Android SDK Platform 33 和 Build Tools 33.0.2。
- 默认 SDK 在输出目录下的 `sdk/`；已有 SDK 可通过 `QX_SDK` 指定。
- 本应用没有联网权限；当前更新方式是用户手动导入文件。

## 离线课表：最小本地验证

只有当前任务需要构建或验证时才执行；先检查工具和 SDK 是否可用。
以下命令从仓库根目录运行，具体说明以离线应用 README 为准。

1. 检查构建工具：

   ```bash
   command -v java javac jar keytool zip python3
   test -f "${QX_SDK:-timetable/runs/offline-android/sdk}/platforms/android-33/android.jar"
   ```

2. 构建独立应用：

   ```bash
   bash timetable/offline/build.sh
   ```

   输出为 `timetable/runs/offline-android/offline-timetable.apk`。
   脚本会检查 Build Tools；缺失时记录缺项，不擅自改变环境。

3. 生成虚构样例（输出目录由构建步骤创建）：

   ```bash
   python3 timetable/export_offline.py --demo > timetable/runs/offline-android/demo.json
   ```

4. 有授权使用的设备或模拟器时，按 README 安装并导入样例。
   检查周次切换、课程详情、断网后查看与强杀冷启动。
   测试错误文件时，确认已有缓存保留；记录设备与实际结果。
5. 个人数据只使用本人主动提供的文件；记录键名或合成结果，不写入隐私内容。

示例验证通过不代表真实设备、真实数据和官方 App 集成均已验证。
安装、卸载或清除应用数据前确认设备状态；卸载和清除数据会删除应用私有缓存。

## 日志与状态维护

每条 [执行日志](docs/handoff/EXECUTION_LOG.md) 按时间追加，至少写明：

- 时间与时区；
- 操作及涉及文件或产物路径；
- 可观察结果、验证范围与不足；
- 下一步，或明确标记已完成。

[当前状态](docs/handoff/CURRENT_STATE.md) 只保留仍有效的结论、证据、缺口和下一步。
验证失败或情况改变时更新对应结论，保留执行日志的时间顺序。
被 `.gitignore` 排除的大产物记路径；不要强制纳入版本控制。
每次更改立即 `git commit`，使用中文提交信息；提交前确认范围。

## 需要历史时

[历史索引](docs/handoff/archive/README.md) 固定到完整 Git SHA，覆盖旧交接全文。
其中有旧风险核验待办、课表原方案、最终独立应用交付和重要结论更正。
尤其注意：旧方案并不等于已交付功能；旧「454 四类已删除」结论已被纠正。

历史原文包含敏感信息；按索引定位所需段落，引用时仅保留脱敏证据。
不要复制无关原文，也不要把过去的待办自动当作当前授权。

## 其他资料

- [课表工具说明](timetable/README.md)：课表工具的既有用法。
- `analysis/`：逆向分析、对比产物及专题报告；部分目录被 Git 忽略。
- `analysis/越权风险与权限边界排查清单.md`：相关风险与授权核验清单。
- `实操手册.md`：历史实机验证手册，按当前授权与证据决定是否使用。
- `patch/`：历史客户端实验目录；具体版本与适用范围需另行核对。
