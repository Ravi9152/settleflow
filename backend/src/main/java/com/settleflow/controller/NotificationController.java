package com.settleflow.controller;

import com.settleflow.dto.ApiDtos.NotificationDto;
import com.settleflow.security.CurrentUser;
import com.settleflow.service.NotificationService;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/notifications")
@Tag(name = "Notifications (Observer Feed)")
public class NotificationController {
    private final NotificationService notificationService;

    public NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @GetMapping
    public List<NotificationDto> list(@AuthenticationPrincipal CurrentUser user) {
        return notificationService.listRecent(user.id());
    }

    @GetMapping("/unread-count")
    public Map<String, Long> unreadCount(@AuthenticationPrincipal CurrentUser user) {
        return Map.of("count", notificationService.unreadCount(user.id()));
    }

    @PostMapping("/mark-all-read")
    public Map<String, Integer> markAllRead(@AuthenticationPrincipal CurrentUser user) {
        return Map.of("updated", notificationService.markAllRead(user.id()));
    }
}
