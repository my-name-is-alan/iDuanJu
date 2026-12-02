# AGENTS.md

## 项目概述

「i短剧」（iDuanJu）是 GPL-3.0 的跨端播放与阅读框架，App 本身是空壳，内容全部来自用户导入的插件 / 订阅 / 配置。iOS / iPadOS（16.0+）在 `STV/`，SwiftUI + AVPlayer / MPVKit，工程由 `project.yml` 经 XcodeGen 生成，测试在 `STVTests/`、`STVUITests/`；Android（8.0+）在 `android/`，Gradle Kotlin DSL + Jetpack Compose + Media3，分 `:app` 与纯 JVM 的 `:core` 两个模块；PC 桌面（macOS / Windows）在 `desktop/`，Flutter UI（`desktop/lib/`）+ Rust 核心 `idj_core`（`desktop/rust/`，FFI 动态库）；`shared/` 放跨端共用的 TVBox 脚本与用例（`shared/tvbox/`）和 Legado 移植资源；`scripts/` 放打包、iOS Python 运行时、小说与片源校验脚本；`Packages/` 是本地 Swift 包（QuickJS、PythonHost）。

## 构建 / 运行 / 测试

iOS（仓库根执行，需 Xcode + `xcodegen`）：

```bash
xcodegen generate                    # 生成 STV.xcodeproj（不入库）；IDJ_PYTHON=0 跳过 CPython 运行时
scripts/package.sh [outdir]          # 无签名 .ipa + 模拟器 .app.zip，默认输出 dist/
STV_RUN_TESTS=1 scripts/package.sh   # 额外在模拟器跑 STVTests 子集
xcodebuild -project STV.xcodeproj -scheme STV -destination "platform=iOS Simulator,id=<SIM_UDID>" CODE_SIGNING_ALLOWED=NO test
```

Android（在 `android/` 下执行，JDK 21）：

```bash
./gradlew :app:assembleDebug
./gradlew :app:assembleRelease -Pidj.python=true   # 发布包，内嵌 TVBox Python（Chaquopy）
./gradlew :core:test                               # -Plive=1 才跑联网用例
./gradlew :app:connectedDebugAndroidTest           # 需已连接设备或模拟器
```

桌面（Flutter stable + Rust）：

```bash
./desktop/scripts/build_macos.sh [--dmg <outdir>]    # 编译 idj_core + flutter build macos
.\desktop\scripts\build_windows.ps1 -OutDir <dir>    # Windows 便携包
cd desktop/rust && cargo test && cargo build --release
cd desktop && flutter pub get && flutter analyze && flutter test
```

发布：推送 `v*` tag 触发 `.github/workflows/release-on-tag.yml`，四端一起构建并发 Release。

## 代码风格

- 代码注释与标识符以英文为主，面向用户的文案用中文。
- iOS：SwiftUI，4 空格缩进；全局状态用 `XxxStore.shared` 单例；模拟器冒烟 / 截图入口由 `STV_*` 环境变量开关（见 `STV/STVApp.swift`）。
- Android：Kotlin + Compose，包名 `app.iduanju`；与 UI 无关的协议、解析逻辑放 `:core`，用 `:core:test` 覆盖。
- 桌面：Dart 遵循 `flutter_lints`（`desktop/analysis_options.yaml`），2 空格缩进；原生能力放 Rust `idj_core`，Flutter 只做 UI。
- 跨端行为保持一致：iOS 与 Android 测试共用 `shared/tvbox/cases.json`，改一端的插件 / TVBox 行为要同步另一端。
- 提交信息用 `type(scope): subject`，版本发布用 `release(vX.Y.Z): ...`。

## 已知问题

- `STV.xcodeproj` 被 `.gitignore` 忽略，克隆后必须先 `xcodegen generate`；其 `preGenCommand` 会联网拉取 CPython iOS 运行时（失败不阻断构建）。
- 版本号分散在 4 处，需手动同步：`project.yml`（`MARKETING_VERSION` / `CURRENT_PROJECT_VERSION`）、`android/app/build.gradle.kts`（`versionCode` / `versionName`）、`desktop/pubspec.yaml`、`desktop/rust/Cargo.toml`。
- iOS 不能本机运行 TVBox JAR 站点，需局域网桥接已配对的 Android 设备。
- 桌面端不含小说模块；`desktop/linux/` 存在，但 CI 只构建 macOS 与 Windows。

## 原型

- `prototypes/android-tv/`：Android TV 交互网页原型，双击其中的 `index.html` 即可在浏览器打开，无需构建。键盘端到端测试：`node --test 'prototypes/android-tv/tests/*.test.mjs'`（需本机 Google Chrome）。
- Android TV 正式端开发说明：`docs/ANDROID-TV-HANDOFF.md`（实现模型开工前必读）。
- 最近进度快照：`docs/mem/android-tv-web-prototype.md`（本地，不入库）。
