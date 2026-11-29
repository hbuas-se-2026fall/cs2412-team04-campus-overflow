# Coverage run provenance (2026-11-29)

- Commit: `a823251` (`origin/develop`, PR #254～#257)
- JDK: 21.0.10; Maven 3.9.2
- Command: `mvn -B -f backend/pom.xml verify -DskipITs -Djacoco.skip=false -Djacoco.dataFile=E:/tmp/coverage-109b.exec`
- Raw log: [`mvn-verify-coverage-2026-11-29.log`](mvn-verify-coverage-2026-11-29.log)
- Result: BUILD SUCCESS; four domain `report` + `check-domain-coverage` executed and all checks met.
- Note: root aggregator/parent packaging modules still log “missing execution data/classes”；这是聚合 POM 的预期跳过，不是四个 domain 的报告缺失。四个 domain 的 CSV 已同步到 `docs/final/screenshots/coverage/`。
