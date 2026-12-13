-- Q-68：积分守恒需要知道每个账户“累计获得了多少初始/晋升积分”。
-- 守恒式：granted_points = available_points + frozen_points + 该用户已 AWARDED 悬赏花掉的积分。
ALTER TABLE rep_account
    ADD COLUMN granted_points INT NOT NULL DEFAULT 0 COMMENT '累计发放的悬赏积分（初始+晋升）';

-- 历史账户回填：当前余额 + 已通过 AWARDED 悬赏花掉的积分。
UPDATE rep_account a
LEFT JOIN (
    SELECT sponsor_id, SUM(points) AS awarded
    FROM rep_bounty
    WHERE status = 'AWARDED'
    GROUP BY sponsor_id
) b ON b.sponsor_id = a.user_id
SET a.granted_points = a.available_points + a.frozen_points + COALESCE(b.awarded, 0);
