# 离线课表

独立 Android 应用。导入本人课表 JSON 后，断网或强杀进程后仍可查看。长按应用图标可从「查看课表」进入。按学期和周次切换，横滑看一周，点课程看详情。

## 构建与安装

需要 JDK、Android SDK Platform 33、Build Tools 33.0.2。默认读取 `timetable/runs/offline-android/sdk/`，已有 SDK 可用 `QX_SDK` 指定。

```bash
bash timetable/offline/build.sh
adb install -r timetable/runs/offline-android/offline-timetable.apk
```

## 导入

用已保存的本人周课表 JSON 生成导入文件。每个源文件对应一周。多周可一起导入，也可分次补齐。

```bash
python3 timetable/export_offline.py 本人第9周.json 本人第10周.json \
  > timetable/runs/offline-android/import.json
```

没有数据时，可用 `python3 timetable/export_offline.py --demo` 生成虚构样例。将输出文件放到手机可选目录，打开「离线课表」点击「导入课表」。

同学期同周次以新导入为准，其他周次保留。格式或读写失败保留原缓存。应用只读用户所选文件，缓存位于应用私有目录，清除应用数据或卸载即删除。应用没有联网权限，当前更新方式为手动导入。
