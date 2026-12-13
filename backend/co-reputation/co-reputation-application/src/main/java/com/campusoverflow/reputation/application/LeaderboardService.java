package com.campusoverflow.reputation.application;

import com.campusoverflow.identity.api.IdentityApi;
import com.campusoverflow.identity.api.UserSummary;
import com.campusoverflow.reputation.api.event.ReputationChangedEvent;
import com.campusoverflow.reputation.domain.LedgerEntry;
import com.campusoverflow.reputation.domain.LedgerRepository;
import com.campusoverflow.reputation.domain.ReputationAccount;
import com.campusoverflow.reputation.domain.ReputationAccountRepository;
import com.campusoverflow.shared.domain.ConflictException;
import com.campusoverflow.shared.event.ProcessedEventStore;
import com.campusoverflow.shared.security.SystemAccounts;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 排行榜：周/月/学期榜来自 Redis ZSET，总榜直接读账户表。 */
@Service
public class LeaderboardService {

    private final LeaderboardStore store;
    private final ReputationAccountRepository accounts;
    private final LedgerRepository ledger;
    private final IdentityApi identity;
    private final ProcessedEventStore processed;
    private final LeaderboardRebuildLock rebuildLock;
    private final Clock clock;

    private static final Duration REBUILD_LOCK_TTL = Duration.ofMinutes(5);

    public LeaderboardService(LeaderboardStore store, ReputationAccountRepository accounts, LedgerRepository ledger,
                              IdentityApi identity, ProcessedEventStore processed, LeaderboardRebuildLock rebuildLock,
                              Clock clock) {
        this.store = store;
        this.accounts = accounts;
        this.ledger = ledger;
        this.identity = identity;
        this.processed = processed;
        this.rebuildLock = rebuildLock;
        this.clock = clock;
    }

    /**
     * 声誉变动 → 写入周/月/学期三个 ZSET。
     *
     * <p>幂等：outbox 可能重复投递同一事件，先用 ProcessedEventStore 占位，
     * 只有首次处理返回 true 时才累加；消费者的名字 "reputation.leaderboard" 是幂等键的一部分，
     * 与同模块其他监听器互不干扰。</p>
     */
    @EventListener
    @Transactional
    public void on(ReputationChangedEvent e) {
        // AI 助教账号不写周/月/学期榜 ZSET（Q-AI 护栏）。
        if (SystemAccounts.isAi(e.userId())) {
            return;
        }
        if (!processed.markProcessed(e.eventId(), "reputation.leaderboard")) {
            return;
        }
        store.increment(e.userId(), e.delta(), e.occurredAt());
    }

    /**
     * 用账本重建周/月/学期三个 ZSET（审计 2-9）。
     *
     * <p>排行榜是可重建的派生数据，权威来源是只追加的声誉账本：Redis 数据丢失、被误清、
     * 或事件重放造成的偏移，都可以用本方法收敛回去。</p>
     *
     * <p>做法：先按待重放流水的时间戳算出会写到的 key 并整批删除，再按 id 顺序重放
     * {@code increment}。之所以先算 key 再删（而不是简单清 `lb:*`），是为了不误删
     * 窗口之外、本次不重放的周期数据。</p>
     *
     * <p>注意：只重建 Redis 侧的周/月/学期榜；总榜（ALL）直接读账户表，无需重建。</p>
     *
     * @param window 重放窗口（向前追溯多久的流水）；传 null 或非正值表示重放全量历史
     * @return 实际重放的流水条数
     */
    public int rebuild(Duration window) {
        boolean full = window == null || window.isZero() || window.isNegative();
        if (!rebuildLock.tryLock(REBUILD_LOCK_TTL)) {
            throw new ConflictException("REP-1008", "排行榜正在重建，请稍后重试");
        }
        try {
            Instant now = clock.instant();
            Instant from = full ? Instant.EPOCH : now.minus(window);
            List<LedgerEntry> entries = ledger.findAllBetween(from, now.plusSeconds(1));
            if (full) {
                // 全量重建：清掉全部历史/幽灵周期 key，再按账本整体重放。
                store.resetAll();
            } else if (!entries.isEmpty()) {
                store.resetFor(entries.stream().map(LedgerEntry::createdAt).toList());
            }
            for (LedgerEntry entry : entries) {
                store.increment(entry.userId(), entry.delta(), entry.createdAt());
            }
            return entries.size();
        } finally {
            rebuildLock.unlock();
        }
    }

    /**
     * 排行榜 Top N。总榜（ALL）读账户表，其余周期读 Redis ZSET；
     * 昵称与认证标记通过 IdentityApi 批量取，避免 N+1。
     */
    @Transactional(readOnly = true)
    public List<LeaderboardEntryView> top(LeaderboardPeriod period, int limit) {
        int size = Math.max(1, Math.min(limit, 100));
        if (period == LeaderboardPeriod.ALL) {
            return viewsOf(accounts.topByReputation(size));
        }
        List<LeaderboardStore.Entry> entries = store.top(period, clock.instant(), size).stream()
                .filter(entry -> !SystemAccounts.isAi(entry.userId()))
                .toList();
        if (entries.isEmpty()) {
            return List.of();
        }
        Map<Long, UserSummary> users = identity.findUsers(
                entries.stream().map(LeaderboardStore.Entry::userId).toList());
        List<LeaderboardEntryView> views = new ArrayList<>(entries.size());
        int rank = 1;
        for (LeaderboardStore.Entry entry : entries) {
            UserSummary user = users.get(entry.userId());
            views.add(new LeaderboardEntryView(rank++, entry.userId(), displayNameOf(user),
                    user != null && user.verified(), entry.score()));
        }
        return views;
    }

    /** 总榜：分数取账户的累计声誉值。 */
    private List<LeaderboardEntryView> viewsOf(List<ReputationAccount> topAccounts) {
        // AI 助教账号不进总榜（Q-AI 护栏）。
        List<ReputationAccount> visible = topAccounts.stream()
                .filter(account -> !SystemAccounts.isAi(account.userId()))
                .toList();
        if (visible.isEmpty()) {
            return List.of();
        }
        Map<Long, UserSummary> users = identity.findUsers(
                visible.stream().map(ReputationAccount::userId).toList());
        List<LeaderboardEntryView> views = new ArrayList<>(visible.size());
        int rank = 1;
        for (ReputationAccount account : visible) {
            UserSummary user = users.get(account.userId());
            views.add(new LeaderboardEntryView(rank++, account.userId(), displayNameOf(user),
                    user != null && user.verified(), account.reputation()));
        }
        return views;
    }

    /** 账号被注销时仍然占位显示，不让榜单出现空洞。 */
    private static String displayNameOf(UserSummary user) {
        return user == null ? "已注销用户" : user.displayName();
    }
}
