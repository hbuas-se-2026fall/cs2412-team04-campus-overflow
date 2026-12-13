# 答辩材料目录（D4 / D5）

> 团队：cs2412-team04 / TeamX　项目：CampusOverflow 校园问答与声誉平台
> 提交人：陈明哲（D4、D5）　日期：2026-12-13
> 基线：tag `v1.0.3`；main 已合并 v1.0.4 收口 PR #299

## D4 测试报告

| 文件 | 说明 |
| --- | --- |
| [`D4-测试报告.pdf`](D4-测试报告.pdf) | 提交版（5 页） |
| [`D4-测试报告.docx`](D4-测试报告.docx) | 可编辑源文件 |
| [`D4-coverage/index.html`](D4-coverage/index.html) | 四域覆盖率 HTML 汇总（含 PNG/CSV 链接） |
| [`D4-coverage/`](D4-coverage/) | JaCoCo CSV、截图与说明 |

测试口径：2026-11-29 实跑 **282 单测 + 7 FlowIT + 21 前端**；四域行覆盖率
identity 77.30% / qa 82.57% / reputation 79.53% / discovery 78.49%。
Q-64/Q-68 后续新增单测未混入本表，最终以 CI 的 surefire/failsafe XML 汇总为准。

## D5 Git 协作报告

| 文件 | 说明 |
| --- | --- |
| [`D5-Git协作报告.md`](D5-Git协作报告.md) | Markdown 提交版 |
| [`D5-Git协作报告.pdf`](D5-Git协作报告.pdf) | PDF 提交版（4 页） |
| [`D5-Git协作报告.docx`](D5-Git协作报告.docx) | 可编辑源文件 |

Git 数据：2026-12-10 快照，366 次非合并提交、232 个已合并 PR；5 人均有提交、PR 与非作者 Review。

## 口径说明

- SonarQube 最终 HEAD 未复扫（baseline `3750111` PASSED）；D4 中如实标注。
- T4-08 两次彩排未执行；D4/D5 不将其写成已完成。
- D4 的浏览器层 E2E 由 Spring Boot FlowIT 覆盖服务端旅程，无独立 Playwright 套件。

## D8 个人贡献声明（陈明哲）

- [D8-individual/](D8-individual/)：PDF + DOCX + 说明
- 提交前需本人补填学号、签名、日期。

