# Full verify provenance (2026-11-29)

- Base: `origin/develop` `a823251` + 本轮审计修复
- JDK: 21.0.10; Maven 3.9.2; Docker Desktop 29.9.3 (WSL2 engine)
- Compatibility: `backend/co-bootstrap/src/test/resources/docker-java.properties` pins `api.version=1.44`, because Testcontainers 1.21.3/docker-java defaults to 1.32 which Docker 29 rejects (minimum 1.40).
- Command: `mvn -B -f backend/pom.xml verify -Djacoco.skip=false -Djacoco.dataFile=E:/tmp/coverage-109c.exec`
- Result: BUILD SUCCESS; 282 surefire + 6 FlowIT = 288; four domain coverage checks passed.
- Raw log: [`mvn-verify-2026-11-29.log`](mvn-verify-2026-11-29.log)
