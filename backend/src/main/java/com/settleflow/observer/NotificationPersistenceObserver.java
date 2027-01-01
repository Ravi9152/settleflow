package com.settleflow.observer;

import com.settleflow.domain.Notification;
import com.settleflow.domain.User;
import com.settleflow.repository.NotificationRepository;
import com.settleflow.repository.UserRepository;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.UUID;

/**
 * Observer #3: Persists user-facing notifications into PostgreSQL when domain events fire.
 */
@Component
public class NotificationPersistenceObserver implements DomainEventListener {
    private final NotificationRepository notificationRepository;
    private final UserRepository userRepository;

    public NotificationPersistenceObserver(
            NotificationRepository notificationRepository,
            UserRepository userRepository) {
        this.notificationRepository = notificationRepository;
        this.userRepository = userRepository;
    }

    @Override
    public void onEvent(DomainEvent event) {
        switch (event) {
            case DomainEvent.ExpenseCreatedEvent e -> {
                String amt = formatInr(e.totalAmountPaise());
                for (UUID uid : e.participantIds()) {
                    if (uid.equals(e.paidByUserId())) continue;
                    save(uid, e.eventType(),
                            "New expense in " + e.groupName(),
                            e.paidByName() + " added \"" + e.description() + "\" (" + amt + ").");
                }
            }
            case DomainEvent.SettlementCompletedEvent s -> {
                String amt = formatInr(s.amountPaise());
                save(s.toUserId(), s.eventType(),
                        "Payment received in " + s.groupName(),
                        s.fromUserName() + " settled " + amt + " with you via SettleFlow Wallet.");
                save(s.fromUserId(), s.eventType(),
                        "Settlement sent in " + s.groupName(),
                        "You paid " + amt + " to " + s.toUserName() + ".");
            }
            case DomainEvent.WalletTransferEvent t -> {
                String amt = formatInr(t.amountPaise());
                save(t.toUserId(), t.eventType(),
                        "Wallet credit received",
                        t.fromUserName() + " sent you " + amt + (t.description() != null && !t.description().isBlank() ? " — " + t.description() : "."));
                save(t.fromUserId(), t.eventType(),
                        "Wallet transfer sent",
                        "Sent " + amt + " to " + t.toUserName() + ".");
            }
            case DomainEvent.WalletTopUpEvent u -> {
                save(u.userId(), u.eventType(),
                        "Wallet topped up",
                        "Added " + formatInr(u.amountPaise()) + ". New balance: " + formatInr(u.newBalancePaise()) + ".");
            }
        }
    }

    private void save(UUID userId, String type, String title, String message) {
        User user = userRepository.getReferenceById(userId);
        notificationRepository.save(new Notification(UUID.randomUUID(), user, type, title, message));
    }

    private String formatInr(long paise) {
        return String.format(Locale.US, "₹%.2f", paise / 100.0);
    }
}
