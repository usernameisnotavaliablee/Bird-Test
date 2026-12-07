# 454.114 觅 TA 同班关系组件

从本人课表的教学班出发。第 1 步显示本人同班同学，第 2 步沿第 1 步同学的共享教学班展开。每人显示最短距离和上一跳。

默认深度为 1 步。滑块档位固定为 1…N 步，N 由宿主调用 `setMaxDepth` 给出（本仓宿主应用 = 3）。档位不再随发现进度增长，也不再保留 ∞：∞ 既等价于上限、又占掉最高的有限档，导致滑块只剩「1、2、∞」。选中比当前层更深的档位时按跳推进，一跳跑完再续下一跳，不跳层。调低深度时立即收起超出范围的列表，当前工作批结束后暂停继续扩展。遍历在后台分批执行，列表只创建屏幕附近的行视图。

## 构建

需要 JDK 11+ 和 Android SDK Platform 35。构建会先运行合成数据验证，再生成 Android 库。

```sh
bash mita-network/build.sh "$ANDROID_HOME/platforms/android-35/android.jar" /tmp/mita-network-454.114.aar
```

## 接入觅 TA

宿主不再另开页面：`qx.MitaNetworkPanel` 在 **原版觅Ta 查找页**（`MitaNew2Activity`）底部内嵌，由 `qx.ProbeHook` 在 `onActivityResumed` 时挂进 `android.R.id.content`，占据屏幕下方 58%，标题栏可「收起」回原版查找条件。面板自带上层数据源（`da.b` + `j0.a` + `OwnTimetableStore`）与本地筛选框（按姓名或班级过滤当前层结果），点击任一行直接 `t9.g.a` 打开 `TaWeekCourseActivity`。

原因：原版「按条件查找」自 2026-11-20 起服务端返回 HTTP 200 零字节包体，客户端 `callbackError` 又是空实现，只会转圈。面板把「按 uuid 取人」链路（`getKb&step=skbjmc` / `getSettings&step=getMITA` / `judgeBlackList`）搬回这一页，让查找重新有结果。

`qx.MitaNetworkActivity` 只剩兜底外壳（原版页打不开时用）。`MitaNetworkView` 仍是可独立复用的组件：宿主提供登录者 ID、本人教学班 ID 与授权快照，调用 `bind` 即可。
