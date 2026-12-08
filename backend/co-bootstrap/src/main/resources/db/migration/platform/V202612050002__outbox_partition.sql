-- 发件箱分区：把「严格顺序」的作用域从全局收敛到聚合分区（Q-71 / #289）。
--
-- 背景：旧实现按 id 全局顺序投递，失败时用「延长后续行租约」的办法维持顺序，
-- 但 SELECT 只认领租约已到期的行，失败行退避期间仍会被后续事件绕过；
-- 且批次之外新插入的事件根本不在 holdFollowing 的 id 集合里，必然越序。
--
-- 现在：同一 partition_key 内「只认领最老的一条未投递事件」（NOT EXISTS 断言），
-- 新事件无论何时插入都无法越过它前面的未投递事件；不同分区互不阻塞。
ALTER TABLE outbox_event
    ADD COLUMN partition_key VARCHAR(96) NOT NULL DEFAULT '' COMMENT '投递分区：同一聚合共用，分区内严格按 id 顺序' AFTER id,
    ADD KEY idx_outbox_partition_head (partition_key, published_at, id);

-- 历史行回填为「逐事件分区」，保持升级前的既有行为（无跨事件顺序约束），
-- 升级后新写入的事件由 OutboxIntegrationEventPublisher 写入真实分区键。
UPDATE outbox_event
SET partition_key = CONCAT('event:', event_id)
WHERE partition_key = '';
