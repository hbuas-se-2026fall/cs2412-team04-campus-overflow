# Lab 1 · 身份绑定核查（角色卡 E4）

> 团队：TeamX　项目：CampusOverflow　对应实验：Lab 1（Git 协作首次演练）
> 对应角色卡任务：**E4 身份绑定核查** —— 每人 `git config user.email` 与 GitHub 邮箱一致，提交记录能对上人
> 负责人：**房国栋（Dev-2 前端与验证）**　验收标准：贡献图里 5 人都在，无 "unknown author"
> 复查日期：2026-10-29

---

## 1. 为什么必须查（本次就踩到了）

GitHub 判断"这次提交是谁"的唯一依据是 **commit author 的邮箱**，不是 `user.name`：

- 邮箱绑在**当前使用的账号**上 → 头像、用户名链接、贡献格、PR 的 commits 都能对上人；
- 邮箱没绑任何账号 → 显示 `unknown author` / 灰色头像，**贡献热力图不计数**；
- 邮箱绑在**另一个账号**上 → 提交会显示成那个账号，**你的课程账号贡献为 0** ← **本次属于这一种**。

### 本次真实发现（2026-10-29）

房国栋本地配置的提交身份是：

```
user.name  : baigui
user.email : W13636786666@163.com
```

该邮箱**确实已在 GitHub 验证**，但验证在账号 **`Baigui-Yexing`（id 314526884）** 上，而不是课程用的 **`2177023844`**。证据：仓库提交 `c796c11` 的页面作者链接指向 `Baigui-Yexing`（**W-102 注 2026-11-29**：该提交为整改前历史对象，当前分支已不可达——`git cat-file` 报 invalid object；证据以当时页面作者链接截图为准）。

> 教训：光看"能不能 push"看不出问题，必须点开提交页面看**作者链接指向哪个账号**。

---

## 2. 判定规则（四条全过才算绑定成功）

| # | 检查项 | 通过标准 |
| --- | --- | --- |
| 1 | 本地配置的邮箱 | `git config --global user.email` 的输出，等于目标 GitHub 账号 Settings → Emails 中**已验证**的邮箱 |
| 2 | 提交实际使用的邮箱 | `git log -1 --format='%an <%ae>'` 与第 1 项一致（改配置不会追溯历史提交） |
| 3 | **归属账号正确** | 打开该提交的 GitHub 页面，作者头像可点，且链接指向**你要用的那个账号** |
| 4 | PR 作者一致 | PR 页面左侧作者 = 第 3 项的账号 |

### 关于 noreply 邮箱（推荐做法）

一个已验证的邮箱**只能绑定一个 GitHub 账号**。所以"两个账号都用真实邮箱"做不到，最稳的做法是课程账号用专属 noreply：

```
<账号数字ID>+<账号登录名>@users.noreply.github.com
```

获取方式：用**课程账号**登录 GitHub → Settings → Emails → 勾选 *Keep my email addresses private*，页面会显示属于该账号的 noreply 地址，**原样复制**（数字 ID 是账号 ID，不等于登录名，别自己拼）。

---

## 3. 采集与审计命令

```bash
git config --global user.name
git config --global user.email
git log -1 --format='%an <%ae>'
git shortlog -sne --all
```

Windows 上 `git` 不在 PATH 时用绝对路径：

```powershell
& "D:\Program Files\Git\cmd\git.exe" shortlog -sne --all
```

仓库内脚本（自动比对并输出核查表）：

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File scripts/dev-env/audit-authors.ps1 -GitHub 2177023844
```

```bash
bash scripts/dev-env/audit-authors.sh 2177023844
```

---

## 4. 核查结果表

| 成员 | 课程账号（团队登记） | 本地 `user.email` | 邮箱绑在哪个账号 | 结论 | 备注 |
| --- | --- | --- | --- | --- | --- |
| 房国栋 | `2177023844` | `W13636786666@163.com` | ⚠️ `Baigui-Yexing`（个人小号） | ⚠️ **已整改**（改用课程账号 noreply） | 历史提交 `57dd52c`、`0c8f980`、`c796c11` 等归属于小号 |
| 魏志国 | `2123345397-star` | `2123345397@qq.com` | `2123345397-star` | ✅ 已绑定 | GitHub API 复核（2026-11-16）：提交 `a09c80e`、`01fef20`、`57344f2` 作者均映射到 `2123345397-star`。2026-11-16 快照 shortlog 45（36+9）；2026-11-27 当前快照 `git shortlog -sn --all` 为 `魏志国` 76 + `2123345397-star` 59 = 135，同一邮箱，无 unknown author |
| 陈明哲 | `cmz666-BOT` | `750183023@qq.com` | `cmz666-BOT`（id 329059311） | ✅ 已绑定 | 提交 `d586002` 的 GitHub 作者为 `cmz666-BOT`；网页端提交的 committer 为 `noreply@github.com`，属正常 |
| 刘俊琒 | `Liujunfeng520` | `2651720198@qq.com` | `Liujunfeng520` | ✅ 已绑定 | GitHub API 复核（2026-11-16，魏志国代查）：提交 `4111cdc` 作者映射到 `Liujunfeng520`。2026-11-16 快照 79 个提交；2026-11-27 当前快照 101 个，同一邮箱，无 unknown author |
| 青岑 | `qing963666` | `1350735644@qq.com` | `qing963666` | ✅ 已绑定（Primary + Verified） | 提交作者 `qing963666 <1350735644@qq.com>` |

图例：✅ 已绑定　⚠️ 需整改/已整改　⬜ 待核查

> 数字口径（审计 W-76）：表中 shortlog 数字是 2026-11-16 的核查快照；提交数随项目推进持续增长，
> 2026-11-27 复算值已在备注中并列标注。复核当前值用 `git shortlog -sn --all`，不要拿旧快照当现值。

---

## 5. 整改步骤（房国栋 · 已执行）

**第 1 步：登录课程账号，取专属 noreply**

用 `2177023844` 登录 → Settings → Emails → 勾选 *Keep my email addresses private* → 复制形如 `NNNNNNN+2177023844@users.noreply.github.com` 的地址（本账号实测为 `333220585+2177023844@users.noreply.github.com`，其中 `333220585` 是账号 ID）。

**第 2 步：改本地配置（只影响以后的提交）**

```powershell
& $git config --global user.name  "房国栋"
& $git config --global user.email "<上一步复制的 noreply 地址>"
& $git config --global --list | Select-String user
```

**第 3 步：把本分支已有提交的作者改过来（分支刚推、无人基于它开发，可安全改写）**

```powershell
& $git rebase --exec "git commit --amend --no-edit --reset-author" origin/main
& $git -c http.proxy= -c https.proxy= push --force-with-lease
```

> 已在 `main` 上的历史提交**不要改**（会改写全队历史，PR 记录也会错乱）；只改自己未合并的分支。

**第 4 步：验证**

```powershell
& $git log -3 --format="%h %an <%ae>"
```

再打开 GitHub 上该提交页面，确认作者链接指向 `2177023844`。

---

## 6. 备选方案（不推荐）

如果坚持让 `2177023844` 也使用真实邮箱 `W13636786666@163.com`：

1. 先在 `Baigui-Yexing` 的 Settings → Emails 里**删除**该邮箱；
2. 再到 `2177023844` 里添加并完成验证；
3. 重跑第 5 节第 2~3 步。

代价：小号失去该邮箱（历史提交会变成 unknown author），且每次换设备都要维护账号切换。课程场景下 **noreply 更省事**。

---

## 7. 结论与去向

- **核心结论**：团队成员必须确认"提交归属的账号 = 课程登记账号"，只看邮箱是否验证过是不够的；
- 房国栋已整改：改用 `2177023844` 的 noreply，本分支 4 个提交的作者已重写；
- 其余 4 人：按下表补齐 `user.email` 与归属账号，全部 ✅ 后本任务关闭；
- 证据：[`screenshots/identity-fangguodong.png`](screenshots/identity-fangguodong.png)（2026-11-18 实采：`git config --global user.name` = 房国栋、`user.email` = `333220585+2177023844@users.noreply.github.com`；按邮箱聚合显示该 noreply 有 **32 个提交且判定 OK**（**W-103 注 2026-11-29**：为审计当时快照；`git shortlog -sne --all` 当前输出该邮箱 52 个提交，随后续提交增长），而 `W13636786666@163.com` 仅 6 个提交、作者仍是 `baigui`）。

---

## 8. 复查记录

| 日期 | 复查人 | 结论 |
| --- | --- | --- |
| 2026-10-28 | 房国栋 | 初查：发现提交作者为 `baigui <W13636786666@163.com>`，登记为"待确认" |
| 2026-10-29 | 房国栋 | 复核：该邮箱已验证，但绑定在 `Baigui-Yexing`；课程账号 `2177023844` 贡献为 0 → 改判"需整改" |
| 2026-10-29 | 房国栋 | 整改：改用课程账号 noreply `333220585+2177023844@users.noreply.github.com`，`rebase --exec --reset-author` 重写本分支提交 |
| 2026-11-16 | 陈明哲 | 复核本人：`750183023@qq.com` → GitHub 账号 `cmz666-BOT`（id 329059311），提交 `d586002` 作者一致 |
| 2026-11-16 | 魏志国 | 复核本人（`2123345397@qq.com` → `2123345397-star`，提交 `a09c80e`/`01fef20`/`57344f2` 作者映射一致）并代查刘俊琒（`2651720198@qq.com` → `Liujunfeng520`，提交 `4111cdc`）。至此 §4 核查表 5/5 无 ⬜，E4 关闭 |

---

## 9. 关于「提交仍是 baigui」的说明（2026-10-29 复核）

验收时若仍看到「E4 提交仍是 `baigui`」，请区分**两个时间点**：

| 范围 | 作者邮箱 | 能否整改 |
| --- | --- | --- |
| 2026-10-29 之后的新提交（本分支 7 个） | `房国栋 <333220585+2177023844@users.noreply.github.com>` | ✅ 已全部正确 |
| 2026-10-29 之前已合入 `main` 的历史提交 | `baigui <W13636786666@163.com>` → 归属小号 `Baigui-Yexing` | ⚠️ 见下方两种处置 |

### 9.1 为什么不直接改写 `main` 的历史

改写 `main` 上的历史提交会导致：

- 全队所有分支的 `merge-base` 变化，所有人都要 `rebase` 一次；
- 已合并 PR 的提交引用失效（PR 页面的 commits 列表变空或错乱）；
- 与仓库的分支保护规则冲突（需要临时放开保护）。

代价远大于收益，因此**不采用**。

### 9.2 推荐做法：把邮箱从个人小号移到课程账号（可自动修正历史归属）

GitHub 的提交归属是**按邮箱映射**的，所以把邮箱换绑之后，历史提交会自动重新归属到课程账号，**不需要改写任何提交**。

步骤：

1. 登录小号 `Baigui-Yexing` → Settings → Emails → 在 `W13636786666@163.com` 右侧点 **Remove**；
2. 登录课程账号 `2177023844` → Settings → Emails → **Add email address** → 填 `W13636786666@163.com` → 收验证邮件并确认；
3. 等 1–2 分钟，刷新仓库的 Contributors 页面，此前显示为 `Baigui-Yexing` 的提交应变为 `2177023844`；
4. 本地配置保持当前的 noreply 不变（避免公开真实邮箱），`git config --global user.email` 无需改动。

> 副作用：小号会失去该邮箱，其历史提交显示为无关联作者——课程场景下可以接受。
> 若不愿动小号，则采用 9.3。

### 9.3 备选做法：以新提交为准

在验收表里把 E4 的判定口径改为「**2026-10-29 08:00 UTC 之后的所有提交作者均为课程账号**」，
历史提交在本文档登记备案即可。核验命令：

```bash
# 只列本次整改之后的提交，应全部是 noreply 邮箱
git log --since=2026-10-29 --format='%h %an <%ae>'
```

### 9.4 当前核验结果

```text
$ git log origin/main..feature/fangguodong-l4-frontend-demo --format='%ae' | sort | uniq -c
      7 333220585+2177023844@users.noreply.github.com
```

本分支 7 个提交全部绑定课程账号，无 `baigui`、无 `163.com`。
