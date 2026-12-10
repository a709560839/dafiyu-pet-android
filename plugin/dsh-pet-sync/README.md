# dsh-pet-sync

把 DeepSeek Harness 的实时工作状态（pose / busy / tool / text / running / 余额）暴露成本机 HTTP，
供独立桌宠 App 轮询。

## 端点

| 路径 | 说明 |
| --- | --- |
| `GET /pet-state` | 实时状态 |
| `GET /pet-state?refresh=1` | 顺手刷新一次余额 |
| `GET /anim/list.json` | 本机 `dsh-pet` 动画文件列表 |
| `GET /anim/<file.webm>` | 动画本体 |
| `GET /health` | 健康检查 |

默认监听 `0.0.0.0:3921`；端口被占时自动顺延到 3922、3923……并在日志里打印实际端口。
可用环境变量覆盖：

- `DSH_PET_SYNC_PORT`：端口
- `DSH_PET_SYNC_HOST`：只允许本机时设为 `127.0.0.1`
- `DSH_PET_ANIM_DIR`：动画目录

## 安装

在 DSH 的「插件」面板里安装，填入本包解压后的绝对路径，或 `.tgz` 文件的绝对路径。

## 本包相对上游 0.1.0 的改动

原包（`dsh-pet-sync.tar (1).gz`）无法直接安装，且有两处与当前 DSH 不兼容，本包做了修正：

1. **打包格式**：改为标准 npm 包（`package/` 前缀 + `dsh.bundle` 声明），可直接被
   `dsh plugin` / `pnpm add` 识别；原 tar.gz 是「plugins/dsh-pet-sync」目录快照，不是可安装的包。
2. **余额**：`credentials.resolve()` 现在返回 `{ value, source }` 而不是字符串，原代码会把
   `[object Object]` 当 API Key 发出去。已按新形状取值（同时兼容旧版字符串）。
3. **动画目录**：原代码只认 Linux 的 `/root/...` 路径，Windows 下 `/anim/*` 永远为空。
   现在会扫描 `~/.dsh/profiles/*/node_modules/dsh-pet/assets/webm`。
4. **端口占用**：默认端口被占时自动顺延（最多 10 个），不再整个 HTTP 服务失效。
