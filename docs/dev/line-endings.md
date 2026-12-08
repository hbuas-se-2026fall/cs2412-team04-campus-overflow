# Windows 行尾（CRLF/LF）一次性处理

> 对应改动：仓库根目录 `.gitattributes`（全仓 `eol=lf`，`ps1/psm1/bat/cmd` 例外保留 CRLF）。
> 本文解决的是**已经检出到本机的工作区**，新克隆的仓库不需要任何操作。

## 1. 现象与原因

Windows 版 Git 默认 `core.autocrlf=true`：索引里是 LF，检出到工作区时自动变 CRLF。

而 `frontend/.prettierrc` 写的是 `endOfLine: "lf"`，于是 `npm run format:check`（CI 同样跑）
会在 Windows 上对 **33 个根本没改过的** `frontend/src` 源文件报 `Delete ␍`，本地质量门禁永远是红的。

`.gitattributes` 把 `*` 定为 `text=auto eol=lf` 之后：

- **索引（仓库内容）本来就是 LF**，`git add --renormalize .` 不会产生任何 diff —— 这也是本 PR
  没有 renormalize 提交的原因：没有内容需要"重新归一"；
- 但 `.gitattributes` **只影响之后的 checkout / add**。已经在磁盘上的 CRLF 文件，
  只要 `git status` 认为它没变，Git 就不会重写它，于是本地误报继续存在。

结论：仓库侧不需要额外提交，**每个已经克隆过的 Windows 工作区需要做一次重新检出**。

## 2. 一次性处理（三选一）

先确认工作区没有未提交的改动（下面第 1 条会覆盖工作区文件）：

```powershell
git status --short      # 必须是空的；否则先 commit 或 stash
```

**A. 用索引重写工作区（最快）**

```powershell
git checkout-index -a -f
```

**B. 删掉再检出（等价，稍慢）**

```powershell
git ls-files -z | ForEach-Object { $_ -split "`0" } | Where-Object { $_ } | Remove-Item -Force
git checkout -- .
```

**C. 重新克隆（最稳，但依赖要重装）**

```powershell
cd ..
git clone <repo-url> campus-overflow-fresh
```

> ⚠️ `git checkout-index -a -f` 会**直接覆盖工作区**里所有已跟踪文件，未提交的改动会丢失。
> 只要先 `git status` 确认干净就安全。

## 3. 验证

```powershell
# 1) 工作区文本文件应全部是 w/lf（97 个二进制是 w/-text）
git ls-files --eol | ForEach-Object { ($_ -split "\s+")[0] } | Group-Object | Select-Object Name,Count

# 期望：w/lf 与 w/-text，不应出现 w/crlf

# 2) 前端格式门禁应转绿
cd frontend
npx prettier --check "src/**/*.{ts,tsx,css,json}"
```

`git ls-files --eol` 各列含义：`i/` = 索引（仓库真实存储），`w/` = 工作区，`attr/` = 命中的属性规则。
正常状态是 **`i/lf` + `w/lf`**；若出现 `i/crlf` 说明有人绕过了 `text=auto`（需要用
`git add --renormalize <path>` 修回索引）。

## 4. 以后新增文件

`.gitattributes` 生效后无需任何手工操作：`git add` 入库即 LF，检出也是 LF（`*.ps1` 例外，保持 CRLF）。
编辑器里建议把 `files.eol` 设为 `\n`，避免 IDE 另存时又写回 CRLF（对 `.ps1` 请保持 CRLF）。
