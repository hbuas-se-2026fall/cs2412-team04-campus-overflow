-- AI 助教系统账号（Q-AI 数据底座）：离线内置账号，负 ID 避免占用自增主键。
-- 不可登录：status=DISABLED，密码哈希为无法匹配的占位值；随机 IV 的密文仅用于满足字段非空约束，
-- 任何人都无法用已知密钥解密出有意义的邮箱，digest 同理不可用（AI 账号不参与登录/找回）。
INSERT INTO id_user (id, username, display_name, email_cipher, email_hash, password_hash,
                     role, status, verified, college, class_name, created_at, version)
SELECT -100, 'ai_assistant', 'AI助教',
       'AI_ASSISTANT_OFFLINE_ACCOUNT_NO_LOGIN',
       'ai_assistant_offline_account_no_login',
       'DISABLED',
       'AI', 'DISABLED', TRUE, NULL, NULL, NOW(6), 0
WHERE NOT EXISTS (SELECT 1 FROM id_user WHERE id = -100);
