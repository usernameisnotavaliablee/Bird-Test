# 觅 TA 同班关系组件（喜鹊儿 2.6.454）

从本人课表的教学班出发。第 1 步显示本人同班同学，第 2 步沿第 1 步同学的共享教学班展开。每人显示最短距离和上一跳。

默认深度为 1 步。滑块档位固定为 1…N 步，N 由宿主调用 `setMaxDepth` 给出（本仓宿主应用 = 6）。档位不再随发现进度增长，也不再保留 ∞：∞ 既等价于上限、又占掉最高的有限档，导致滑块只剩「1、2、∞」。选中比当前层更深的档位时按跳推进，一跳跑完再续下一跳，不跳层。调低深度时立即收起超出范围的列表，当前工作批结束后暂停继续扩展。遍历在后台分批执行，列表只创建屏幕附近的行视图。层数不能无限开：每加一层都要按人拉课表核验同班，单次运行预算 `MAX_PEOPLE_CHECKED_PER_RUN = 20` 人、`MAX_TOTAL_COURSES = 48` 门课，第 6 步基本吃满预算，再往上只会空转。

## 构建

需要 JDK 11+ 和 Android SDK Platform 35。构建会先运行合成数据验证，再生成 Android 库。

```sh
bash mita-network/build.sh "$ANDROID_HOME/platforms/android-35/android.jar" /tmp/mita-network.aar
```

## 接入觅 TA

宿主不再另开页面：`qx.MitaNetworkPanel` 在 **原版觅Ta 查找页**（`MitaNew2Activity`）底部内嵌，由 `qx.ProbeHook` 在 `onActivityResumed` 时挂进 `android.R.id.content`，占据屏幕下方 45%，标题栏只有「收起」可回原版查找条件。面板没有第二条输入途径：原版页面自己的姓名/身份/性别等条件与「查 找」按钮就是入口——`ProbeHook` 把 `activity_mita_text_cz` 的点击改成 `panel.applyOriginalQuery()`（读原版姓名框 `activity_mita_edit_xm`，喂给 `MitaNetworkView.setFilter()`，并按滑块层数续跳），点击任一行直接 `t9.g.a` 打开 `TaWeekCourseActivity`。

条件怎么落到名单上：原版页的六个条件每次改动（点胶囊、改输入框）都会被面板读一遍并立即重筛，不依赖那个在条件不全时 `enabled=false` 的「查 找」按钮。姓名按显示串包含匹配；性别/专业/籍贯/入学年级按名单自带的 `xb/zy/jg/rxnj` 匹配，名单里没有的字段不参与筛选，摘要行会写明「未生效 X（名单不含）」。身份=教师时结果为 0——关系网只由同班学生构成。

行视图显式配色（姓名 `#1E2430` 16sp、副行 `#6B7280` 12sp、白底 + 1px 分隔线），因为宿主主题把 `textColorPrimary` 设为白色，直接用 `simple_list_item_2` 的默认色会白底白字。

原因：原版「按条件查找」自 2026-11-20 起服务端返回 HTTP 200 零字节包体，客户端 `callbackError` 又是空实现，只会转圈。面板把「按 uuid 取人」链路（`getKb&step=skbjmc` / `getSettings&step=getMITA` / `judgeBlackList`）搬回这一页，让查找重新有结果。原版条件里只有姓名落到本地筛选：`PersonMeta` 只有 `xm/bjmc/xb`，专业/籍贯/入学年级/身份要逐人多发请求，当前不做。

`qx.MitaNetworkActivity` 只剩兜底外壳（原版页打不开时用）。`MitaNetworkView` 仍是可独立复用的组件：宿主提供登录者 ID、本人教学班 ID 与授权快照，调用 `bind` 即可。

## 面板几何与自检开关

- 高度不写死 45%：`qx.ProbeHook.applyPanelHeight` 按「原版「查 找」按钮底边以下的剩余空间」与内容区 45% 取小值，随容器布局变化重算；剩余 <120dp 时自动收起到标题栏，≥220dp 自动展开（键盘弹出/收起就是这条在起作用）。面板挂在原版根 `FrameLayout` 的 `picker_rel` 之前，`入学年级`滚轮不会被盖住；底部补一条导航条高度的内边距，三键导航不压最后一行。
- 条件监听是 500ms **轮询** `readConditions()` 比对，不用 `setOnTouchListener`/`addTextChangedListener`：那些 setter 会顶掉原版自己的监听。条件原文与胶囊探针只写在 `DEBUG_LOG=true` 时，release 不打 PII。
- 自检开关（只认宿主 Intent extra，Activity 未导出，正常启动不会带）：`--ez qx_demo true` 塞 4 个假人数据（跳过网络，且暂停条件轮询）、`--es qx_demo_conditions "gender=女"` 注入条件、`--ez qx_selftest true` 1.2s 后自点「查 找」。构建侧另有 `QX_DEBUG_EXPORT=1` 临时把该页置 exported，只用于非 root 模拟器直起；默认产物已核对 `exported=false`。
