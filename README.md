# 知止

一款基于 Shizuku 的 Android 应用冻结工具。它把暂时不用的应用收起来，需要时再叫醒，用完自动回冻。

无需 root，无需电脑，只依赖 Shizuku 的 ADB 权限。

## 功能

- **冻结 / 解冻**：按应用逐个冻结，桌面图标随之隐藏，进程与后台活动一并停止。
- **临时解冻**：打开一次，退出或熄屏后自动回冻。
- **熄屏回冻**：屏幕熄灭后按设定时长统一回冻，秒或分钟为单位。
- **白名单**：列入白名单的应用不参与批量冻结。
- **分身应用**：可冻结应用分身与双开应用，主应用与分身分别列出、分别控制，互不影响。
- **多用户**：同时列出工作资料等副用户下的应用，副用户内的应用同样可冻结。
- **冻结自检**：打开应用时核对设备实际状态，把该冻未冻的应用补回去。
- **桌面快捷方式**：为单个应用生成直连快捷方式，按冻结态就地唤起。
- **备份与恢复**：冻结记录、别名、白名单导出为 JSON，可导入到新设备。
- **诊断**：一次性采集应用侧与设备侧状态，便于排查冻结失败。

## 分身与多用户

应用分身、双开应用与工作资料副用户下的应用都会单独列出，名称后缀标注「（分身）」，可按条目独立冻结与解冻，不影响同一包名的主应用。

白名单按包名生效：把主应用加入白名单，同一包名的分身一并受保护。桌面快捷方式则按「包名 + 用户」区分，主应用与分身可分别创建。

## 环境要求

| 项目 | 版本 |
| --- | --- |
| Android | 8.0（API 26）及以上 |
| JDK | 17 及以上 |
| Gradle | 随仓库 Wrapper 提供 |
| Android Gradle Plugin | 见 `gradle/libs.versions.toml` |
| Shizuku | 已安装并授权本应用 |

## 构建

```powershell
$env:JAVA_HOME = "<JDK 17+ 路径>"
.\gradlew.bat :app:assembleRelease
```

产物位于 `app/build/outputs/apk/release/app-release.apk`。

### 签名配置

签名材料不入库。在本机 `local.properties` 中登记，或在同名环境变量中提供：

```properties
signing.storeFile=zhizhi.jks
signing.storePassword=***
signing.keyAlias=zhizhi
signing.keyPassword=***
```

| 属性 | 环境变量 |
| --- | --- |
| `signing.storeFile` | `ZHIZHI_STORE_FILE` |
| `signing.storePassword` | `ZHIZHI_STORE_PASSWORD` |
| `signing.keyAlias` | `ZHIZHI_KEY_ALIAS` |
| `signing.keyPassword` | `ZHIZHI_KEY_PASSWORD` |

未提供签名材料时，`assembleRelease` 产出未签名包，可用于本地校验，不可直接安装。

## 版本规范

版本号采用 `X.Y.Z` 三段式，`versionCode` 与之同步递增。

- `Z`：每次功能调整或缺陷修复递增，日常迭代只动这一位。
- `Y`：阶段性发布时递增，同时把 `Z` 归零。
- `X`：界面或架构发生不兼容调整时递增。
- `versionCode`：每次发布固定加一，不跳号，不回退。

## 工程结构

```
app/src/main/java/cn/memoryzy/zhizhi/
├── MainActivity.kt              入口，边缘手势与主题装配
├── ShortcutLaunchActivity.kt    桌面快捷方式的启动页
├── ZhizhiApp.kt                 Application，守护进程与通知通道
├── core/                        扫描、冻结、守护、缓存、备份等纯逻辑
├── service/                     前台服务与开机广播
└── ui/                          Compose 界面与主题
```

## 分支与提交

- 主分支为 `main`，保持随时可构建。
- 功能与修复走短分支，命名 `feat/xxx`、`fix/xxx`、`chore/xxx`。
- 提交信息遵循 `类型: 说明`，类型取 `feat`、`fix`、`refactor`、`docs`、`chore`。
- 细则见 [CONTRIBUTING.md](CONTRIBUTING.md)。

## 图标与第三方资源

应用图标改编自 [Microsoft Fluent Emoji](https://github.com/microsoft/fluentui-emoji)（Flat 风格），遵循 MIT 协议。版权与许可全文见 [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md)。

## 许可

本项目遵循 MIT 协议，详见 [LICENSE](LICENSE)。