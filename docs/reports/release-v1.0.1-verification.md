# v1.0.1 发布验证（2026-11-29，W-146 补）

| 项 | 结果 |
| --- | --- |
| 发布 PR | #250（develop→main，release 分支 #258 定稿文档）；develop→main 同步 #259 |
| tag | `v1.0.1` → main `93163a1`（**重打说明（W-129/134）**：首打 `08613ec` 早于 #257/#259，审计指出后重打至最终 main 快照；发布例外已在 Release 正文与 v1.0.1.md 注明） |
| GitHub Release | https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/releases/tag/v1.0.1 （published；正文含「发布收尾并入的修复」节与已知问题 W-130 更新） |
| CI | main run [`46213510675`](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/actions/runs/46213510675) **success**（后端五阶段含集成测试/前端/镜像） |
| 全量测试 | 286（281 单测 + 5 FlowIT）；本地复跑 main `93163a1` BUILD SUCCESS（2026-11-29，见 final-test-report 尾注） |
| PO 签认 | 魏志国 ______ 日期 ______（发布人：陈明哲 SM / 魏志国 PO，PR #258 定稿） |

## 遗留

- Sonar 最终快照（93163a1）复扫未做（QUAL-01，需 SonarQube 机器）
- 两次彩排（T4-08）未执行
