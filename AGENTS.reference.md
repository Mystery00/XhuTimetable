# 西瓜课表开发参考

## 模块与架构

### 共享层目录

| 目录 | 职责 |
| --- | --- |
| `api/` | Ktorfit 接口，每个功能对应一个接口文件 |
| `base/` | `ComposeViewModel`、`BaseDataRepo`、分页基类等 |
| `config/store/` | `ConfigStore`、`UserStore`、`CacheStore`、`EventBus` |
| `db/` | Room 数据库、DAO 与配置 |
| `feature/` | 自研 FeatureHub 功能开关系统 |
| `model/` | entity、request、response、transfer、ws、event 等数据模型 |
| `module/` | Koin 模块注册，包括 network、database、repository、viewModel 等 |
| `repository/` | 数据仓库，实现 `BaseDataRepo` 接口 |
| `ui/navigation/` | 类型安全路由，Route 通常为 `@Serializable` 数据类或对象 |
| `ui/screen/` | Composable 页面 |
| `ui/theme/` | 主题与深色模式 |
| `utils/` | 共享工具函数 |
| `viewmodel/` | ViewModel 层 |

### Android 特有目录

| 目录 | 职责 |
| --- | --- |
| `ui/activity/` | `StartActivity`、`NavActivity` 等 Activity |
| `ui/widget/` | 今日课程、本周课程等 Glance 桌面小组件 |
| `work/` | WorkManager 后台任务，包括下载 APK、补丁、启动图和通知推送等 |
| `config/mmkv/` | Android 的 MMKV 存储实现 |

### 数据流

```text
Screen (Composable) <-> ViewModel (extends ComposeViewModel)
                            |
                     Repository (implements BaseDataRepo)
                       /          \
              API (Ktorfit)     Database (Room / DAO)
                                     |
                              ConfigStore / UserStore
                              (MMKV / Settings)
```

### expect/actual 平台实现

- `Store.getValue/setValue/removeValue` 在 Android 上使用 MMKV，在 iOS 上使用 NSUserDefaults/Settings。
- `httpClientEngine()` 在 Android 上使用 OkHttp，在 iOS 上使用 Darwin。
- `killCurrentProcess()`、`platform()`、`sdkKey()` 等应用相关能力由各平台实现。

## 状态与导航

- `ConfigStore` 存储开学时间、主题、多账号模式等应用配置，通过 `getConfigStore { }` 和 `setConfigStore { }` 读写。
- `UserStore` 管理已登录用户列表和主账号。
- `CacheStore` 存储临时缓存数据。
- `EventBus` 使用 `SingleEvent<EventType>` 传递只消费一次的跨组件事件，如同意隐私政策、登录状态变化。
- 在 `ui/navigation/Nav.kt` 定义路由，通过 `NavGraphBuilder` 扩展函数 `Navs` 在 `App.kt` 的 `NavHost` 中注册。跳转时通过 `LocalNavController` 获取 `NavController`。

## 网络客户端

API 基础地址为 `https://xgkb.api.mystery0.vip/`。`NetworkModule.kt` 注册以下 Ktor `HttpClient` 实例。

| 客户端 | 用途与配置 |
| --- | --- |
| `HTTP_CLIENT` | 主 API，使用 `ServerApiPlugin` 鉴权拦截，超时 20s |
| `HTTP_CLIENT_POEMS` | 今日诗词，使用 `PoemsPlugin` |
| `HTTP_CLIENT_WS` | 意见反馈的 WebSocket 连接 |
| `HTTP_CLIENT_FILE` | 文件下载 |

## 渠道与发布

- `versionCode` 由 `git rev-list HEAD --count` 自动生成。
- `versionName` 格式为 `{app-version}.{r|d|n}{versionCode}.{gitShortHash}`，其中 `r`、`d`、`n` 分别对应 release、debug、nightly。
- `NIGHTLY=true` 会影响 release 版本名、图标背景色和混淆配置。
- `assembleRelease` 的 standard 渠道 APK 输出目录为 `androidApp/build/outputs/apk/standard/release`。
