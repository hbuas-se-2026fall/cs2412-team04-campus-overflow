# 四个 domain 覆盖率证据（2026-11-29 于 a823251 重采）

> 本地复核：青岑（QA）　日期：2026-11-29（基线 `a823251`，JDK 21.0.10；原采集人陈明哲）
> 门槛：根 POM `domain.coverage.minimum=0.70`，四个 domain 模块各自 `check-domain-coverage` **已在本地执行并通过**
> 数据来源：全仓 `mvn -B -f backend/pom.xml verify -DskipITs -Djacoco.skip=false -Djacoco.dataFile=E:/tmp/coverage-109b.exec`
> **本机路径含中文时** JaCoCo agent 默认写不进 `target/jacoco.exec`；根 POM 现将 `prepare-agent.destFile`、`report.dataFile` 和 `check.dataFile` 统一到 `${jacoco.dataFile}`，本次用 `-Djacoco.dataFile=E:/tmp/coverage-109b.exec` 生成报告。
> 原始日志：[`docs/qa/logs/mvn-verify-coverage-2026-11-29.log`](../../../qa/logs/mvn-verify-coverage-2026-11-29.log)；provenance：[`mvn-verify-coverage-2026-11-29.md`](../../../qa/logs/mvn-verify-coverage-2026-11-29.md)。四个 domain 的 `report` 与 `check` 均执行，输出 “All coverage checks have been met.”；根聚合 POM/父打包模块仍会显示 “missing execution data/classes”，属预期跳过。

## 结果

| 模块 | 行覆盖 | 行覆盖率 | 分支覆盖 | 分支覆盖率 |
| --- | ---: | ---: | ---: | ---: |
| `co-identity-domain` | 109 / 141 | **77.30%** | 54 / 80 | 67.50% |
| `co-qa-domain` | 199 / 241 | **82.57%** | 76 / 100 | 76.00% |
| `co-reputation-domain` | 136 / 171 | **79.53%** | 46 / 58 | 79.31% |
| `co-discovery-domain` | 73 / 93 | **78.49%** | 42 / 62 | 67.74% |

四个模块行覆盖率均 ≥ 70%（本地报告）；2026-11-29 的 `check-domain-coverage` 已随同一命令在本地执行并通过。
最终仍以 CI 的 `mvn verify -DskipITs -Djacoco.skip=false` 为门禁证据；本地日志见上方链接。

## 文件

| 模块 | 截图（JaCoCo HTML） | CSV（复核用） |
| --- | --- | --- |
| Identity | [`coverage-identity.png`](coverage-identity.png) | [`coverage-identity.csv`](coverage-identity.csv) |
| Q&A | [`coverage-qa.png`](coverage-qa.png) | [`coverage-qa.csv`](coverage-qa.csv) |
| Reputation | [`coverage-reputation.png`](coverage-reputation.png) | [`coverage-reputation.csv`](coverage-reputation.csv) |
| Discovery | [`coverage-discovery.png`](coverage-discovery.png) | [`coverage-discovery.csv`](coverage-discovery.csv) |

> 截图是 `target/site/jacoco/index.html` 的原样页面；百分比按 CSV 的
> `LINE_COVERED / (LINE_COVERED + LINE_MISSED)` 计算，避免把页面里的 Missed/Total 当成覆盖率。

## 复现

```powershell
# JDK 21；路径含中文时显式指定 ASCII 的 exec 路径
mvn -B -f backend/pom.xml verify -DskipITs -Djacoco.skip=false `
  -Djacoco.dataFile=E:/tmp/coverage-109b.exec
```

然后打开各模块报告：

```text
backend/co-qa/co-qa-domain/target/site/jacoco/index.html
backend/co-identity/co-identity-domain/target/site/jacoco/index.html
backend/co-reputation/co-reputation-domain/target/site/jacoco/index.html
backend/co-discovery/co-discovery-domain/target/site/jacoco/index.html
```

CI（Linux）上同一命令由「覆盖率门禁」阶段执行；本机若 JDK 25 + JaCoCo 0.8.12 不兼容，请改用 JDK 21 取证。
