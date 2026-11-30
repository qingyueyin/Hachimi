# Hachimi 桌面版

网易云音乐批量下载工具（Windows）。解析歌单 / 专辑 / 歌手 / 单曲链接，预览确认后入队，多线程分片下载，断点续传。不含播放器。

## 运行要求

- Windows 10 / 11，x64
- 不需要另装 Java：运行时已经打包在 `runtime/` 里

## 安装版（msi）

双击 `Hachimi-<版本>.msi`，一路下一步即可。默认装到 `%LOCALAPPDATA%\Hachimi`（当前用户，不需要管理员权限），会创建开始菜单快捷方式。

卸载：设置 → 应用 → 已安装的应用 → Hachimi → 卸载；开始菜单的快捷方式一并清掉。

## 免安装使用

1. 解压 `Hachimi-<版本>-windows-x64.zip` 到任意目录（例如 `D:\App\Hachimi`）。
2. 双击目录里的 `Hachimi.exe` 启动。
3. 第一次用先去「账号」页扫码登录，否则 VIP / 无损歌曲拿不到下载链接。
4. 在「设置」里改下载目录（默认 `%USERPROFILE%\Music\Hachimi`）。

卸载：直接删掉解压出来的目录，再删掉 `%APPDATA%\Hachimi`（配置、队列、登录态、日志都在这里）。

## 数据放在哪

| 路径 | 内容 |
| --- | --- |
| `%APPDATA%\Hachimi\settings.json` | 下载目录、并发、限速、音质、命名、重名策略、主题等 |
| `%APPDATA%\Hachimi\queue.json` | 下载队列（重启后「下载中」自动变成「已暂停」） |
| `%APPDATA%\Hachimi\login.json` | 登录 Cookie，用 Windows DPAPI 加密，只能当前 Windows 账户解开 |
| `%APPDATA%\Hachimi\download-history.json` | 下载历史 |
| `%APPDATA%\Hachimi\window.json` | 窗口大小 / 位置 / 最大化状态 |
| `%APPDATA%\Hachimi\logs\` | 运行日志，可在「关于」页一键导出成 zip |

## 常用操作

- 粘贴链接 → 「解析并预览」→ 勾选要下的歌 → 「加入队列」。
- 也可以把链接直接拖进窗口。
- 队列里 Ctrl / Shift 多选，批量暂停 / 继续 / 重试 / 移除；右键单曲可改音质、复制歌曲链接、打开所在文件夹。
- 关窗口默认退出程序，可在「设置 → 窗口」改成最小化到托盘；托盘图标双击恢复窗口。
- 重复启动只会激活已开着的窗口，不会开出第二个实例。

## 打包

```bash
# 免安装 zip
./gradlew :desktop:packageZip

# msi 安装包（开始菜单快捷方式 + 卸载入口）
./gradlew :desktop:packageMsi
```

`packageMsi` 需要 WiX Toolset v3。Compose 插件在第一次跑 `createDistributable` 时会自己下到 `build/wix311`，本机不用另装；如果你机器上已经有 WiX（`WIX` 环境变量或 `C:\Program Files (x86)\WiX Toolset v3.11`），也会直接用。

## 已知限制

- 并发数（1–3）改完要重启应用才生效。
- 限速是所有下载任务共享的总带宽。
- 连续触发风控（-460）会自动暂停整个队列，横幅里点「继续」重新开始。
