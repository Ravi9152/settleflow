package com.settleflow.observer;

import com.settleflow.cache.GroupCacheService;
import org.springframework.stereotype.Component;

/**
 * Observer #2: Invalidates Redis debt graph caches whenever a group's
 * expenses or settlements change (cache-aside consistency).
 */
@Component
public class CacheInvalidationObserver implements DomainEventListener {
    private final GroupCacheService groupCacheService;

    public CacheInvalidationObserver(GroupCacheService groupCacheService) {
        this.groupCacheService = groupCacheService;
    }

    @Override
    public void onEvent(DomainEvent event) {
        if (event instanceof DomainEvent.ExpenseCreatedEvent e) {
            groupCacheService.evictGroup(e.groupId());
        } else if (event instanceof DomainEvent.SettlementCompletedEvent s) {
            groupCacheService.evictGroup(s.groupId());
        }
    }
}
