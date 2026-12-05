package com.campusoverflow.reputation.domain;

import com.campusoverflow.shared.domain.BusinessRuleException;

/**
 * 声誉账户。不变量：reputation 恒等于该用户所有账本流水 delta 之和（由对账任务 FF-8 验证）。
 * 悬赏积分 = 可用 + 冻结，冻结部分在悬赏结算或到期时释放。
 */
public class ReputationAccount {

    private final long userId;
    private int reputation;
    private int availablePoints;
    private int frozenPoints;
    private int grantedPoints;
    private final long version;

    private ReputationAccount(long userId, int reputation, int availablePoints, int frozenPoints,
                              int grantedPoints, long version) {
        this.userId = userId;
        this.reputation = reputation;
        this.availablePoints = availablePoints;
        this.frozenPoints = frozenPoints;
        this.grantedPoints = grantedPoints;
        this.version = version;
    }

    public static ReputationAccount open(long userId, int initialPoints) {
        if (initialPoints < 0) {
            throw new BusinessRuleException("REP-1006", "初始积分不能为负数");
        }
        return new ReputationAccount(userId, 0, initialPoints, 0, initialPoints, 0);
    }

    /** 兼容旧调用：未显式给 granted 时按“当前余额”回退，仅用于不参与守恒断言的测试/读模型。 */
    public static ReputationAccount reconstitute(long userId, int reputation, int availablePoints, int frozenPoints,
                                                 long version) {
        return reconstitute(userId, reputation, availablePoints, frozenPoints, availablePoints + frozenPoints, version);
    }

    public static ReputationAccount reconstitute(long userId, int reputation, int availablePoints, int frozenPoints,
                                                 int grantedPoints, long version) {
        return new ReputationAccount(userId, reputation, availablePoints, frozenPoints, grantedPoints, version);
    }

    /** 只允许通过账本流水改变声誉（由应用服务保证先写流水）。 */
    public void applyReputation(int delta) {
        // 不截断到 0：reputation 必须等于全部流水 delta 之和（FF-8 对账不变量）。
        reputation += delta;
    }

    /** 发放初始可用积分；只由注册事件（事件 ID 幂等）调用。 */
    public void grantAvailablePoints(int points) {
        if (points < 0) {
            throw new BusinessRuleException("REP-1006", "初始积分不能为负数");
        }
        availablePoints += points;
        grantedPoints += points;
    }

    public void freezePoints(int points) {
        requirePositive(points);
        if (points > availablePoints) {
            throw new BusinessRuleException("REP-1002", "可用悬赏积分不足");
        }
        availablePoints -= points;
        frozenPoints += points;
    }

    /** 悬赏成功发放：冻结积分转出给获奖者（以声誉形式），发起人账户中消失。 */
    public void spendFrozen(int points) {
        ensureFrozen(points);
        frozenPoints -= points;
    }

    /** 悬赏到期：冻结积分退回可用。 */
    public void refundFrozen(int points) {
        ensureFrozen(points);
        frozenPoints -= points;
        availablePoints += points;
        grantedPoints += points;
    }

    private void ensureFrozen(int points) {
        requirePositive(points);
        if (points > frozenPoints) {
            throw new BusinessRuleException("REP-1006", "冻结积分不足");
        }
    }

    private static void requirePositive(int points) {
        if (points <= 0) {
            throw new BusinessRuleException("REP-1006", "积分必须为正数");
        }
    }

    public long userId() { return userId; }
    public int reputation() { return reputation; }
    public int availablePoints() { return availablePoints; }
    public int frozenPoints() { return frozenPoints; }
    public int grantedPoints() { return grantedPoints; }
    public long version() { return version; }
}
