# 执行日志

从本轮起按时间追加；每条记录时间、操作、文件、结论、下一步。当前事实更新到 [当前状态](CURRENT_STATE.md)，早期历史见 [归档索引](archive/README.md)。

## 2026-11-28 23:50 +0800 · 独立离线课表原型

- 操作与文件：交付 `timetable/offline/` 和 `timetable/export_offline.py`，源码记录为 `78e9258`。
- 结论：合成数据在飞行模式模拟器完成导入与冷启动等验证；真机触控未测，详情见当前状态与 `b3328a7`。
- 下一步：整理交接文档。

## 2026-11-28 23:52 +0800 · 交接文档重构

- 操作：核对工作树、近期提交、旧交接末段与历史标题，拆分交接入口、当前状态、追加日志和历史索引；修订代理工作流与过时断点。
- 文件：`HANDOFF.md`、`AGENTS.md`、`CLAUDE.md`、`docs/handoff/`。
- 结论：独立离线课表交付及验证以 `78e9258`、`b3328a7` 为证；旧记录可通过固定版本和行号追溯。
- 验收：文档链接及 Git 格式检查通过，工作树干净；提交 `810363a`。
- 下一步：后续工作继续追加本文件。

## 2026-11-28 23:53 +0800 · 补充续接入口

- 操作与文件：扩充 `HANDOFF.md` 的续接步骤、离线应用验证路径和文档导航；修正 `CLAUDE.md` 与专题文档的历史指针，历史索引使用完整 SHA。
- 结论：旧日志无需复制即可定位；状态详情仍以当前状态文件为准。
- 验收：入口 120 行，本地链接和 `git diff --check` 通过；未执行构建。
- 下一步：提交本轮文档；后续操作继续追加本文件。

## 2026-11-29 00:00 +0800 · 纠正喜鹊儿交付范围

- 触发：用户指出任务是喜鹊儿 App 内的本人课表缓存，独立 JSON 导入工具偏离要求。
- 核查：当前工作区有官方 APK 和实验补丁，未找到喜鹊儿可正常构建的源码或授权扩展入口。
- 文件：`HANDOFF.md` 和 `CURRENT_STATE.md` 恢复喜鹊儿主线、接入条件和 App 内验收项。保留独立原型的历史证据。
- 下一步：具备可用的源码或授权扩展入口后，从喜鹊儿正常登录后的课表界面接入缓存。

## 2026-11-29 00:25 +0800 · 喜鹊儿 APK 普通重签对照

- 操作与产物：取 `最新版.apk`，用本地测试证书普通重签，先用默认签名方案，再以与原版一致的 v1/v2 复测。6102 个非签名文件内容一致，签名与对齐检查均通过。运行证据在忽略目录 `patch/out/qx-baseline.5nLz6Ve6/` 的 `play-verified-compare.txt`、`play-v12-compare.txt` 及对应启动日志。
- 环境：首轮开发镜像的原版也退出。复测触发了模拟器镜像路径回落，已用显式路径修正。最终 AVD 核实 `user`、`release-keys`、无 `su`、飞行模式开启、Wi-Fi 关闭。只安装本轮测试包，退出时关闭 AVD。
- 结论：原版稳定进入登录页。两种普通重签包均卡于开屏并反复自退出。具体检查点未定位。
- 下一步：获得能保留校验并正常运行的喜鹊儿构建入口后，接入 App 内本人课表缓存。

## 2026-11-29 00:31 +0800 · 补查喜鹊儿启动退出与开发入口

- 操作：在相同发行版 Android 11 AVD 重新启动原版和 v1/v2 重签包，采集进程归属、活动状态及系统退出记录。日志位于忽略目录 `patch/out/qx-baseline.5nLz6Ve6/` 下的 `official-trace*` 和 `standard-v12-trace*`。
- 结果：原版进入 `LoginActivity`。重签包在观察窗内仍留在 `LogoImageActivity` 并反复自行退出。两组都出现 `CoreComponentFactory` 缺失提示，无法单凭这条提示解释分歧。日志无明确签名失败提示。
- 接入核对：已查学校定制服务和使用手册，未找到公开的首页或周课表扩展接口，也未发现可构建的宿主工程。来源见 [当前状态](CURRENT_STATE.md#可用接入入口)。
- 下一步：需可正常构建的喜鹊儿工程或厂商提供的开发包，才能改动并验证 App 内的本人课表功能。

## 2026-11-29 00:43 +0800 · 本人周课表源码补丁

- 操作与文件：核对 `WeekCourseFragment` 三条成功分支、选择周次和原生渲染入口。新增 `patch/timetable-source/`，在正常响应中持久化本人周课表，在断网命中时沿用原渲染。失效或切换账号、学校、角色、学期、周次的回调按请求快照拦截。
- 验证：补丁应用及 Java 语法检查通过。Android 11 运行时合成测试通过，覆盖空课表、分账号、过期本周、坏响应保护及独立进程重启；临时证据在 `patch/out/timetable-source-check/storage-smoke.txt`。
- 结论：源码级周课表读写已接，验证范围是应用副本和存储组件。可启动宿主和喜鹊儿内端到端验收仍待完成。
- 下一步：补首页渲染和来源确认，再接在线刷新、预取和退出清理。冷启动和快捷入口仍须保留应用自己的会话检查。

## 2026-11-29 00:52 +0800 · 本人首页课表源码补丁

- 操作与文件：新增 `patch/timetable-source/home-cache.patch`，接上 `Home_F` 正常结果分支、首页断网读回和视图销毁后的请求失效。缓存独立保存当天数据，学期未查到时可按账号读取有效整周，沿用首页原生渲染。
- 验证：两份源码补丁应用检查、Java 语法检查通过。Android 11 存储样例覆盖跨日校验、当天快照与整周数据分离、账号与学期隔离，以及独立进程重启。临时证据见 `patch/out/timetable-source-check/home-storage-smoke.txt`。
- 新发现：清单将 `SetActivity` 放在独立进程，首页和周课表位于默认进程。显式退出清理需跨进程失效，单进程变量不足。请求入口 `r(..., false)` 抑制弹窗，仍需核验是否发出网络请求。
- 下一步：补跨进程退出清理，以及可实际拉新的静默刷新路径。喜鹊儿宿主的安装和原生页面联调仍待验证。

## 2026-11-29 01:00 +0800 · 课表缓存跨进程退出清理

- 操作与文件：在独立进程的 `SetActivity` 退出确认插入课表快照清理。`Home_F` 和 `WeekCourseFragment` 的请求绑定磁盘会话标记。文件锁将换代和缓存读写串行化，磁盘标记更新后回收旧目录。退出清理覆盖本功能的所有账号快照，原登录跳转沿用原代码。
- 验证：三份原生源码补丁应用及 Java 语法检查通过。Android 11 两个独立进程复现晚到回调已失效，注销后重启无旧缓存，新会话可写回。旧格式首代快照可读。其他应用文件的合成哨兵保持完整。临时日志见 `patch/out/timetable-source-check/logout-storage-smoke.txt`。
- 下一步：接实际网络刷新、内容变化判定和预取，再完成原 App 冷启动及宿主联调。

## 2026-11-29 01:09 +0800 · 本人首页课表静默刷新

- 操作与文件：`refresh-request.patch` 经本人范围核验接入原网络请求链，跳过旧 ACache 的读回。保留原响应处理与会话校验。`home-cache.patch` 先读本地，接通首页正常查课表的三个成功分支。`OwnWeekCache` 以内容决定替换，忽略根层 `updatetime` 和 JSON 对象字段顺序。
- 验证：四份补丁应用及 Java 语法检查通过。替身测试执行补丁中的请求入口方法，确认绕开旧 ACache、静默进入传输、重复请求抑制及拒绝其他账号。Android 11 存储测试验证时间戳不重写、课表变更持久化、坏响应保旧及跨进程退出回归。临时日志见 `patch/out/timetable-source-check/refresh-route-smoke.txt` 和 `refresh-storage-smoke.txt`。
- 下一步：周课表接同一刷新路径，处理已显示周次被渲染器更新后的请求快照，再加全学期预取和 App 冷启动。带真实会话的喜鹊儿宿主联调待完成。

## 2026-11-29 01:19 +0800 · 本人周课表静默刷新

- 操作与文件：`week-cache.patch` 接入周课表三条成功分支及备注请求，缓存先画，变化才替换。保留原始请求周次，同时在渲染后记录实际显示周次，旧选择的回调失效。未命中且断网时显示未缓存提示。
- 验证：四份源码补丁应用及 Java 语法检查通过。Android 11 执行从周课表补丁提取的调度代码，使用视图及传输替身覆盖隐式周次更新、跳过重绘、坏数据保留、渲染失败回画、切周旧响应及断网未缓存。存储与跨进程退出回归通过。日志见 `patch/out/timetable-source-check/week-route-smoke.txt`。
- 下一步：接按需预取和学期缓存，完成保留原会话检查的启动与快捷入口源码。原生宿主和真实账号验收待完成。

## 2026-11-29 01:29 +0800 · 本人整学期课表限速预取

- 操作与文件：`OwnSemesterPrefetch` 从首页及周课表正常成功回调启动，只用 App 确认的当前学期和响应周数。跳过已有快照，逐周补记，通过同一本人静默请求链读课表和备注。请求至少间隔 3 秒，其他账号、退出和过期回调停止本批任务。
- 验证：原生补丁应用和 Java 语法检查通过。Android 11 替身传输验证备注与周次一起限速、忽略已缓存周、合并重复触发、切号与退出后旧回复失效。存储测试验证预取不会覆盖前台缓存。临时证据见 `patch/out/timetable-source-check/prefetch-smoke.txt`。
- 下一步：补学期持久化、正常授权下的冷启动和同应用快捷入口。原生宿主及真实账号联调待完成。用户要求本项提交后休眠 4 小时 5 分钟再继续。

## 2026-11-29 05:42 +0800 · 断网恢复本人学期列表

- 操作与文件：`OwnWeekCache` 按账号和会话持久化学期编号、名称及当前标记。`home-cache.patch` 写入首页正常取得的列表。`week-cache.patch` 写入周课表正常取得的列表，原生视图创建后在断网时恢复选项及当前学期。原登录、开屏和会话检查位置沿用宿主流程。
- 验证：四份补丁应用及 Java 语法检查通过。Android 11 以页面替身验证视图创建后恢复、换号丢弃旧结果、缺缓存提示及在线走原入口。存储验证重启读回、异常列表保旧、退出后晚到的学期响应无法重写。临时日志见 `patch/out/timetable-source-check/semester-cold-smoke.txt`。
- 下一步：在可正常启动、保留校验的宿主上完成开屏断网与快捷入口联调。此次未构建完整喜鹊儿 APK。

## 2026-11-29 15:00 +0800 · 恢复真实 APK 构建主线

- 操作：按用户指出的断点重读 `b3328a7:HANDOFF.md`、`patch/README.md`、当前未提交工作树及 454 明文 DEX；确认不再以 jadx Java 树作为可交付路径。
- 环境：工作区已有 Android 33 / build-tools 33.0.2，JDK 17 位于 Amazon Corretto 17，D8 使用 `dsh-vm/sdk/cmdline-tools/latest/lib/r8.jar`。该 Docker/Sandbox 环境下模拟器与 ADB 需要正常宿主权限。
- 修复：构建脚本已从零生成扁平基线、强制调用 `patch_roster.py`、覆盖旧 `classes7.dex`，并把 manifest provider 匹配改为属性顺序无关；新增 `patch/make_flat_base.py` 和 manifest 回归测试。
- 新增：App 内 `qx.OfflineTimetableActivity` 已实现并提交为 `a9fded7`，支持学期、周次、课程详情、缓存刷新和进入完整 App；JDK 17 与 D8 编译通过。
- 基线：旧 `patch/out/qx-454-probe-roster.apk` 在 Android 11 arm64 模拟器重新安装成功，签名自检未触发，冷启动进入 `LoginActivity`。该包仍是 11 月 10 日旧产物，不能作为本轮交付。
- 下一步：完成真实目标类 `smali` 插桩，执行 `patch/build_probe.sh` 新构建、验签、安装和冷启动/Shortcut 联调。

## 2026-11-29 15:32 +0800 · 产出并安装真实 APK

- 操作与文件：完成 `patch/patch_smali.py`，将回调包装、缓存登录、ACache 秒回、版本检查短路、BaseApplication 水合/会话守卫和显式注销接入真实 smali；执行 `QX_CLEAN=1 bash patch/build_probe.sh` 从官方 APK 和明文 DEX 重新构建。
- 产物：`patch/out/qx-454-probe-roster.apk`，74,224,856 字节，SHA-256 `383f17fa55ca0789192f3496ffb9539493880885982a322241949306544f8dd4`；v1/v2/v3 验签通过，含 7 个 DEX 和 `qx.OfflineTimetableActivity`。
- 模拟器：安装到 Android 11 Play Store `user/release-keys` 镜像，冷启动进入 `LoginActivity`；直接启动 `qx.OfflineTimetableActivity` 成功并截图到 `patch/evidence/qx-offline-fresh-user.png`。
- 修复：首次安装测试发现 `da.b.o` 缓存短路造成 `VerifyError`；补上分支合流所需的类型值后重新构建、安装，登录页与 Shortcut 入口均不再崩溃。
- 未完成：使用测试账号登录时服务端返回“无法连接教务系统”，因此尚未完成真实课表查询、预取和飞行模式冷启动验收。未把本地渲染结果当作真实账号数据。

## 2026-11-29 15:41 +0800 · 纠正为仅原生首页/周课表

- 触发：用户明确否定独立课表页面，要求只在喜鹊儿内部缓存并显示。
- 操作：移除 `qx.OfflineTimetableActivity`、`patch_resources.py`、`shortcuts.xml` 及 Manifest Shortcut/Activity 注入；构建链只保留原生 `Home_F` / `WeekCourseFragment` 响应回调、ACache 秒回、缓存登录和后台预取。
- 新产物：`patch/out/qx-454-probe-roster.apk`，74,212,501 字节，SHA-256 `2569e4f56d10a3e17622a0fc98c0f166d6267482fba6fcea89f724b33ab469e4`；v1/v2/v3 验签通过。
- 实装：Android 11 Play Store `user/release-keys` 镜像安装成功，冷启动进入原生 `LoginActivity`；尝试启动已删除的 `qx.OfflineTimetableActivity` 返回 Activity 不存在。
- 结论：最终 APK 不再包含独立课表界面或独立 App；缓存数据只供喜鹊儿原生页面使用。

## 2026-11-29 16:20 +0800 · 修复原生页面转圈入口

- 反馈：用户实测冷启动仍转圈、首页和课表均等待网络；断网时被清登录态。
- 根因：此前只在 `da.b.o` 的旧 ACache 计时器末端短路，`Home_F` / `WeekCourseFragment` 仍先进入 `da.b.n` 创建请求和等待状态；开屏版本/自动登录失败回调仍直接清缓存或跳登录。
- 修复：在 `da.b.n` 入口依次同步处理缓存版本、本人原生课表/学期缓存、缓存登录；命中直接回调原生页面并返回，不再创建转圈/倒计时。后台刷新改为 800ms 后静默进入原网络链；静默请求不再读取旧 ACache。
- 登录保护：`LogoImageActivity$a/$b/$l/$p` 与 `Main$s/$t/$u` 的启动失败回调在有本地会话时转回原生 `Main`，不再清空缓存登录。
- 新产物：`patch/out/qx-454-probe-roster.apk`，SHA-256 `c3d34ab99375e592c8175cb3a02fddb9980bcbe1ef99eb5a9f7d76f08f2ee2e1`；v1/v2/v3 验签通过，Android 11 user 镜像安装并冷启动无崩溃。

## 2026-11-29 16:46 +0800 · 定位并修复原生 Main 闪退

- 触发：用户实测登录态冷启动闪退。未连接用户手机，因此在 Android 11 Play Store `user/release-keys` 模拟器写入仅用于诊断的合成登录缓存复现。
- 真实现场：`java.lang.VerifyError`，`da.b.n(Context,String,da.b$e)` 的寄存器 `v1` 被验证为 `Map`，但 `tryCachedTimetable` 第二个参数要求 `Context`。栈顶由 `Home_F.p1 -> Home_F.initView -> Home_F.onCreateView` 触发，进程被 Android 杀死。
- 修复与文件：重排 `patch/patch_smali.py` 中 `v0..v5` 调用布局；`TimetableHooks` 缓存回调改为下一轮主线程投递并捕获异常；`SessionBackup` 在原生清空 `AllTopic`/`personMessage` 后恢复应用私有会话；补齐启动成功/失败回调守卫；空 `ModuleVerInfo` 补为 `[]`。
- 构建：`QX_CLEAN=1` 从 `最新版.apk` 与 `analysis/latest/unpacked/plain/classes{,2,3,4,5}.dex` 解包、打补丁、编译 `classes7.dex`、重打包、对齐与签名。
- 产物：清理诊断网络钩子后最终为 `patch/out/qx-454-probe-roster.apk`，74,216,597 字节，SHA-256 `1d7bb2be9478a12c4485e420a75d77e979a3caf5d78bf69c2e47b7faf13fbc8e`；v1/v2/v3 验签通过。
- 运行证据：合成登录态可进入原生 `Main`，最终日志无 `FATAL EXCEPTION` 和 `VerifyError`；清空模拟器测试数据后全新冷启动 639 ms 显示 `LogoImageActivity` 并进入原生 `LoginActivity`，无闪退。截图 `patch/evidence/qx-final-login-20261129.png`。
- 限制：合成账号不是服务器有效会话，不能冒充真实课表、3 秒预取或飞行模式完整验收。仍需用户保留数据覆盖安装后，以有效登录态测试；安装后续包必须使用 `adb install -r`，不得先卸载。

## 2026-11-30 17:17 +0800 · 觅 TA 同班关系组件

- 核对：以 `b974641` 为基线。组件接收本人教学班和按查看者授权的共享关系快照。
- 实现：在 `mita-network/` 加入原生 Android 深度滑块、后台分批搜索、列表和构建脚本。
- 验证：合成数据测试通过，覆盖 1/2 步、重复名单、不可达成员、5000 行重复名单、512 层和取消。使用 Android SDK 35 编译生成 `mita-network.aar`，D8 API 21 转换通过。
- 下一步：由授权宿主提供共享数据源，接入觅 TA 页面后完成 Android 界面和真实会话验收。

## 2026-12-01 00:27 +0800 · 觅 TA 组件接入喜鹊儿后端并编译 APK

- 核对：检出 `origin/feat/mita-network-panel`（`1eb6cd6`），确认其仅含 `mita-network/` AAR 组件，未接入宿主页面与喜鹊儿 `da.b` 后端。
- 实现：在 `MitaNetworkView` 增加行点击/深度变更监听与保深度重绑接口；新增 `patch/src/qx/MitaNetworkActivity.java`、`patch/stubs/t9/g.java`，补全 `patch/stubs/t9/m.java` 与 `TimetableHooks.sendSilent`；接入 `MitaEntry`、`ProbeHook`（`MitaNew2Activity` 浮层入口）、`patch_manifest.py`、`test_patch_manifest.py` 与 `patch/build_probe.sh`。
- 验证：`CourseNetworkSmoke`（AAR 构建）与 `test_patch_manifest` 通过；`QX_CLEAN=1` 执行 `patch/build_probe.sh` 全量产出 `patch/out/qx-454-probe-roster.apk`（74,237,077 字节，SHA-256 `ea56b8166dbf669f4d29a5741da660f476017a8bcf4be70de082784c37b0fe51`），`classes7.dex`（124,812 字节）含 `qx.MitaNetworkActivity` 与 `qx.mita.*` 且无 stub 泄漏，`aapt2` 与 `apksigner verify`（v1/v2/v3）通过。
- 不足与下一步：本轮未连接真机或模拟器的有效学校会话实测 `MitaNetworkActivity`；需在设备上保留数据覆盖安装（`adb install -r`）并登录后验证一层同班名单与授权二层扩展。

## 2026-12-07 18:05 +0800 · 选课「学业服务-正选」鉴权静态分析

- 触发：用户问正选提交的选课请求是否存在类似觅Ta 的弱鉴权（可本地制造的立即选课参数 / 由服务端抽签决定的参数）。
- 方法：Team Lead + 3 个并行分析员（传输层 / 客户端门禁与结果语义 / 外部协议佐证），只做静态阅读、本地算法复算与公开资料检索，未构造或发送任何真实请求。
- 产物：`analysis/选课正选鉴权静态分析.md`（汇总）+ `analysis/选课鉴权-传输层.md`（347 行）+ `analysis/选课鉴权-客户端门禁与语义.md`（432 行）+ `analysis/选课鉴权-外部协议.md`（294 行）。
- 关键结论：① 正选走 `da.b/ba.b` 统一签名 POST（`param/param2/timestamp/echo/encrptSecretKey/xqerSign` + `token` + `appinfo`），与觅Ta 同一传输栈；签名私钥由包内常量（`yt6n78` + 种子）可离线复现，`xqerSign` 只是防篡改；② 客户端 0 处「抽签/中签/志愿/立即选课」，提交结果只按 `zxjg=="0"` 渲染「提交成功/提交失败:reason」；③ 「提交≠选中」：河南大学 2026-12-01 通知第一轮随机抽签、江汉按绩点批量筛选、海大页签不代表选中，升达退补选先到先得；④ 客户端门禁只有 `prohibit`（`SkbjActivity.java:138-141`）、业务须知、二次确认、课程范围必选，时间窗/学分上限/名额均只展示；⑤ `zsxk_zl` 直连模式下 `da/b.java:1412-1428` 原样 map 不加密，是学校配置相关的潜在弱面；⑥ 提交请求 step 与字段全集在 `libkdvmp.so` VMP（`GregoryActivity` 88 native、外层 0 Java 体），静态不可判定。
- 文档更正：`CLAUDE.md` 的「POST 表单与 GET query 两种形态」应为「主通道一律 POST 表单」；「觅Ta 请求无令牌无签名」应为「明文参数无 token，但请求外壳带 token，签名可复现」。
- 下一步（未执行，需本人账号与学校授权）：抓一次正选提交看 `param` 明文；对照测试 timestamp/echo 重放、窗口外提交与超限提交的服务端行为。

## 2026-12-07 23:20 +0800 · 修复同班关系滑块档位跳变（1、2、∞）

- 触发：真机使用反馈，深度滑块只有「1 步、2 步、∞」三档，2 之后直接跳到 ∞。
- 根因：`MitaNetworkView` 的档位上限由发现进度驱动（`maxFiniteDepth` 初值 2，只有遍历到第 3 层才会增长），而最深一档被映射成 `ALL_DEPTHS`(∞)。要发现第 3 层必须先选到第 3 层 → 自锁，第 3 档永远是 ∞；宿主侧 `MAX_EXPANSION_DEPTH=3` 又把 ∞ 夹回 3，∞ 与上限同名不同实。
- 修复：档位改为固定上限 `maxDepth`（宿主 `setMaxDepth(MAX_EXPANSION_DEPTH)` 注入，默认 3），滑块范围 `0..maxDepth-1` → 1…N 步，删除 ∞ 档与发现驱动的 `maxFiniteDepth` 增长（`mita-network/src/qx/mita/MitaNetworkView.java`）。
- 顺带修掉同类缺陷：`MitaNetworkActivity.maybeExpandToDepth` 原先允许一次跳到目标层（1→3）却只跑了一跳，导致第 3 层标注完成但数据为空；改为一跳一跑、完成后按 `pendingDepthTarget` 续跳，降低深度则立即停止续跳。
- 验证：`bash mita-network/build.sh <android-33/android.jar> /tmp/mita-check.aar` → `CourseNetwork smoke checks passed`；`patch/src` + `patch/stubs` + `mita-network/src` 全量 `javac -source 8` 通过；`patch/build_probe.sh` 重编 APK。
- 产物：重编 `patch/out/qx-454-probe-roster.apk`（= `qx-454-probe.apk` = `qx-454-probe.apk`），74,237,077 字节，SHA-256 `50e165105bdcf12bd22f85cf5f7fc7c4d00f183a955be41792951aa2d9cf06f1`；`classes7.dex`（125,512 字节）已确认含 `setMaxDepth` 且不含 `∞` 字形。
- 未做：真机验证（无有效学校会话）；「滑块嵌入原版搜索页」仍未做，现有入口仍是独立 `MitaNetworkActivity`；单跳仍受 `MAX_PEOPLE_CHECKED_PER_RUN=20` 限制，第 3 层在超 20 人的班上可能只覆盖前 20 人。

## 2026-12-08 00:05 +0800 · 滑块嵌进原版觅Ta 查找页（不再另开界面）

- 触发：用户指出上一轮仍是独立 `MitaNetworkActivity`，要的是在原版搜索页里做层数滑块、无缝救回原版查找。
- 实现：把原 Activity 的引擎与 UI 整体下沉为 `patch/src/qx/MitaNetworkPanel.java`（`extends LinearLayout`，构造即拉数、脱离窗口 `release()`）；`qx.MitaNetworkActivity` 缩成兜底外壳；`qx.ProbeHook` 在 `onActivityResumed` 命中 `MitaNew2Activity` 时把面板挂进 `android.R.id.content`（下方 58%，标题栏「收起」可回原版查找条件）；`qx.MitaEntry` 直接进原版页。面板新增本地筛选框（姓名/班级），`MitaNetworkView.setFilter()` 做行过滤（BFS 前缀 + 关键词，状态栏显示「匹配 x / y」）。
- 原因：原版「按条件查找」2026-11-20 起服务端返 HTTP 200 零字节、客户端 `callbackError` 空实现 → 只转圈。面板把 `getKb&step=skbjmc` / `getSettings&step=getMITA` / `judgeBlackList` 这条仍可用的按 uuid 取人链路搬回该页。
- 验证：`javac --release 8`（patch/src + stubs + mita-network）通过；`CourseNetwork smoke checks passed`；`patch/build_probe.sh` 重编；android-30 arm64 模拟器 `adb root` 直启 `MitaNew2Activity`，logcat 出现 `mita panel embedded into MitaNew2Activity`，截图 `patch/out/evidence/mita-embed-20261207.png`（工具栏「刷新/扩展层/收起」+ 筛选框 + 「关系深度 1 步」滑块 + 结果区，原版姓名/身份/性别/专业/籍贯条件仍在页面上半部）。
- 产物：`patch/out/qx-454-probe-roster.apk`（= `qx-454-probe.apk` = `qx-454-probe.apk`），SHA-256 `387f95638b1d11be0f250a36be4381987b90d942ee5a8908d20ea9845dab80ee`；`classes7.dex` 含 `Lqx/MitaNetworkPanel;`、`setMaxDepth`、`筛同学`。
- 未做：真机登录态下的一层名单/多层扩展实测（模拟器无学校账号，面板停在「未登录」）；模拟器里应用弹「不支持在root环境下运行」是 adbd root 触发，与改动无关。

## 2026-12-08 00:06 +0800 · 原版「查 找」接管落地 + 去掉自作的条件入口

- 触发：用户连否两版——底部自带搜索框、「扩展层」工具栏、深度只给 3 档都不对；要的是原版页自己的条件 + 原版「查 找」按钮驱动关系网。
- 改动：① 删除面板自带的搜索框、「刷新」、「扩展层」工具栏，面板只剩「关系深度 N 步」滑块 + 结果列表 + 扁平「收起」；② 深度上限 3 → 6（`MAX_EXPANSION_DEPTH`），理由写进 README：每加一层要逐人拉课表核验同班，单次预算 20 人/48 门课，第 6 层基本吃满，再加只会空转；③ `ProbeHook.hookOriginalSearchButton` 接管 `activity_mita_text_cz`：点击监听 + `OnTouchListener` 冗余 + 600/2000 ms 重设，另把 `activity_mita_edit_xm` 设成 `IME_ACTION_SEARCH` 作为第二条入口；④ `applyOriginalQuery` 只读原版姓名框（过滤 hint「姓名」），无数据时不再用「已按…步列出」盖掉引擎状态行；⑤ 面板高度 58% → 45%，收起按钮由 Material `Button` 改扁平蓝色 `TextView`，贴近原版页风格。
- 关键发现：无条件/无会话时原版「查 找」是 `enabled=false`（uiautomator dump 实测），disabled 的 View 根本不派发触摸/点击——所以监听接管必须在按钮可点时才有意义，故加触摸监听与姓名框回车两条兜底，并让面板自身不依赖该按钮。
- 调试弯路（记下来别再踩）：模拟器里 `input tap` 对整页无效，误判为「触摸没到 View / 监听被覆盖」。真因是 ① Google 日历的 `WhatsNewFullScreen` 全屏 OOBE 窗口抢焦点（`dumpsys window` 的 `mCurrentFocus` 是 Calendar，不是本页）；② `adb root` 下本页会弹「不支持在root环境下运行」并在 ~9 s 后自杀，窗口失去输入能力。判断触摸问题前先看 `mCurrentFocus`。
- 验证：`patch/build_probe.sh` 重编通过；模拟器装包后 `am start … --ez qx_selftest true`（1.2 s 自点）日志出 `mita original search hooked` → `mita original search -> network`，面板状态行未被覆盖，无 `mita name editor hook failed`；截图 `patch/out/evidence/mita-embed-20261208.png`。
- 产物：`patch/out/qx-454-probe-roster.apk`，74,237,077 字节，SHA-256 `0bf5e36cfc9f2fea96ae3a010b19f243b510f8d41048d0cf3c3cd72226fef1a1`；`classes7.dex` 128,988 字节。
- 未做/待真机：有效学校账号下的第 1 层名单与多层扩展（模拟器无账号，面板停在「未登录」）；原版条件里只有姓名能被本地面板消化，身份/性别/专业/籍贯/入学年级随原版服务端一起失效，点击后摘要行会明写「其余原版条件随服务端失效」。

## 2026-12-08 00:30 +0800 · 修白底白字、接上原版筛选、清掉自拟版本号

- 触发：用户三条——① 分支名 `feat/454.114-mita-network` 里的 454.114 是我自拟的伪版本号；② 关系网名单白底白字；③ 原版页的筛选条件没被用上。
- 版本号：APK 实测 `versionName=2.6.454 / versionCode=181`，没有任何 454.114。分支改名 `feat/mita-network-panel`；README/状态/日志标题里的 454.114 全部清掉，`qx-454.114-probe.apk` 别名也不再提。
- 白底白字根因：`android.R.layout.simple_list_item_2` 的 `text1/text2` 取宿主主题的 `textColorPrimary/Secondary`，宿主在蓝底栏主题下把它们设成白色；且原实现用适配器级 `styled` 旗标只在首个视图上设色，复用视图（第 2 行起）仍是默认白色。修复：每次 bind 都显式设色（`#1E2430` 16sp / `#6B7280` 12sp）+ 12dp 内边距，ListView 白底、`#ECEDF1` 1px 分隔、`cacheColorHint` 白色；深度标签与状态行也一并定色。
- 筛选：原版六个条件全读（姓名/身份/性别/专业/籍贯/入学年级），`MitaNetworkView` 新增 `RowFilter` 由宿主注入；姓名按显示串包含匹配，性别/专业/籍贯/年级用名单自带字段 `xb/zy/jg/rxnj`，缺字段的条件不参与并在摘要明写「未生效 X（名单不含）」；身份=教师恒 0（关系网只含学生）。另外给五个胶囊与三个输入框挂监听，条件一改就重筛，不依赖 `enabled=false` 的「查 找」。
- 选中态机制（实测）：胶囊的选中是**背景 drawable**——选中项 `bg=<hash>`，未选中 `bg=-1`（无背景），`isSelected/isActivated` 恒 false。`selectedPill` 因此先看状态位、再按 ConstantState 找异类；日志 `mita pills …` 留证。同理可判定初始态 学生+不限。
- 自检手段（都在代码里、靠 intent extra 开关）：`--ez qx_demo true` 注入 4 个假人验证配色；`--es qx_demo_conditions "gender=女"` 注入条件验证过滤；`--ez qx_selftest true` 1.2 s 自点「查 找」。截图 `patch/out/evidence/mita-rows-20261208.png`（4 行深色字）、`mita-filter-gender-20261208.png`（已筛 性别 女 · 匹配 2/4）。
- 构建脚本加了 `QX_DEBUG_EXPORT=1` 开关：临时把 `MitaNew2Activity` 置 exported，好在**非 root** 的模拟器上用 shell 直起（默认关，产物 exported=false 已核对）。
- 模拟器交互仍不可用（记录事实，别再绕）：非 root 直起后应用约 1.3 s 自行 `System.exit(0)`（`Load SignatureKiller library failed` + 环境判定），root 下约 9 s 后自行退出；`input tap` 无论哪种模式都打不进去，所以胶囊点击只能靠上面的机制证据 + 注入条件验证，真机才做得了点击验收。
- 验证：`CourseNetwork smoke checks passed`；`patch/build_probe.sh` 重编；装包后 demo 截图与日志如上。
- 产物：`patch/out/qx-454-probe-roster.apk`，74,241,173 字节，SHA-256 `7d8bca2c9c4db9721d18adefef7716089f9dd7d206564872e7d37ef11cb249b4`；`classes7.dex` 138,452 字节。

## 2026-12-11 01:00 +0800 · 装机前自审：三路只读审查 + 按结论返修

- 触发：用户要求在他实机测试前自己先审一遍 bug 与体验问题；指定可用信息办🍑 的 SWE2.1 当子代理（实测该模型经 workflow/subagent 返回 null 不可用，改用主代理 deepseek-flash 跑三路并行只读审查）。
- 审查分工：① 功能正确性/稳定性；② 真实手机 UX（含按 1080x2340 截图做像素级几何测算）；③ 补丁侵入性与上线风险。三路都未改文件，结论按 blocker/major/minor 给出 文件:行号 + 触发条件 + 后果 + 改法。
- 审查确认「没问题」的部分（省得再查）：BFS 引擎在空名单/重复 id/自环/超深链下安全；所有集合只在主线程读写、worker 拿的是深拷贝快照，无竞态；`getIdentifier`/JSON 解析全有 null 与 try 兜底，无崩溃路径；`release()` 能停掉本 Handler 全部延时与遍历线程；`onActivityResumed` 有 tag 判重不会重复挂载；`t9.g.a` 六参顺序与真实 BkUtil/原版调用一致；stub 与真 dex 的方法/字段签名全部对得上；未使用 minSdk 21 以上 API。

### 按审查结论修掉的（本次改动）

1. **面板压住原版条件区（blocker）**：高度不再用整屏 45% 写死。改为在 `applyPanelHeight` 里按「原版「查 找」底边以下的剩余空间」与 45% 取小值，监听 container 布局变化重算；剩余空间 <120dp 时自动收起到标题栏，空间恢复（≥220dp）自动展开。实测 1080x2340：面板顶 y≈1362，按钮底 y≈1225，不再遮挡。
2. **面板压住年级滚轮（blocker）**：不再挂到 `android.R.id.content`，改挂到原版根 FrameLayout 的 `picker_rel` **之前**（`container.addView(panel, 1, lp)`），滚轮与「确定」的 z-order 回到面板之上；取不到结构时回退到 content。
3. **条件只在首次读取时定型（blocker）**：`applyConditions` 把 `anyXb/anyZy/anyJg/anyNj` final 进 RowFilter，名单后到就永久失效。现在记住 `lastConditions`，一层名单落库与每层扩展完成后 `refreshFilter()` 重建过滤器。
4. **改条件顺带点火网络扩展（major）**：`applyConditions` 里删掉 `maybeExpandToDepth`；扩展只由滑块与层完成回调触发。加载中也不再用条件摘要盖掉「正在核验 3/20」这类进度。
5. **加载中拖滑块被静默丢弃（major）**：`pendingDepthTarget` 的赋值移到 `loading` 守卫之前，跑动中拖到 6 步会在当前跳结束后续跑，滑块与数据不再对不上。
6. **每层只查前 20 人却宣称「第 N 层完成」（major）**：frontier 超过单次上限时标 `partial`，不推进 `loadedDepth`，下一轮从同层接着查（`checkedPeople` 自然排除已查的），直到真正见底；摘要写「本层人数超过单次上限，正在分批继续」。
7. **48 门上限静默丢课（major）**：新增 `cappedCourses` 计数，摘要明写「N 门课超上限未拉取（关系网不完整）」。
8. **抢宿主监听（major）**：条件监听从「给胶囊挂 OnTouchListener + 输入框挂 TextWatcher」改为 **500ms 轮询 `readConditions()` 比对**，不再顶掉原版自己的监听；`getIdentifier` 结果做 id 缓存，轮询代价可忽略。年级滚轮改为结构修正后不再需要收起面板的 hack，相关代码删除。
9. **「查 找」触摸兜底注释与事实不符（major）**：disabled 的 View 根本不会咨询 `OnTouchListener`，原注释与「兜底」说法是错的。现在注释写明它只对可点状态有效，并把触摸接管改为**吞掉事件**（DOWN/UP 返回 true），避免原版监听再发一轮返回 200 空包的旧请求；`performClick()` 自检仍保留但注明是合成点击。
10. **胶囊选中态判定可能整体失效（major）**：`selectedPill` 增加第三层兜底——比对子 TextView 的 `getCurrentTextColor()`（选中白字/未选中 #333），与背景 ConstantState 判定组合成 `oddOneOut`。
11. **身份选「教师」文案自相矛盾（major）**：改为「已筛 身份 教师 · … · 关系网只含同班学生」，不再谎称「未生效（名单不含）」。
12. **缺字段被静默排除（major）**：`describe` 增加「N 人缺该字段已排除」；`personMeta` 改为「新值非空才覆盖」，不同名单接口的字段完整度互补。
13. **主线程 IO（major，缓解）**：首屏加载从构造函数（`onActivityResumed` 那一帧）改为 `post()` 延后一帧；`collectCachedOwnCourses` 仍在主线程，残留卡顿已记入未做项。
14. **token 失效后 loading 永久 true（minor）**：新增 `abandonRun(token)`，只有当前链才复位 `loading`。
15. **空名单空态永远不命中（minor）**：`postBatch` 结束时把 `worker` 置空，「暂无同班关系数据」这条空态恢复可达。
16. **零匹配无提示（minor）**：状态行改为「当前条件没有匹配 · 共 N 位同学，换个条件即可」。
17. **文案残留**：删掉已移除功能「点「扩展层」查授权二层」「或点「刷新」」；扩展失败提示从「授权二层」改为「继续扩展关系网」；累计口径改为「累计授权 N 人，未能核验 N 人」。
18. **骨架高度/裁字/导航条**：收起高度取标题栏实测高度（大字体不再裁字）；摘要限 2 行；面板补导航条高度的底部内边距（实测三键导航不再压住最后一行）；扩展后恢复列表滚动位置。
19. **隐私日志**：条件原文（姓名/专业/籍贯）与胶囊探针日志收进 `DEBUG_LOG=false`，release 不再每 500ms 打一条含 PII 的 logcat。

### 验证（模拟器，非 root，Android 11 google_apis_playstore）

- 复建 AVD（原 AVD 已不存在），装 debug-export 变体直起页面：`mita original search hooked` → 自点日志 `mita original search -> network` 正常。
- 条件筛选（demo 数据 4 人）实测：`gender=女` → 摘要「已筛 性别 女 · 深度 1 步」、状态「匹配 2 / 4 位同学」；`major=软件` → 匹配 2/4；`identity=教师` → 「已筛 身份 教师 · 关系网只含同班学生」+「当前条件没有匹配」；`name=zzz` → 同样零匹配提示。
- 几何实测（uiautomator bounds）：原版「查 找」[55,1115][1025,1225]，面板标题栏顶 y=1362，不再遮挡；面板底补 220px 导航条内边距后最后一行不再被三键导航压住。
- 「收起/展开」真点击有效（收起后标题栏只剩「展开」）。
- **无法在模拟器验证的**：原版六个条件的真实读取。该页在未登录态下把姓名框/胶囊/「查 找」全部置 `enabled=false`（uiautomator 实测），`input text` 与点击都不会改变宿主状态，因此 `selectedPill` 三种判定与「查 找」真实点击链路要等真机登录后看 `Log.d` 探针（需把 `DEBUG_LOG` 临时打开）。
- 产物：`patch/out/qx-454-probe-roster.apk`，74,245,269 字节，SHA-256 `6561876e3be2bd5b29edce5b6c27f388b6a0cd9b098c53feba697897f3ecb8f4`，`classes7.dex` 143,552 字节；已核对产物 `MitaNew2Activity exported=false`（调试用的 `QX_DEBUG_EXPORT=1` 只用于模拟器直起，未进入该产物）。
- 截图：`patch/out/evidence/mita-panel-final-20261211.png`（面板不再遮按钮、导航条内边距生效、行文字深色）。
- 仍未做：真实账号下的第 1 层名单/多层扩展；`collectCachedOwnCourses` 主线程 IO；姓名框 `IME_ACTION_SEARCH` 是否与宿主 editor action 冲突（真机看是否有副作用）。

## 2026-12-11 17:56 +0800 · 把本地课表缓存读取移出主线程

- 审查遗留项（M5）收口：`collectCachedOwnCourses` 原在主线程做 20 周 × (`request`+`read`) 的加锁文件读 + 每文件 JSON 解析（实测 N≈20 时 50~150ms）。现改为 `loadOwnCoursesAndLayer1` 起 `mita-own-cache` 线程读进局部 `LinkedHashSet`/`HashMap`，读完整理回主线程合并后再走 `continueOwnCoursesOrFetch`，原主线程逻辑不变。
- `extractCoursesFromScheduleJson` 从「直接写字段」改为「写调用方传入的集合」，三处调用点（缓存读、本人课表网络回包、扩展层里他人课表）同步调整。
- 验证：`patch/build_probe.sh` 编译通过；模拟器装 debug 变体直起，面板正常渲染（demo 数据 4 人）。**该路径在模拟器上跑不到**：无登录态时 `startLayer1Load` 在 `j0.a` 检查处就返回，缓存读取分支不会执行，所以「后台线程读缓存」只有编译与静态检查保证，真机登录后才能实测。
- 产物：`patch/out/qx-454-probe-roster.apk`，74,245,269 字节，SHA-256 `1b7c84bc5ef85a2ff56019c0d0f3d2dcdbbd73576633268f7c02aca00b3b1186`，`classes7.dex` 144,752 字节，已核对 `MitaNew2Activity exported=false`。

### 仍未解决 / 无法在模拟器验证（如实记录，不当成已通过）

1. **原版六条件的真实读取链路**：未登录态下宿主把姓名框/胶囊/「查 找」全置 `enabled=false`，无法制造条件变化；`selectedPill` 的三种判定只在 demo 注入下验证过「过滤逻辑」，没验证过「从页面读出条件」。真机登录后打开 `MitaNetworkPanel.DEBUG_LOG` 看 `mita pills`/`mita conditions` 两行即可确认。
2. **胶囊选中态的第三种写法**（只改文字色）从未在真实宿主上出现，属兜底分支。
3. **软键盘弹出时的自动收起**只有代码路径，没有真机键盘实测（模拟器该页输入被禁用）。
4. **姓名框 `IME_ACTION_SEARCH`** 可能与宿主 native 设置的 editor action 冲突，只能真机看。
5. **多层扩展的真实网络行为**（20 人分批、48 门上限、`errcode=-3` 限速）全部未实测，只有合成数据与预算推导。
6. 「收起」后原版按钮是否可点、面板与宿主生命周期在真机上的表现（切后台/锁屏/换账号）未测。

## 2026-12-11 18:03 +0800 · 把「从原版页读条件」这条链路自己验掉了

- 原因：此前把这条列成「只能真机验证」，其实不必——未登录时宿主只是把表单 `enabled=false`，视图对象本身在，可以直接程序化改它们再让我们的读取代码读回来。
- 新增自检开关 `--ez qx_reader_probe true`（demo 之外单独可用）：1s 后依次做四件事并打印一行结果。
  1. 给姓名框 `activity_mita_edit_xm` `setText("张三")` → 断言 `readConditions().name == 张三`（顺带验证 hint「姓名」不会被当成输入）。
  2. 只给性别「女」胶囊换上背景、其余置 null → 断言读到「女」（宿主实际用法）。
  3. 三颗胶囊全部无背景（模拟旧版/未知宿主）→ 断言**退化成不加性别条件**，而不是猜一个。
  4. `activity_mita_layout_stu.setSelected(true)` → 断言读到「学生」。
- 实测结果（Android 11 模拟器，非 root）：`mita reader probe: name=true genderByBg=true genderNeutralWhenNoBg=true identityBySelected=true`。
- 顺带发现并修掉一个真缺陷：原来的「比文字颜色」第三层兜底**会把「男」误判成选中**——性别三颗的默认文字色本来就不一致（不限/男 `#fff`、女 `#333`），选中色又是白色，两者撞色。已删除该兜底（连带 `textColorKey`/`collectTextColors`），改为「判不出就不加条件」，宁可少筛也不筛错。
- 又验了真实触摸链路：自检里把「查 找」`setEnabled(true)` 后，用 `adb shell input tap 540 1170` 真手指点击 → 日志 `mita original search -> network` 只出现一次（触摸监听吞事件生效，没有触发原版空包请求，也没有双触发）。
- 真机验证清单因此缩短为 4 项：软键盘自动收起、`IME_ACTION_SEARCH` 与宿主 editor action 的冲突、多层扩展的真实网络/限速、切后台/锁屏/换账号的会话表现。
- 产物：`patch/out/qx-454-probe-roster.apk`，74,245,269 字节，SHA-256 `f4e36b338167b039259ea3313a36e1d52f3051f82efa67304863bf6066c43be0`，`classes7.dex` 145,352 字节，`MitaNew2Activity exported=false` 已核对。
