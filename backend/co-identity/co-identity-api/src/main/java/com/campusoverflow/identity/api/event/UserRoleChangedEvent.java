package com.campusoverflow.identity.api.event;

import com.campusoverflow.shared.event.IntegrationEvent;
import com.campusoverflow.shared.security.Role;
import java.time.Instant;

/** 管理员变更用户全局角色。Reputation 订阅以幂等补发晋升积分（审计 W-67/Q-67，PO 决策：晋升补发一次）。 */
public record UserRoleChangedEvent(String eventId, Instant occurredAt, long userId, String username,
        Role oldRole, Role newRole) implements IntegrationEvent {
}
