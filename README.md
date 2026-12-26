# 时矩 · StudyTimer 2.0.0（开发预览）

一款本地优先的 Android 学习计时、自律和复盘工具。2.0 在 1.9 的功能基础上进行核心改造，不需要 Android Studio 即可通过命令行或 GitHub Actions 构建。

> 本版本为开发预览。源码已进行静态核查，尚未通过实机或 Gradle 编译验证；不建议覆盖唯一的 1.x 安装或唯一历史数据备份。

## 2.0 功能

- 统一计时：正计时、倒计时、番茄钟；共享状态与单调时钟。
- 专注会话持久化：暂停与继续、通知栏控制、恢复未完成会话。
- 学习概览：今日学习、最近七天时长、连续学习天数、目标进度。
- 手动补记：选择日期、科目和分钟数。
- SQLite 学习历史：事务迁移、稳定记录 ID、时间与科目索引；取消 90 天历史清理。
- 数据备份：通过系统文件选择器导出 JSON，兼容旧备份导入，可导出 CSV；2.0 导入保存恢复快照。
- 音频：服务托管白噪音及本地音乐，随专注阶段暂停、恢复；异步加载音频。
- 原有统计、学习日历、待办集、科目管理、成就、自律打卡、主题与提醒功能保留。

## 技术栈

Kotlin、Android 原生 Views/XML、AndroidX / Material Components、SQLiteOpenHelper、SharedPreferences（设置与活跃会话）。
minSdk 26，targetSdk/compileSdk 35，Gradle Wrapper 9.4.1，AGP 9.2.1。
版本名 2.0.0，versionCode 5，applicationId 保持不变（com.example.studytimer）。

## 编译

需要 JDK 21（建议）、Android SDK Platform 35、Build Tools 35.0.0。

Windows PowerShell：

```powershell
.\gradlew.bat testDebugUnitTest lintDebug assembleDebug
```

Linux/macOS：

```bash
chmod +x gradlew
./gradlew testDebugUnitTest lintDebug assembleDebug
```

APK 默认输出：`app/build/outputs/apk/debug/`。

仓库包含 `.github/workflows/android.yml`，提交 PR 或手动触发可在云端构建并上传 APK 与报告。此工作流尚未运行验证。

## 技术结构

- FocusSession：纯 Kotlin 计时与阶段模型。
- TimerSessionStore：会话管理、检查点、状态转换与计时记录去重。
- FocusRunningActivity：共享的全屏计时 UI。
- TimerService / FocusAudioController：后台进度与通知、音频、资源回收。
- StorageHelper：历史数据库、旧记录迁移、按日期索引。
- StudyOverview：纯 Kotlin 学习统计计算。
- BackupManager / CsvExport：备份、恢复及 CSV 序列化。
- 保留 1.9 的四页导航、已有资源及主要业务功能。

## 数据迁移与注意事项

首次运行时迁移现存的旧记录。迁移事务完成后才写入标志；原有 SharedPreferences JSON 不删除。已经被旧版本清理掉的历史记录无法凭空恢复。发现格式错误的记录时，保留原始数据并提示。

备份仅包含学习历史与可移植的设置，不包含本地音乐/背景图片文件、设备权限或正在进行的会话。升级前仍建议先导出 1.9 备份；安装覆盖需要与旧 APK 兼容的签名。

现代 Android 可能延迟后台调度，深度休眠/设备厂商后台限制下计时完成提醒仍需真机验证；跨日计时目前仍按保存日期归属。

详细验收步骤见 [docs/V2_SMOKE_TEST.md](docs/V2_SMOKE_TEST.md)；修改列表见 [CHANGELOG.md](CHANGELOG.md)。

## License

MIT（沿用原仓库 README 声明）。
