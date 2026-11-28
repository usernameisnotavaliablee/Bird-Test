# AGENTS.md — 会话续接入口

> 本文件是给后续会话/代理的**第一入口**。工作区详细规范见 `CLAUDE.md`。

## 断点续接

先读 [HANDOFF.md](HANDOFF.md)，再按入口读取当前状态、执行日志与历史索引。旧快照不是当前任务；以用户最新要求和工作区证据为准。

## 工作流约定（用户指定）

1. 每步操作追加到 [执行日志](docs/handoff/EXECUTION_LOG.md)：时间戳、操作、文件、结论、下一步；当前状态变化时同步更新 [当前状态](docs/handoff/CURRENT_STATE.md)。
2. 每次更改立即 `git commit`（中文 message）；被 `.gitignore` 排除的大产物只记路径，提交可跟踪文档与脚本。
3. 并行深挖任务拆给 subagents，避免主会话上下文爆炸。

## 工作区速览

- 三份 APK：`原版.apk`(2.6.452 加固) / `改版.apk`(2.6.435 签名绕过+觅Ta掏空+Log22A16D窃密) / `最新版.apk`(2.6.454 官方，觅Ta 已重构)
- 分析产物：`analysis/`（original/modified/latest/comparison/tools）——均被 gitignore，不入库
- 核心文档：`analysis/改版深度探索文档.md`、`analysis/改版差异分析报告.md`、`analysis/数据面与监控组件深挖.md`（若已建）
- 工具脚本：`analysis/tools/`（archive_diff / manifest_diff / repair_dex_header）

## 关键技术备忘

- 452/454 加固 payload 先离线解密，再分析明文；旧 `origin_repaired_nomap` 路线已被取代。详见 `CLAUDE.md`。
- jadx 参数：`jadx -d <out> --show-bad-code --no-res <dex>`。
- 旧「454 的觅Ta 四类已删除」结论证据不足，已被后续证据纠正；按需查历史索引。
- 三层口径分开论证：**展示面 / 解析面（Bean 字段集，Gson 反射不写 getter）/ 下发面**。
