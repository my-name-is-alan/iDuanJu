# 资源包：RSS 与工具平台 MuMu 验收记录

日期：2026-12-17
工作区分支：`feat/rss-web-tools`

## 环境与产物

- MuMu 设备：`emulator-5554`，型号 `PGT-AN10`，Android 12，分辨率 900×1600。
- 正式 applicationId：`app.ziyuanbao`；本次隔离 QA 包：`app.ziyuanbao.legadoport`。
- `aapt dump badging` 确认 application label 为 `资源包`，`minSdk=21`、`targetSdk=35`。
- Debug APK：`android/app/build/outputs/apk/debug/app-debug.apk`。
- 构建使用 JDK 21、本机 Android SDK 和 Clash `127.0.0.1:7897` 代理。

## 构建与 JVM 测试

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest -PidjIsolatedQa=true
```

结果：`BUILD SUCCESSFUL`；App 报告 **123 tests / 0 failures / 0 ignored**。本轮新增的标签备份恢复、搜索与升级覆盖均包含在回归中。

```bash
./gradlew :core:test
```

最终结果：**329 tests / 1 failure / 25 skipped**。唯一失败为开发前已有的 `PluginHostTest.manifestAndBundle`（`mismatched string integrity must fail`），本次未修改该基线问题。新增 `RssFeedParserTest` 的 ifanr 真实样本和 `RssHostParserTest` 原生解析桥接均通过。包迁移导致的 TLS 根证书路径问题已修复，相关 `PluginTlsTest`、`PluginImageHttpTest`、`PluginInstallHttpTest` 随后全部通过。

## MuMu 自动测试

使用两份 APK 均重新安装后，通过 `am instrument` 指定类运行：

| 测试类 | 实际结果 |
| --- | --- |
| `RssStoreTest` | 4 项通过：重开持久化、标签搜索、v1→v2 升级保留状态、事务与删除级联 |
| `RssHomeUiTest` | 筛选并打开文章、HTML 摘要清理、标签和未读状态均通过 |
| `RssArticleUiTest` | 动作/朗读入口、图片/安全链接、顺序富文本组件和字号/图片设置均通过 |
| `RssSpeechControllerTest` | 2 项通过：未操作不提前报错；播放或不可用提示、暂停和停止状态正确 |
| `RssNotificationTest` | 同一文章只通知一次，已读文章不通知 |
| `RssReferencePluginInstrumentedTest` | 真实 QuickJS 的目录、分页、搜索和全文通过 |
| `RssIfanrPluginInstrumentedTest` | 真实样本经 QuickJS + `host.rss.parse` 的目录、两页分页、搜索、封面、作者、标签和全文通过 |
| `ToolFileBridgeTest` | 2 项通过：跨插件句柄拒绝、会话失效和路径名限制 |
| `ToolStreamBridgeTest` | JVM 2 项通过：关闭失效、非法协议与内网拦截 |
| `WebToolSessionTest` | 2 项通过：本地页填写/点击/提取，以及未授权导航/子资源拦截 |
| `ToolWorkspaceUiTest` | 输入 `hello`、点击开始、结果包含 `完成：hello` 通过 |
| `ToolWorkspaceScreenIntegrationTest` | 真实安装、目录、工作区保持打开通过 |
| `ReferenceToolsTest` | 八类参考插件均返回预期结果 |
| `ToolSecurityTest` | 2 项通过：卸载清理与 QuickJS 超时 |

MuMu 在部分 Compose 类结束后会把移除测试任务报告成 `Process crashed`。对应类的 XML/设备状态已逐项检查：这些用例的测试状态为 `0`，没有功能断言失败。本轮对受影响的单用例使用 `-e waitForActivitiesToFinish false`，均得到 `OK (1 test)`。`ToolWorkspaceScreenIntegrationTest` 曾用 10 秒超时稳定复现旧回调关闭新会话的问题，修复捕获后同一测试返回成功。

## 真实页面操作

通过 Debug-only `QaReferenceFixtureReceiver` 安装仓库自带的本地文本工具并创建合成 RSS 数据。该接收器和测试资产不进入 Release。

- 工具库显示“文本转大写”，底栏样式与既有应用一致：[mumu-tools.png](mumu-tools.png)。
- 工作区显示输入框、开始按钮和等待状态：[mumu-tool-workspace.png](mumu-tool-workspace.png)。
- 实际点击输入 `hello`，执行后显示 `HELLO`：[mumu-tool-result.png](mumu-tool-result.png)。
- RSS 文章流、搜索、筛选及底栏显示正常：[mumu-rss.png](mumu-rss.png)。
- 正文显示本地两段正文、作者和日期，不显示内部 Feed ID；未操作时无 TTS 错误：[mumu-rss-article.png](mumu-rss-article.png)。
- 通过同一接收器实际安装 `examples/plugins/rss-ifanr/`，调用正式 `PluginStore` 和 `RssRepository` 拉取 `https://www.ifanr.com/feed`，设备日志确认安装与刷新成功。
- 真实文章流展示线上封面、清理后的摘要、作者、标签和未读圆点：[mumu-rss-ifanr-list.png](mumu-rss-ifanr-list.png)。列表中的重复标题来自 QA 同时添加的直接订阅和插件订阅，数据库键分别为 `rss:` 和 `plugin:`。
- 阅读器展示文章标题、元信息、分类标签、封面和正文原位图片：[mumu-rss-ifanr-article.png](mumu-rss-ifanr-article.png)。
- 长文滚动后段落与图片顺序正确：[mumu-rss-ifanr-components.png](mumu-rss-ifanr-components.png)；`editor-image-source` 图注紧跟对应图片：[mumu-rss-ifanr-caption.png](mumu-rss-ifanr-caption.png)。
- 阅读器已覆盖标题、段落内链接、图注、引用、有序/无序列表、代码块和表格；正文字号 15–24 sp、图片显示开关保存在 `rss` SharedPreferences，宽屏正文最大宽度 760 dp。

## 频道、分组与工具库二次优化

- 频道管理新增 RSS 阅读、工具开关，与频道、漫画、小说、音乐统一显示为 6/6；自定义导航名称使用既有 `bottomTabLabels`，并同步到底栏、片源管理、备份和 WebDAV 配置。[展开后的频道管理](mumu-channel-rss-tools-expanded.png)
- RSS 文章流新增分组胶囊，选择分组同时更新数据库查询；订阅管理改为 `GlassBottomSheet`，提供统计、添加/OPML/插件入口、搜索、当前源、编辑及删除确认。[RSS 分组](mumu-rss-groups.png) · [订阅工作台](mumu-rss-manager.png)
- 工具库新增工具/收藏/最近概览、搜索、收藏筛选、模式图标和最近结果卡片。[工具库](mumu-tools-library.png)
- 工具工作区增加执行进度、执行错误和重试，运行中屏蔽重复动作提交。
- 新增 `tool-privacy-query` 示例。QuickJS 插桩验证输入 URL 编码、JSONPath 全文提取和 JSON 输出；`ToolLibraryUiTest`、两项 `ToolWorkspaceUiTest`、`ToolWorkspaceScreenIntegrationTest`、`ReferenceToolsTest` 均通过。
- 真实接口使用 `8.8.8.8`，MuMu 临时代理为宿主机 `10.0.2.2:7897`。首次 HTTP 403 触发既有站点验证，随后同一请求返回 HTTP 200、240B，并在工具页显示完整 JSON。[真实查询结果](mumu-privacy-live.png)。测试后已恢复原代理 `:0`。

## 第三轮效率与 PC 兼容

- Android 插件 RSS 刷新支持最多 20 轮连续分页、空页停止和重复游标检测；文章流支持当前查询结果批量已读，数据库单事务保留收藏/稍后读状态。
- 工具库支持分别清空最近使用与历史结果，收藏不受影响；工具市场支持按名称、ID、简介和订阅名搜索。
- PC Rust 新增 `rss.rs`、`tool.rs` 与 `state/resources.rs`，支持 RSS/Atom、阅读状态、RSS 插件目录与连续分页、Recipe 工具目录/执行、JSON/JSONPath/CSS/Regex、收藏、最近使用及历史。
- PC Flutter 新增双栏 `rss_screen.dart`、`tools_screen.dart`，导航键 `rss` / `tools` 与手机端排序、命名兼容。
- PC RSS 使用 `novels/rss/` 下与 Android 相同的三份 JSON；同步按 `updatedAtMs/stateUpdatedAtMs/deletedAtMs` 合并，保留本地正文缓存。
- 验证：Android App **125 tests / 0 failures**；PC Rust **149 tests / 0 failures**；`dart analyze` **No issues found**；Flutter 全量测试及新增模型测试通过，Dart FFI 在构建 `idj_core.dll` 后通过。
- Windows 安装包由 GitHub Actions Windows Runner 生成，包含 Inno Setup EXE 和便携 ZIP。

## 1.0.37 正式版

- 图标源已覆盖 Android 各密度及自适应前景、PC 界面与托盘、Windows/macOS/iOS 资源。
- 版本统一为 1.0.37；Android `app.ziyuanbao`、versionCode 137，名称“资源包”。
- 正式 CI 运行：`50038158336`，APK 与 Windows 构建均成功。
- CI 产物：`iDuanJu-1.0.37-release-android.apk`、`iDuanJu-1.0.37-release-windows-x64-setup.exe` 和便携 ZIP，均已下载并校验 SHA-256。
- 本地 Release APK 已在 MuMu 安装并启动：[mumu-release-1.0.37.png](mumu-release-1.0.37.png)。
- 安装包与 GitHub 兼容 JSON 清单已部署到 `/www/wwwroot/gengxin/iduanju/`，线上地址 `https://box.xn--4bra.fun/iduanju/`。
- 线上 APK、EXE、ZIP 均返回 HTTP 200，远端 SHA-256 与 CI 本地产物一致。
- 正式 APK 内执行“检查更新”实际返回“已是最新版本（1.0.37）”：[mumu-release-update-check.png](mumu-release-update-check.png)。

## 验收边界

- 已验证本地固定数据、FileProvider 授权 URI、受控测试网页、插件契约和 ifanr 真实 Feed 阅读链路；其他第三方站点、账号登录以及系统文件选择器的人工逐项操作未在本轮逐一执行。
- MuMu 没有可用的中文 TTS 引擎；验证的是无引擎时的明确提示和状态清理，未声称听到了真实语音。
- 在线 Core 用例按项目既有规则跳过。
