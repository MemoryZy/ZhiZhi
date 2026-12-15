# 贡献指南

## 分支

- `main` 保持随时可构建、可安装。
- 改动走短分支：`feat/简短描述`、`fix/简短描述`、`chore/简短描述`。
- 合并前确保 `:app:assembleRelease` 通过。

## 提交信息

格式：`类型: 说明`

- 类型取 `feat`、`fix`、`refactor`、`docs`、`chore`。
- 说明用中文陈述改动结果，一句话写清，不超过 50 字。
- 一次提交只做一件事，不夹带格式化或无关改动。

示例：

```
fix: 键盘抬起时列表底部被输入法遮挡
feat: 冻结页支持按用户分组
```

## 代码规范

- Kotlin 遵循官方代码风格（`kotlin.code.style=official`），缩进 4 空格。
- Compose 界面按「页面 — 组件 — 状态」分层，状态统一放在 `ViewModel` 的 `UiState`。
- 涉及设备状态的逻辑集中在 `core/`，界面层不直接发起 shell 调用。
- 注释写「为什么」，不写「是什么」；变量与函数用中文意译命名可读性更差时改用英文。

## 版本与发布

- 版本号 `X.Y.Z`，规则见 README。
- 每次发布同步修改 `app/build.gradle.kts` 的 `versionName` 与 `versionCode`。
- 发布记录追加到 `CHANGELOG.md`，新版本写在最上方。
- 发布构建只出 `assembleRelease`，不提交 `build/` 目录产物。

## 安全约定

- 签名文件、口令不得入库。
- 本机签名信息写入 `local.properties`，该文件已在 `.gitignore` 中排除。
- 涉及 shell 命令拼接的改动，需确认参数来源可信，避免命令注入。