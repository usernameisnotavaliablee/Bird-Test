# HANDOFF — 会话续接入口

## 先读

1. 阅读 [当前状态](docs/handoff/CURRENT_STATE.md)：已完成内容、证据与尚未验证事项。
2. 阅读 [执行日志](docs/handoff/EXECUTION_LOG.md) 最新记录，核对工作树和当前任务。
3. 需要旧任务细节时查 [历史索引](docs/handoff/archive/README.md)，按日期和行号定位固定版本。
4. 用户新指令优先于旧计划；任何历史结论都要结合版本与证据判断。

## 当前交付

独立 Android 应用 `qx.offline` 支持手动导入本人课表、离线查看与冷启动。模拟器飞行模式验证已完成；真机触控未测。官方 App 接入、后台刷新和自动预取尚未完成。详见 [当前状态](docs/handoff/CURRENT_STATE.md)。

## 记录规则

- 每步操作按时间追加到 [执行日志](docs/handoff/EXECUTION_LOG.md)，记录时间、操作、文件、结论和下一步。
- 当前状态变化时更新 [当前状态](docs/handoff/CURRENT_STATE.md)；入口保持精简。
- 每次更改立即提交 Git，使用中文提交信息；被忽略的产物只记录路径，不强制入库。
- 历史原文固定在 Git 版本中，含敏感信息；查阅和引用时只保留完成任务所需的脱敏证据。
- 其他工作区规则见 [AGENTS.md](AGENTS.md) 和 [CLAUDE.md](CLAUDE.md)。
