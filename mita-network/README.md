# 454.114 觅 TA 同班关系组件

从本人课表的教学班出发。第 1 步显示本人同班同学，第 2 步沿第 1 步同学的共享教学班展开。每人显示最短距离和上一跳。

默认深度为 1 步。滑块档位固定为 1…N 步，N 由宿主调用 `setMaxDepth` 给出（本仓宿主应用 = 3）。档位不再随发现进度增长，也不再保留 ∞：∞ 既等价于上限、又占掉最高的有限档，导致滑块只剩「1、2、∞」。选中比当前层更深的档位时按跳推进，一跳跑完再续下一跳，不跳层。调低深度时立即收起超出范围的列表，当前工作批结束后暂停继续扩展。遍历在后台分批执行，列表只创建屏幕附近的行视图。

## 构建

需要 JDK 11+ 和 Android SDK Platform 35。构建会先运行合成数据验证，再生成 Android 库。

```sh
bash mita-network/build.sh "$ANDROID_HOME/platforms/android-35/android.jar" /tmp/mita-network-454.114.aar
```

## 接入觅 TA

在授权宿主的觅 TA 页面挂载 `qx.mita.MitaNetworkView`，并在主线程调用 `bind`。宿主提供当前登录者 ID、本人课表的教学班 ID、以及当前登录者有权通过觅 TA 查看和扩展的同班关系快照。

```java
MitaNetworkView view = new MitaNetworkView(context);
container.addView(view, new FrameLayout.LayoutParams(
        FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
view.bind(viewerId, ownCourseIds, sharedMembersByCourseId);
```

`sharedMembersByCourseId` 使用 `Map<String, List<CourseNetwork.Person>>`。教学班 ID 按学校、学期和具体开课班区分，成员使用稳定的不透明 ID 和可展示名。快照由授权数据源按查看者过滤，成员对该教学班的共享范围必须允许当前查看者使用。宿主切换账号、学期或共享权限变化时立即调用 `clear()`，再绑定新快照。视图移除时也会释放数据，组件只在内存中保存本次结果。

当前交付为组件和 AAR。接入正式觅 TA 页面需要授权宿主及共享数据源。
