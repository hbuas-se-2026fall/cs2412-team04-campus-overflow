package com.campusoverflow.reputation.infrastructure.jobs;

import com.campusoverflow.reputation.application.BountyService;
import com.campusoverflow.reputation.application.ReconciliationService;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 定时任务：悬赏到期处理；声誉对账（FF-8，结果以指标 co_reputation_mismatches 暴露给 Prometheus 告警）。 */
@Component
public class ReputationJobs {

    private static final Logger log = LoggerFactory.getLogger(ReputationJobs.class);

    private final BountyService bounties;
    private final ReconciliationService reconciliation;
    private final AtomicInteger mismatches;
    private final AtomicInteger pointsMismatches;
    private final AtomicInteger negativeAvailableMismatches;
    private final AtomicInteger conservationMismatches;
    private final AtomicInteger awardMismatches;

    public ReputationJobs(BountyService bounties, ReconciliationService reconciliation, MeterRegistry registry) {
        this.bounties = bounties;
        this.reconciliation = reconciliation;
        this.mismatches = registry.gauge("co_reputation_mismatches", new AtomicInteger(0));
        this.pointsMismatches = registry.gauge("co_reputation_points_mismatches", new AtomicInteger(0));
        this.negativeAvailableMismatches = registry.gauge("co_reputation_negative_available", new AtomicInteger(0));
        this.conservationMismatches = registry.gauge("co_reputation_conservation_mismatches", new AtomicInteger(0));
        this.awardMismatches = registry.gauge("co_reputation_award_mismatches", new AtomicInteger(0));
    }

    @Scheduled(fixedDelayString = "${co.reputation.bounty-expiry-interval-ms:300000}")
    public void expireBounties() {
        int n = bounties.expireDue();
        if (n > 0) {
            log.info("已关闭 {} 个到期悬赏并退回积分", n);
        }
    }

    /** 每 60s 刷新一次对账指标，便于 Grafana 面板与“人为造 1 → 归零”的演示。 */
    @Scheduled(fixedDelayString = "${co.reputation.reconcile-interval-ms:60000}",
            initialDelayString = "${co.reputation.reconcile-initial-delay-ms:15000}")
    public void reconcile() {
        List<ReconciliationService.Mismatch> result = reconciliation.reconcile();
        List<ReconciliationService.PointsMismatch> points = reconciliation.reconcilePoints();
        ReconciliationService.IntegrityReport integrity = reconciliation.reconcileIntegrity();
        mismatches.set(result.size());
        pointsMismatches.set(points.size());
        negativeAvailableMismatches.set(integrity.negativeAvailable().size());
        conservationMismatches.set(integrity.conservation().size());
        awardMismatches.set(integrity.awards().size());
        if (result.isEmpty() && points.isEmpty() && integrity.clean()) {
            log.info("对账通过：声誉=流水，冻结积分=OPEN 悬赏，积分守恒与 AWARDED 奖励流水一致");
        } else {
            log.error("对账发现 {} 个声誉不一致、{} 个积分不一致、{} 个负可用、{} 个守恒不一致、{} 个悬赏奖励缺流水",
                    result.size(), points.size(), integrity.negativeAvailable().size(),
                    integrity.conservation().size(), integrity.awards().size());
        }
    }
}
