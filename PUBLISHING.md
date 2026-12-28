# 发布到 GitHub — 步骤清单

> **历史发布说明（Flagship Evolution）**：本文包含早期 v1.9/debug keystore 示例与旧 versionCode，已不适用于当前安全发布流程；当前签名/摘要/证书校验与受保护发布建议见 `docs/engineering/RELEASE_PIPELINE.md`。不得将密钥、keystore 或 debug 签名当正式发布；当前版本为 5.3.0 / versionCode 39（`v5.3.0` 正式 Release）。

> 目标：把 `BT7274/` 这一个目录作为仓库根推上 GitHub，源码开源，APK 放到 Releases。
> 当前构建机的状态：`git` / `gh` 均未安装，且 shell 访问 github.com 失败（TLS 凭证错误），所以以下命令需要你在本机（或装好 git 的环境）执行。
> 仓库里已经准备好的内容：`.gitignore`、`LICENSE`（AGPL-3.0-only）、`LICENSE-QAUXILIARY.md`、`NOTICE.md`、`gradle/wrapper`、`docs/`（含 `DEVELOPMENT.md` / `analysis.md` / `assets/`）、`README.md`（BetterGI 风格）、本文件。干净上传包见 `dist/BT7274-v1.9-github.zip`。

---

## 0. 安装 Git（本机当前没有）

任选一种：

- 官网安装包：<https://git-scm.com/download/win>（Git for Windows，自带 Git Bash）
- 或已有的 Chocolatey：`choco install git -y`
- 验证：`git --version`

配好提交身份（用 GitHub 的 noreply 邮箱可隐藏真实邮箱）：

```powershell
git config --global user.name "你的GitHub用户名"
git config --global user.email "12345678+你的用户名@users.noreply.github.com"
```

> noreply 地址在 GitHub → Settings → Emails 勾选 "Keep my email addresses private" 后可看到。

---

## 1. 进入仓库目录并检查将提交的文件

```powershell
cd "C:\Users\Administrator\Documents\deepseek-harness\default-workspace\BT7274"
git init -b main
git add -A
git status --short
```

**必须确认**：暂存列表里只有源码和公开文档（当前版本共 64 个文件）。可以直接使用已生成的干净上传包 `dist/BT7274-v1.9-github.zip`，解压后其内容就是仓库根目录，包含：

- 文档与许可：`.gitignore`、`README.md`、`PUBLISHING.md`、`LICENSE`、`LICENSE-QAUXILIARY.md`、`NOTICE.md`、`docs/`（`DEVELOPMENT.md`、`analysis.md`、`assets/icon.png`、`assets/screenshot-settings.png`）
- 构建配置：`build.gradle.kts`、`settings.gradle.kts`、`gradle.properties`、`gradlew`、`gradlew.bat`、`gradle/wrapper/*`、`app/build.gradle.kts`
- 源码与资源：`app/src/main/java/com/bt7274/**`（入口、配置、UI 与 19 个 hooks 模块）、`app/src/main/AndroidManifest.xml`、`assets/xposed_init`、`res/mipmap-*`、`res/values/{arrays,colors}.xml`
- 编译期 Xposed API 桩源码：`stub-src/**`

**绝不能出现**（`.gitignore` 已排除，若出现说明规则被绕过，需 `git rm --cached`）：

- `*.apk`、`*.idsig`、`build/`、`build_out/`、`build_manual/`、`stub-out/`、`app/libs/*.jar`
- `local.properties`（含本机 SDK 路径）
- `analysis/`、`work/`、`scripts/`（含 TIM/QQ 反编译产物、解压出来的会话记录、日志）
- 任何 `.jks` / `keystore`

如需再保险，可以先肉眼扫一遍：

```powershell
git ls-files --cached | Select-String -Pattern '\.(apk|jar|dex|jks|keystore|log)$|analysis|work/|local\.properties'
# 唯一允许命中的是 gradle/wrapper/gradle-wrapper.jar
```

---

## 2. 首次提交

```powershell
git commit -m "feat: BT7274 v1.9 — Better TIM LSPosed module"
```

> 这一步只做本地提交；推送到 GitHub 是下一步。若你还没准备好公开，可先停在本地。

---

## 3. 在 GitHub 创建空仓库

网页方式（最简单）：

1. 打开 <https://github.com/new>
2. Repository name：`BT7274`（或 `better-tim-bt7274`）
3. Description：`Better TIM — LSPosed module for TIM 4.1.0.4050: QUA spoof, feature toggles, Ark card click bypass, WebView UA fix, anti-recall`
4. 选 **Public**
5. **不要**勾 "Add a README file / .gitignore / choose a license"（仓库里已有，勾了会冲突）
6. Create repository

---

## 4. 关联远程并推送

HTTPS（首次 push 会弹浏览器登录，或把 Personal Access Token 当密码输入）：

```powershell
git remote add origin https://github.com/<你的用户名>/BT7274.git
git branch -M main
git push -u origin main
```

SSH 方式（可选）：

```powershell
ssh-keygen -t ed25519 -C "你的邮箱"          # 一路回车；已有可跳过
# 把 ~/.ssh/id_ed25519.pub 内容贴到 GitHub → Settings → SSH and GPG keys → New SSH key
git remote add origin git@github.com:<你的用户名>/BT7274.git
git push -u origin main
```

装了 gh CLI 的话可以一条命令搞定建库 + 推送（需先 `gh auth login`）：

```powershell
gh repo create BT7274 --public --source . --remote origin --push
```

---

## 5. 发布 v1.9 的 APK（Releases，而不是提交进源码树）

```powershell
git tag -a v1.9 -m "BT7274 v1.9"
git push origin v1.9
```

网页：仓库 → Releases → Draft a new release → Choose tag `v1.9` → 标题 `BT7274 v1.9` → 把 `BT7274-v1.9.apk` 拖进附件区 → Publish release。

或 gh：

```powershell
gh release create v1.9 .\BT7274-v1.9.apk --title "BT7274 v1.9" --notes "TIM 4.1.0.4050: QUA 伪装 / 灰度开关 / Ark 点击白名单 / 年度报告 UA 解禁 / 防撤回"
```

Release notes 建议注明：

- 目标版本 **TIM 4.1.0.4050**，与 QQ 9.5.0.44475 对比；其他版本类名/方法可能偏移，日志会打印 `MISS`
- `applicationId com.bt7274`，minSdk 26
- 用 debug keystore 签的名，仅供测试；自行发布请换 release 签名
- 这是 LSPosed 模块，需要已 root + 已装 LSPosed 的设备

---

## 6. 之后的更新流程

```powershell
git add -A
git commit -m "fix: ..."
git push
```

发新版：改 `app/build.gradle.kts` 的 `versionCode/versionName` → 重新构建 → `git tag v1.9 && git push origin v1.9` → 新建 Release 附新 APK。旧 APK 留在旧 Release 不要删。

---

## 7. 开源前的自查（checklist）

- [ ] 只在 `BT7274/` 目录 `git init`，没有把上层工作区的 `analysis/`、`work/` 纳入（那里有 TIM/QQ 反编译源码、日志、会话解压记录）
- [ ] `git status --short` 里没有 `.apk`、`.jar`（除 wrapper）、`local.properties`
- [ ] 发布签名 keystore 与口令**不入库**；debug keystore 也不入
- [ ] `docs/analysis.md`、README、日志截图中不含你的 QQ 号 / UIN / 设备序列号 / 手机号（当前文档里只有版本号、类名、包名）
- [ ] `LICENSE` 为 AGPL-3.0-only，`LICENSE-QAUXILIARY.md` 与 `NOTICE.md` 必须随仓库保留（移植自 QAuxiliary 的部分适用其非商业条款）；不能再改回 MIT，除非删除 QAuxiliary 相关实现
- [ ] 在 README 顶部放上 Release 下载链接（发布后可补）
- [ ] 可选：仓库 Settings → Features 打开 Issues / Discussions；加入 `CONTRIBUTING.md`、`SECURITY.md`、Issue 模板
- [ ] 可选：给仓库加 Topics：`lsposed` `xposed` `android` `tim` `qq` `reverse-engineering` `hook`

---

## 8. 常见问题

| 现象 | 处理 |
|---|---|
| `git push` 报 `remote: Support for password authentication was removed` | 用 PAT（Settings → Developer settings → Personal access tokens，勾 `repo`）当密码；或改用 SSH |
| 推送被拒 `rejected (fetch first)` | 建库时勾了 README 导致远程非空：`git pull --rebase origin main` 后重新 push |
| `git add` 把 `BT7274-v1.9.apk` 也加了 | `.gitignore` 已含 `*.apk`；若之前已 `add`，执行 `git rm --cached BT7274-v1.9.apk` |
| 换机器构建 `local.properties` 不存在 | 新建一行 `sdk.dir=你的SDK路径` 或设环境变量 `ANDROID_HOME`；该文件不入库 |
| Gradle 首次构建慢 / 下载失败 | README 的"路线 B 离线 SDK 工具链"已给出不依赖 AGP 的完整手工流水线 |
