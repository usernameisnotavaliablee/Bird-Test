# 喜鹊儿本人课表源码补丁

目标为喜鹊儿 2.6.454。在应用正常进入首页或周课表后，两个页面均从各自的三个既有查询成功分支写入本人缓存。断网命中时沿用原生界面渲染。切换学校、账号、角色、学期或周次后，已失效请求的结果不进入新的页面状态。

`OwnWeekCache.java` 位于应用的 `com.kingosoft.activity_kb_common.timetable` 包。缓存使用应用私有的免备份目录。指定周次按请求读取，本周记录还需匹配手机日期。首页优先读当天的独立快照，也可用有效整周数据，学期尚未由相应接口返回时同样可读。首页的单日响应存入独立文件。

源码补丁相对于 Java 源码根目录。`week-cache.patch` 修改 `WeekCourseFragment.java`，`home-cache.patch` 修改 `Home_F.java`，`logout-cache.patch` 修改 `SetActivity.java`，`refresh-request.patch` 修改 `da/b.java`。四份补丁均在现有 454 分析副本检查适用性。

首页联网命中缓存时也先显示。`OwnTimetableRequest.java` 对照原始请求参数和当前账号，只允许本人课表及相应学期请求使用静默路径。请求复用喜鹊儿自己的传输及校验。刷新结果只有在课表内容变化时才替换本功能缓存和首页显示。

显式退出清除本功能的所有课表快照。磁盘会话标记和文件锁供两个 App 进程共用，失效请求的结果不会重建缓存。`OwnWeekCacheSmoke.java` 使用合成课表验证读写、兼容和跨进程退出，供开发测试。

仍待接入周课表在线静默刷新、整学期预取和 App 冷启动入口。完整 App 的构建和运行验证需要可用的喜鹊儿宿主工程。
