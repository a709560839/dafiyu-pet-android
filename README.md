# 大肥鱼桌宠 · Android

把 [dsh-pet](https://github.com/PC2005-cloud/dsh-pet) 的透明动画桌宠带到 Android。

悬浮在桌面上的桌宠，支持拖拽甩抛、物理碰撞、多宠、对话、碎碎念、表情包、TTS、DSH 工作状态同步和小游戏。

> 当前版本：**1.5.22** · versionCode **10522**  
> 包名：`io.dsh.pet.ai` · minSdk 26 · targetSdk 35  
> 构建产物：32/64 位通用 APK（无原生 `.so`）

## 功能

- **115 个 VP9-alpha 透明动画**，双 WebView 视频交叉淡入
- **悬浮桌宠**：无障碍 `TYPE_ACCESSIBILITY_OVERLAY` 或普通悬浮窗
- **物理拖拽**：弹簧跟手、松手抛掷、重力抛物线、边缘反弹、拖拽倾斜
- **多宠碰撞**：横向弹飞、撞击动画、短暂眩晕
- **对话**：OpenAI 兼容接口，支持图片、长期记忆、好感度、六维情绪
- **碎碎念**：定时/手动，可配表情包，可 TTS
- **DSH 联动**：
  - 接管模式：聊天交给 DSH Agent
  - 仅命令模式：普通聊天走 App 模型，命令才进 DSH
  - 固定会话：`名称-对话` / `名称-碎碎念` / `名称-命令`
  - 读屏吐槽：本机截图或 DSH 主机截图（Windows/Linux/macOS）
- **小游戏**：弹弓、手动吃白饭、原版自动吃白饭演出
- **收纳**：贴边收纳、点小女仆唤回；全部收起时暂停计时
- **点击音效**、**动作点播**、**状态页**、**备份/导入**
- **内置增强（1.5.9 起）**：原 LSPosed 模块的能力已直接编译进 App，不再需要额外安装模块

## 内置增强

以下开关在「设置 → 互动与提醒」里。默认值沿用原模块的设置，只有「长按直接打开聊天页面」默认关闭，以保留原版九宫格菜单：

| 开关 | 默认 | 作用 |
|---|---|---|
| 双击打开悬浮聊天 | 开 | 双击桌宠弹出悬浮聊天窗；发送后窗口保持打开，用户消息和回复直接显示在面板里 |
| 长按直接打开聊天页面 | 关 | 长按桌宠直接进入对话页，跳过九宫格菜单；关闭后恢复原版菜单 |
| 通话时收起桌宠 | 开 | 电话、微信语音/视频通话时收起桌宠，挂断后自动恢复 |
| 禁止自动移动 | 关 | 桌宠不再自动漫游，手动拖动和甩飞不受影响；与「漫游保底」互斥，打开一个自动关闭另一个 |

另外两项修复不需要开关，直接生效：

- **屏幕旋转**：按屏幕相对位置等比迁移桌宠坐标，并同步重排气泡，避免旋转后飞出屏幕。
- **聊天时显示桌宠**：对应「设置 → 互动与提醒 → 进入聊天时显示桌宠」，原模块的 FixChatActivity 已由该开关覆盖。

## 安装

从 [Releases](https://github.com/bblliia/dafiyu-pet-android/releases) 下载：

```text
dafiyu-pet-1.5.22-universal.apk
```

1.5.10 起**桌面不显示图标**，也不出现在最近任务里。打开 App 的方式：

- 下拉快捷开关里添加「大肥鱼桌宠」磁贴，未授权时会自动跳到主界面
- 开机通知点一下
- 或 adb：`adb shell am start -n io.dsh.pet.ai/io.dsh.pet.MainActivity`

安装后至少授予一项：

- **无障碍服务**：推荐，窗口层级更稳定
- **悬浮窗权限**：不需要无障碍，但部分系统会降低透明度

APK SHA-256：

```text
见 Releases 页面或构建后执行 sha256sum 获取
```

## DSH 联动插件

插件源码在 [`plugin/dsh-pet-sync`](plugin/dsh-pet-sync)，请从源码安装。它运行在 DSH 侧，默认监听 `3921`。App 启动时会自动探测：

```text
已保存地址
→ 本机 3921–3930
→ 局域网 3921 / 3922
```

也可以在「设置 → DSH 联动」里手动填写地址。

## 构建

本项目**不使用 Gradle**，直接调用 Android SDK 工具构建：

```bash
# 需要：JDK 17、Android SDK 35、d8、aapt2、zipalign、apksigner
./build.sh
```

默认输出：

```text
dist/dafiyu-pet-<version>-universal.apk
```

指定版本：

```bash
VERSION_NAME=1.5.22 VERSION_CODE=10522 \
OUTPUT=dafiyu-pet-1.5.22-universal.apk ./build.sh
```

签名由本地自备，签名材料和密码不会提交到仓库。

## 架构

```text
src/io/dsh/pet/      Java 源码
assets/pet/          WebView 动画链与配置
assets/webm/         115 个透明 WebM
assets/memes/        表情包
plugin/dsh-pet-sync/ DSH Cordis 插件源码
res/                 Android 资源
build.sh             无 Gradle 构建脚本
```

## 隐私

- App 不收集统计数据。
- 对话、余额、TTS 请求直接发往你配置的服务商。
- API Key 只保存在本机 SharedPreferences。
- 读屏截图只保存在本机缓存，并按你的配置发送给当前对话模型。

## 官方版本与分支

本仓库代码以 MIT 许可开放，允许 fork、修改和自己签名发布。

只有使用下面签名证书的 APK 才是本项目官方构建：

```text
SHA-256:
9E:42:AB:3C:9C:5D:4B:39:14:96:B5:9E:EF:52:DD:DD:
57:54:0E:36:A2:5A:C9:96:CE:38:D6:51:56:E9:08:B6
```

Fork 或修改版必须使用自己的签名，不应声称是官方版本。官方签名私钥不会公开。

## 许可

- **代码**：MIT，见 [LICENSE](LICENSE)。
- **美术素材**：不适用 MIT，禁止商用，公开二创须署名，见 [ASSETS_NOTICE.md](ASSETS_NOTICE.md)。
- 第三方说明见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。

这是一个非商业二创项目，与 DeepSeek 官方无关。

## 贡献

欢迎提交 Issue / Pull Request。提交前请确认没有把 API Key、签名密钥、个人数据和第三方未授权素材带进仓库。详见 [CONTRIBUTING.md](CONTRIBUTING.md)。
