# 当前状态

更新于 2026-12-07。操作过程见 [执行日志](EXECUTION_LOG.md)。

## 选课「学业服务-正选」鉴权静态分析（2026-12-07）

- 汇总文档 [选课正选鉴权静态分析](../analysis/选课正选鉴权静态分析.md)，分册：传输层、客户端门禁与结果语义、外部协议佐证。
- 结论：正选与觅Ta 同一传输栈（签名 POST + `token`），签名材料包内可复现，认证强度取决于服务端对 `token` 的校验；客户端无「立即/抽签」开关，`zxjg` 只二元（提交成功/失败+reason）；「提交≠选中」由学校轮次规则决定（河大第一轮随机抽签、江汉按绩点筛选）。
- 未做：动态提交抓包与重放对照（需本人账号与学校授权）；提交 step 与字段全集在 `libkdvmp.so` VMP 内，静态不可见。
- 合规：全程未构造/发送真实请求，未枚举他人数据。

## 觅 TA 同班关系组件与宿主 APK 接入（喜鹊儿 2.6.454）

- [Android 组件](../../mita-network/README.md)从本人课表的教学班起步，按共享教学班逐层展开。默认 1 步，滑块档位固定为 1…6 步，∞ 档已删除——它等价于上限且占掉最高有限档，导致只剩「1、2、∞」。上限 6 不是审美选择：每加一层都要按人拉课表核验同班，单次运行预算 `MAX_PEOPLE_CHECKED_PER_RUN = 20` 人、`MAX_TOTAL_COURSES = 48` 门课，第 6 步基本吃满。
- 工作线程分批遍历，列表复用行视图。降深度时立即收起更深结果。换号、切学期、授权变更及离开页面时可清除会话数据。
- 已内嵌进**原版觅Ta 查找页** `MitaNew2Activity`：`qx.MitaNetworkPanel`（由 `qx.ProbeHook` 挂进 `android.R.id.content`，下方 45%，标题栏只有「收起」）只提供层数滑块 + 结果列表。**没有自制搜索框、没有「刷新」、没有「扩展层」**——入口就是原版页面自己的姓名/身份/性别条件与「查 找」按钮：`qx.ProbeHook` 把 `activity_mita_text_cz` 的点击改成 `panel.applyOriginalQuery()`（读原版姓名框 `activity_mita_edit_xm` → `MitaNetworkView.setFilter()` → 按滑块层数续跳）。原版条件里只有姓名落到本地筛选：`PersonMeta` 只有 `xm/bjmc/xb`，专业/籍贯/入学年级/身份要逐人多发请求，当前不做，不假装支持。
- 点击列表同学直接调用 `t9.g.a` 打开 `TaWeekCourseActivity`。`qx.MitaEntry`（首页右上角「觅Ta」）直达该页；`qx.MitaNetworkActivity` 仅作原版页打不开时的兜底。
- 条件不只在「查 找」时生效：面板给五个胶囊（身份学生/教师、性别不限/女/男）和三个输入框（姓名/专业/籍贯）挂了监听，条件一改就重筛，摘要行显示「已筛 … · 深度 N 步」或「未生效 X（名单不含）」。姓名按显示串包含匹配；性别/专业/籍贯/入学年级用名单里的 `xb/zy/jg/rxnj`，名单没有的字段不参与；身份=教师恒为 0（关系网只含学生）。胶囊的选中态实测是**背景 drawable**（选中项有 `@drawable/mita_xb_bg_stay`，未选中为 null），不是 `setSelected`——所以按 ConstantState 找「异类」判定，日志 `mita pills stu(s0a0p0bg…)` 留证。
- 行视图改显式配色（姓名 `#1E2430` 16sp、副行 `#6B7280` 12sp、白底 + 1px 分隔线）。原缺陷：`simple_list_item_2` 取宿主主题的 `textColorPrimary`（白色），白底白字；且首行之后的复用视图漏设颜色。
- 「查 找」接管有三条冗余路径：① 替换 `activity_mita_text_cz` 的点击监听（并在 600/2000 ms 各重设一次，压住宿主后设监听的可能）；② 给同一按钮挂 `OnTouchListener`（返回 false 不吞事件，点击监听被覆盖时仍能触发）；③ 姓名框 `activity_mita_edit_xm` 设 `IME_ACTION_SEARCH`，键盘动作键/回车同样触发。**必要**：该按钮在无条件/无会话时 `enabled=false`，此时任何监听都不会被派发，第二三条是针对性兜底。
- 面板自身不依赖「查 找」：登录态就绪即自动拉第 1 层名单，滑块拖动即按跳扩展，点人直开课表。按钮只负责「按姓名筛 + 跳到滑块层数」。
- 按钮挂载已实测：`adb shell am start … --ez qx_selftest true` 让宿主自己 `performClick()`，日志出 `mita original search -> network`，面板状态行不变（无数据时保留「未登录或缺少服务器配置」）。同一 hook 在真机上靠原版按钮自身的点击投递，机制与出事前一致。
- 后端数据通过 App 原生 `da.b` + `j0.a` + `OwnTimetableStore` 拉取：第 1 层读取本人已缓存或实时的 `kbdetail_bz` 教学班 `skbj` 并请求 `getKb&step=skbjmc`；扩展更高层时先核验 `getSettings&step=getMITA`（`state=="1"`）与 `judgeBlackList`（`flag=="0"`），仅对授权同学请求 `kbdetail_bz` 与新增 `skbjmc`（单次上限 20 人、总课程上限 48 门、请求串行限速）。
- 合成数据测试 `CourseNetworkSmoke` 与 `test_patch_manifest` 通过；完整喜鹊儿 APK 已在 `feat/mita-network-panel` 分支编译并验签通过。真实登录账号下的多层后端联调待真机验证（模拟器无校方账号，面板如实显示未登录）。

## 可直接安装的魔改 APK

- 产物：`patch/out/qx-454-probe-roster.apk`（同步输出 `patch/out/qx-454-probe.apk`），74,241,173 字节，2026-12-08 00:29 +0800。
- SHA-256：`7d8bca2c9c4db9721d18adefef7716089f9dd7d206564872e7d37ef11cb249b4`（含滑块档位修复、原版页内嵌、原版「查 找」接管、条件筛选与行配色修复）。
- 构建：官方 2.6.454 去壳扁平化 + 明文 DEX + 签名绕过 + 觅Ta门禁/名单补丁 + 原生首页/周课表缓存钩子 + `qx.mita` 同班关系网与 `qx.MitaNetworkActivity`（`classes7.dex` 138,452 字节）。
- 验签：`apksigner verify --verbose` 通过 v1/v2/v3（`qx.keystore`）。本轮尚未在真机/模拟器安装启动 `MitaNetworkActivity` 或用有效账号联调后端。
- 入口：只使用喜鹊儿原生的首页与周课表页面；不提供独立课表 Activity，不提供独立快捷页。
- 明确核对：包内不存在 `qx.OfflineTimetableActivity`，Manifest 不存在 `android.app.shortcuts`；独立入口启动会返回 “Activity class … does not exist”。
- 已修闪退根因：`da.b.n` 新增钩子的寄存器顺序错误，把 `Map` 传给 `Context` 参数，真机级日志为 `java.lang.VerifyError: register v1 has type Map but expected Context`，进入原生 `Main` 时即被 Android 杀进程。现已按 `v0=da.b`、`v1=Context`、`v2=Map`、`v3=callback`、`v4=tag`、`v5=mode` 重排并从官方 APK 与明文 DEX 从零重建。
- 已修登录态清理：补住 `LogoImageActivity$a/$b/$p/$l` 与 `Main$s/$t/$u` 的成功及失败回调；`q7.a.P0("")` 在非显式退出时拒绝覆盖已有登录 JSON；新增应用私有会话备份，原生清空 `AllTopic`/`personMessage` 后可在隔离的 `LoginActivity` 构造阶段恢复并转回原生 `Main`。
- 已修离线首页空指针：缓存登录存在但 `android.API_MODULEVERINFO_KEY` 为空时补为 `[]`，避免 `ModuleVerQx` 反序列化得到 `null` 后 `list.toString()` 空指针。
- 回调重入：缓存登录/课表回调全部改为下一轮主线程投递并捕获异常，不再在 `da.b.n` 调用栈内同步重入原生页面。
- 冷启动链路：`da.b.n` 入口先检查缓存版本、本人原生课表/学期缓存和缓存登录；命中后跳过旧 ACache 倒计时。最终 APK 在 Android 11 Play Store `user/release-keys` 模拟器全新数据冷启动进入原生登录页，日志无 `FATAL EXCEPTION`/`VerifyError`；使用合成登录态可进入原生 `Main`，但合成账号缺少真实服务端字段，原生 Main 随后拒绝该伪造会话并结束恢复循环，不作为有效账号验收。
- 未完成：使用有效账号登录后，首次课表查询、3 秒预取和飞行模式强杀重进 `Main` 的原生页面完整数据链路。当前测试账号登录返回“无法连接教务系统”，不能将本地渲染结果冒充真实账号验收。

## 主线：喜鹊儿 App 内本人课表缓存

- 交付入口是喜鹊儿本身。首次通过 App 正常登录后查询本人课表，自动缓存。以后在首页和周课表优先展示本地数据，断网冷启动也可查看。
- 在线后台刷新及本学期周次预取仍按原设计。单次请求至少间隔 3 秒。冷启动优先读取本地课表，继续使用喜鹊儿自身的会话和账号边界。
- [课表源码补丁](../../patch/timetable-source/README.md)接入 `Home_F` 和 `WeekCourseFragment` 各自三个正常结果分支。应用正常进入页面后，断网缓存命中时走原生渲染。首页可在学期查询前读取当天快照或同账号有效整周。单日快照独立存储，整周缓存按学校、账号、角色、学期和周次隔离。
- 喜鹊儿设置页确认退出时清除这项功能保存的课表快照。两个进程共用磁盘会话标记，退出前发出的请求失效。原登录跳转沿用既有入口。
- 首页及周课表选定学期后，在线时也先显示缓存。本人请求经范围核验后跳过旧 ACache 读取，进入原请求及响应校验链。课表内容变化才替换本功能缓存与页面显示。纯时间戳变化、刷新失败保留已有内容，周课表重绘失败时回画旧数据。断网时缺该周缓存会显示明确提示。
- 四份补丁可应用于当前 454 分析副本，Java 语法检查通过。Android 11 上运行由周课表源码提取的调度代码，使用视图及传输替身验证缓存先画、隐式本周转具体周号、切周后旧回调失效、刷新失败回画及断网未缓存。存储测试也覆盖跨日、账号隔离和注销回归。完整喜鹊儿 App 尚未构建，真实会话和界面联调未做。
- 本人课表正常查询成功后，可按 App 已确认的当前学期预取缺失周次。共享队列按至少 3 秒的请求间隔补齐，备注请求计入限速。前台已写入的快照保持优先，账号切换和退出会使旧队列失效。Android 11 替身传输测试通过。
- 首页及周课表正常取得的学期列表按学校、账号、角色及会话标记持久化。原生周课表视图在宿主通过现有会话检查后，断网时用缓存恢复当前学期及可选学期。缺列表时显示明确提示，退出后清除缓存并阻止晚到数据写回。
- Android 11 合成测试覆盖视图创建后恢复、换号不串、重启读回、异常列表保旧和跨进程退出。应用开屏断网通过会话检查及完整 APK 的原生首页/周课表联调仍待有效登录会话。完整接入后按 [验收表](../../HANDOFF.md#喜鹊儿内验收) 验证。

## APK 启动对照

- 基线为 `最新版.apk` 中的喜鹊儿 2.6.454。普通重签包与原版的 6102 个非签名文件内容逐一一致，均通过安装、验签和对齐检查。
- 在空白 Android 11 Google Play AVD 确认 `user`、`release-keys` 和无 `su`。飞行模式且 Wi-Fi 关闭时，原版稳定停在登录页约 40 秒。两个普通重签包分别使用 v1/v2/v3 和与原版一致的 v1/v2，均停在开屏、进程反复自行退出，未进入登录页。
- 同环境重新采集进程日志。原版和重签包都出现 `CoreComponentFactory` 缺失提示，原版仍能进登录页。重签包的进程退出记录为 `EXIT_SELF`，没有明确的签名或完整性失败提示。具体退出原因未确认。测试未登录账号。

## 构建入口

- 不需要官方开发包。构建基座是 `最新版.apk` 的资源和原生库，加上 `analysis/latest/unpacked/plain/classes{,2,3,4,5}.dex`。
- `patch/build_probe.sh` 从零生成去壳扁平包，应用 `patch_smali.py` 到原生 `Home_F` / `WeekCourseFragment` 所需网络回调链，再由 `classes7.dex` 提供 `TimetableHooks`、持久化与预取逻辑。

## 上轮独立原型

- `78e9258` 是独立 Android 原型 `qx.offline`，通过手动导入 JSON 展示课表。用户已明确交付目标是喜鹊儿 App 内，独立原型退出主线。
- 独立原型的模拟器结果保留在 `b3328a7:HANDOFF.md` 第 1491–1499 行。测试覆盖合成课表的导入、切周、坏文件和断网冷启动。

## 证据入口

- [历史索引](archive/README.md) 的 1466–1487 行对应喜鹊儿缓存原需求。独立原型说明见 [原型 README](../../timetable/offline/README.md)。
- 旧越权核验和 454 觅Ta 的历史更正均保留在索引，供对应任务查阅。
