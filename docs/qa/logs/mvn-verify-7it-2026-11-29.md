# Full verify provenance (2026-11-29, 7 FlowIT)

- Base: `origin/develop` `a823251` + 本轮审计修复
- Command: `mvn -B -f backend/pom.xml verify -Djacoco.skip=true`
- Result: BUILD SUCCESS; 282 surefire + 7 FlowIT = 289
- Added: 同用户并发投票（首票/改投/撤销）与顶层评论删除并发回复不回孤儿
- Raw log: [`mvn-verify-7it-2026-11-29.log`](mvn-verify-7it-2026-11-29.log)
