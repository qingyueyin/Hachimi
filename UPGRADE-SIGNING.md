# 从 1.1.x（及更早）升级到 1.2.x：签名变更与数据备份

日期：2026-12-01

## 结论

1.1.x 和 1.2.x 是用**两把完全不同的密钥**签的。Android 不允许签名不同的安装包覆盖同一个应用，所以装 1.2.x 时会报「应用未安装」「签名不一致」「INSTALL_FAILED_UPDATE_INCOMPATIBLE」这类错误。

唯一的升级路径是：**导出账户数据 → 卸载旧版 → 安装新版 → 粘贴导入**。旧版的本地设置和历史记录会随卸载清除，账户登录态可以靠导出的文本恢复。

1.2.x 之间（1.2.0 → 1.2.1 及以后）用的是同一把密钥，可以直接覆盖安装，不受影响。

## 为什么会失败（取证）

方法：下载 GitHub Releases 里已发布的 APK，用 `apksigner verify --print-certs` 直接读证书，不看 CHANGELOG（CHANGELOG 只写到 1.1.0）。

| 版本 | 发布时间 | versionCode | 证书 DN | 证书 SHA-256 |
|------|----------|-------------|---------|--------------|
| 1.0.0 | 2026-09-06 | 1 | `CN=Qing Yueyin, OU=Dev, O=TuneFetch, L=Shanghai, ST=Shanghai, C=CN` | `a167e5273dfa677ceb8c472f136dba77fcfdeee89ce8564cf66d7d010f034634` |
| 1.1.0 | 2026-10-14 | 10 | `CN=Hachimi, OU=Dev, O=Hachimi, L=Beijing, ST=Beijing, C=CN` | `51c8d7fa891883eb85de1f5eb5127dfe9868731839787cf5eecc3637fab6aa2e` |
| 1.2.0 | 2026-11-17 | 48 | `CN=Hachimi, OU=Hachimi, O=Hachimi, L=CN, ST=CN, C=CN` | `194e2983179a423fad03e50472266e968e77dca47b065708f84a0c579737ee42` |
| 1.2.1 | 2026-11-18 | 50 | 同上 | 同上 |

三个版本三把钥匙，互不兼容。1.2.0 与 1.2.1 用的是当前仓库里的 `app/release.keystore`（2026-11-06 生成）。1.1.0 那把密钥的 keystore 在仓库历史和本机磁盘上都没有留存，**无法追溯**，所以不能拿旧钥匙重签 1.2.x 来做无缝升级，只能用卸载重装。

复现命令：

```bash
gh release download v1.1.0 --repo qingyueyin/Hachimi -p app-release.apk
apksigner verify --print-certs app-release.apk
```

## 升级步骤（1.1.x → 1.2.x）

1. **导出账户数据。** 打开旧版：设置 → 账户 → 「导出备份数据」（要处于已登录状态才显示）→ 把整段文本复制到剪贴板，或分享到笔记 / 发给自己。文本形如：

   ```
   === Hachimi 账户数据 ===

   [MUSIC_U]
   ...
   [__csrf]
   ...
   ```

   这段文本就是登录凭据，等同于账号密码，别发到公开群组或 Issue 里。

2. **（建议）备份已下载的文件。** 默认在 `/storage/emulated/0/Hachimi`。这个目录属于公共存储，不在应用私有目录里，卸载一般不会删；但不同 ROM 的清理策略不完全一致，重要文件先复制到电脑或网盘。

3. **卸载旧版。** 设置 → 应用 → Hachimi → 卸载。

4. **安装 1.2.x**（Play 商店之外的渠道：从 Releases 下载 `app-release.apk`）。

5. **导入账户数据。** 打开新版：设置 → 账户 → 「导入备份数据」（未登录时显示）→ 粘贴刚才那段文本 → 确认。回到账户页看到「登录凭据：MUSIC_U 已保存」就是成功了。

   如果已经先用别的方式登录了，先「退出登录」，导入入口才会出现。

6. **把设置改回来。** 下载目录、命名格式、并发数、外观等需要重新设一次，见下一节。

## 会丢和不会丢

**会丢（卸载时清除）**

- 应用设置：下载目录、命名格式、并发数、音质偏好、外观主题、代理等（`hachimi_settings` / `hachimi_prefs`）
- 下载历史、音质升级历史（`download_history` 等本地数据库）
- 历史账号列表（`account_history`）：导出只带**当前登录账号**，其他账号需要各自导出
- 本机 Cookie 库里的其他账号

**不会丢**

- 已下载的音频、歌词、封面（公共目录 `/storage/emulated/0/Hachimi`）
- 你导出的那段文本

**系统备份和换机迁移都帮不上忙。** `AndroidManifest.xml` 里 `allowBackup="false"`，并且 `data_extraction_rules.xml` 把 root / file / database / sharedpref / external 全部从 cloud-backup 和 device-transfer 里排除。云端备份、手机克隆都拿不到应用数据，应用内导出是唯一通道。

## 1.0.0 用户

情况相同（第三把钥匙），步骤也一样：1.0.0 的账户页同样有「导出账户数据」，设置 → 账户里也有「导出备份数据」。导出格式与 1.1.0 一致，1.2.x 能直接导入。

## 装完还是提示「应用未安装」

签名冲突已经排除后，这个报错通常是旧包还留在别的用户空间里：

- 开了「应用双开 / 分身」：先在系统设置里关掉双开，再卸载
- 有工作资料、多用户、访客用户：每个用户下都要卸载旧版
- 可以确认一下残留：`adb shell pm list packages | findstr hachimi`，有输出就还有包没清掉，`adb shell pm uninstall --user 0 com.qingyueyin.hachimi` 再装

## 以后不要再发生

只有一件事能保证下次不再撞签名：**把 `app/release.keystore` 和密码留好**。keystore 不入库（`.gitignore` 已忽略），密码在 `~/.gradle/gradle.properties` 或环境变量里。建议 keystore 文件和密码分开存两份离线备份（比如一个在本地加密盘、一个在网盘私有目录）。这份钥匙丢了，下一次发版又会是一次「卸载重装」。

另外，从源码自行构建的包用的是你自己的 debug 或 release 钥匙，和官方包签名不同，同样不能覆盖安装官方版。

## 附：核对安装包签名

```bash
apksigner verify --print-certs app-release.apk
```

1.2.x 官方包的输出应包含：

```
Signer #1 certificate DN: CN=Hachimi, OU=Hachimi, O=Hachimi, L=CN, ST=CN, C=CN
Signer #1 certificate SHA-256 digest: 194e2983179a423fad03e50472266e968e77dca47b065708f84a0c579737ee42
```