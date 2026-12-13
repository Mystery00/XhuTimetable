# 西瓜课表-新装版

## 项目与模块边界

面向西华大学学生的课表应用。`composeApp` 是 Kotlin Multiplatform 共享模块，使用 Compose Multiplatform 和 Gradle Kotlin DSL。Java/Kotlin JVM 目标和 CI 均使用 JDK 21。沿用现有目录分层，包路径保持在 `vip.mystery0.xhu.timetable` 下。技术术语、命令和代码标识符保留原文。

- `composeApp/src/commonMain` 优先承载共享业务、UI 状态和可复用 Compose UI，包括 ViewModel、Repository、数据库和网络接口。仅在平台能力不同时使用平台源码集。
- `composeApp/src/androidMain` 放 Android 共享资源、actual、WorkManager、Glance 和 MMKV 实现。
- `androidApp/src/main` 放 Application、启动 Activity、Manifest、JNI/CMake 和应用资源。宿主构建脚本负责渠道、签名和 APK 打包。
- `composeApp/src/iosMain` 放 iOS 平台实现，`composeApp/src/iosSimulatorArm64Main` 放模拟器专用实现。`iosApp` 是 iOS 宿主和 Xcode 工程，构建 iOS Framework 需要本机具备对应的 Xcode 和 Kotlin Native 环境。
- `harmonyApp/entry` 是鸿蒙原生宿主，`harmonyApp/kotlin` 使用独立的鸿蒙适配工具链。
- `.github/workflows` 定义 CI、夜间构建与发布流程。

## 开发约束

- 依赖版本统一在 `gradle/libs.versions.toml` 管理，禁止硬编码或随意升级。升级 Room 可能导致 iOS 编译失败，先看版本旁的注释。
- 网络优先复用 Ktor/Ktorfit 和 kotlinx.serialization，图片优先使用 Coil 3，日志优先使用 Kermit。结构化数据优先使用 Room，平台设置沿用 multiplatform-settings/MMKV。
- 依赖注入优先复用 Koin 模块，在 `module/Module.kt` 的 `moduleList()` 统一注册。ViewModel 由 Koin 注入，Repository 和 API 通常为单例。
- UI 沿用 Material 3 / Compose Multiplatform 设计体系。不得用阻塞式实现替代协程、Flow、Paging 或 Compose state。
- Compose 资源放在 `composeApp/src/commonMain/composeResources`，Android 共享资源放在 `composeApp/src/androidMain/res`，应用资源放在 `androidApp/src/main/res`。Android locale filter 仅含 `zh-rCN`，新增文案保持中文语境。

## 平台专项约束

- **Android**　`composeApp` 使用 `com.android.kotlin.multiplatform.library`，不声明应用渠道或 BuildConfig。宿主通过 `AndroidAppConfiguration` 提供构建配置。
- **渠道**　`standard` 官网分发，`ENABLE_UPDATE_CHECK` 为 `true`。`store` 商店分发，该值为 `false`。改应用名、版本显示、图标背景色等发布资源时，核对 `androidApp/build.gradle.kts` 中 debug/release/product flavor 的差异。
- **鸿蒙页面**　使用 ArkTS/ArkUI 原生页面，通过 N-API 调用共享 Kotlin 业务，不使用 Compose 页面容器。布局、内容顺序、入口位置和交互以当前 Android 源码及运行效果为准。仅适配必要的平台差异，不重排页面或简化流程。
- **鸿蒙源码**　`harmonyApp/kotlin` 从 `composeApp/src/commonMain` 同步业务源码。禁止直接编辑其 `build/generated`，禁止为鸿蒙构建升级 Android/iOS 依赖。

## 构建与验证

改动前确认对签名、版本号、Room schema、KSP、iOS Framework 和 CI 的影响。按改动选择最小可行验证，交付时说明实际运行情况。

| 改动或场景 | 验证要求 |
|---|---|
| 普通 Kotlin 或共享逻辑 | 至少运行 `./gradlew composeApp:compileAndroidMain` |
| Android UI、资源、Manifest、BuildConfig 或依赖 | 运行 `./gradlew androidApp:assembleDebug` |
| 数据库实体、DAO 或 Room 配置 | 核对 KSP 和 schema 生成结果，检查 `composeApp/schemas/` 是否需要更新。结构变更必须编写 Migration |
| 发布、许可证、iOS 版本号或 KMP Framework | 按 CI 顺序运行 `./gradlew composeApp:exportLibraryDefinitions`、`./gradlew composeApp:updateAppleBuildVersion`，必要时再运行 `./gradlew assembleRelease`。Android nightly 依次执行全部三步 |
| 指定渠道发布 | 官网用 `./gradlew assembleStandardRelease`，商店用 `./gradlew assembleStoreRelease` |

Release 构建需要签名环境变量和签名文件。`local.properties` 中的签名变量名见 `signing.gradle`。缺签名时优先验证 debug/compile，明确说明 Release 未验证。

### 鸿蒙构建与测试

Windows PowerShell 中，`$DevEcoHome` 和 `$HarmonyCache` 分别指向本机安装与缓存目录。`x64` 用于模拟器，`arm64` 用于真机。开发包输出到 `harmonyApp/entry/build/<product>/outputs/`，真机签名由本机 DevEco 配置。

仅改 ArkTS 时可用 `-SkipKotlin`，仍会同步当前架构的图片和许可证。改共享或鸿蒙 Kotlin 时不可跳过 Kotlin 编译。下列命令依次用于模拟器构建、真机构建和仅改 ArkTS 时的模拟器测试包构建。

```powershell
.\harmonyApp\build-preview.ps1 -DevEcoHome $DevEcoHome -CacheDirectory $HarmonyCache -Architecture x64
.\harmonyApp\build-preview.ps1 -DevEcoHome $DevEcoHome -CacheDirectory $HarmonyCache -Architecture arm64
.\harmonyApp\build-preview.ps1 -DevEcoHome $DevEcoHome -CacheDirectory $HarmonyCache -Architecture x64 -SkipKotlin -Tests
```

- 鸿蒙 Kotlin 单元测试由 `.\harmonyApp\kotlin\gradlew.bat :loggerChecks:test` 或不带 `-SkipKotlin` 的 `build-preview.ps1` 执行。
- 测试包只在 `ohosTest` 中用离线数据驱动真实模块，禁止向线上提交课程、事项或反馈。安装主包和测试包后运行以下命令。

```powershell
hdc shell aa test -b vip.mystery0.xhu.timetable.hw -m entry_test -s unittest OpenHarmonyTestRunner -s timeout 60000
```

可附加 `-s class <SuiteName>` 运行单个套件，例如在具备代理提醒权益的真机上使用 `-s class ReminderSystemIntegration`。验证模拟器测试必须核对 `Tests run`、`Failure`、`Error`、`Pass`，不能仅凭 `hdc` 退出码判断。

## 安全与禁止事项

- 私有 Maven 仓库 `vip.mystery0.sheets-compose-dialogs` 的 `GITHUB_USERNAME` 和 `GITHUB_PASSWORD` 分别优先读取根目录 `local.properties` 同名项。每项缺失或为空白时才回退到对应环境变量。解析失败先检查凭据，不输出凭据内容，不改依赖声明规避问题。
- 禁止将凭据、token、签名文件、`agconnect-services.json` 或本机路径硬编码进源码。不得为通过本地构建删除 release 签名、私有仓库或 CI 步骤。
- 不提交签名文件、证书、密钥、`local.properties`、构建产物、IDE 临时状态或 `build/`、`.gradle/`、`.kotlin/metadata/` 等生成目录。
- 保留用户已有变更，不改无关文件。未经要求不大规模重排目录、重命名包或统一格式化全仓库。

## 按需参考

- 新增模块、处理跨层数据流或平台实现时，查阅[模块与架构](./AGENTS.reference.md#模块与架构)。
- 修改配置、账号、缓存、事件或页面路由时，查阅[状态与导航](./AGENTS.reference.md#状态与导航)。
- 修改网络接口、鉴权、WebSocket 或下载时，查阅[网络客户端](./AGENTS.reference.md#网络客户端)。
- 修改版本、渠道或准备发布时，查阅[渠道与发布](./AGENTS.reference.md#渠道与发布)。
