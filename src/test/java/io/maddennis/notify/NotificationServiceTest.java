package io.maddennis.notify;

import io.maddennis.auth.AdminAccount;
import io.maddennis.auth.AdminAccountRepository;
import io.maddennis.auth.AdminRole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** Storing, addressing and announcing notifications. Plain unit tests with mocked repositories. */
class NotificationServiceTest {

    private AppNotificationRepository repo;
    private AdminAccountRepository admins;
    private NotificationService service;

    @BeforeEach
    void setUp() {
        repo = mock(AppNotificationRepository.class);
        admins = mock(AdminAccountRepository.class);
        service = new NotificationService(repo, admins, mock(PlatformTransactionManager.class));
    }

    private List<AppNotification> saved(int times) {
        ArgumentCaptor<AppNotification> c = ArgumentCaptor.forClass(AppNotification.class);
        verify(repo, times(times)).save(c.capture());
        return c.getAllValues();
    }

    @Test
    void storesForTheNormalisedEmailAndTellsOpenTabs() {
        AtomicInteger pings = new AtomicInteger();
        service.addListener("buyer@x.com", pings::incrementAndGet);

        service.send("  Buyer@X.com ", NotificationType.PAYMENT_RECEIVED, "Paid", "Thanks", "order/ES-1", "ES-1");

        AppNotification n = saved(1).get(0);
        assertEquals("buyer@x.com", n.getRecipientEmail());
        assertEquals(NotificationType.PAYMENT_RECEIVED, n.getType());
        assertEquals("order/ES-1", n.getLink());
        assertFalse(n.isRead());
        assertEquals(1, pings.get());
    }

    @Test
    void aRemovedListenerIsNotCalled() {
        AtomicInteger pings = new AtomicInteger();
        var registration = service.addListener("buyer@x.com", pings::incrementAndGet);
        registration.remove();
        service.send("buyer@x.com", NotificationType.ORDER_DELIVERED, "Delivered", "Done", null, "ES-1");
        assertEquals(0, pings.get());
    }

    @Test
    void aBlankRecipientIsIgnored() {
        service.send(null, NotificationType.ORDER_DELIVERED, "t", "b", null, null);
        service.send("   ", NotificationType.ORDER_DELIVERED, "t", "b", null, null);
        verifyNoInteractions(repo);
    }

    @Test
    void longTextIsCutToFitTheColumns() {
        service.send("a@x.com", NotificationType.ORDER_DELIVERED, "t".repeat(300), "b".repeat(900), null, null);
        AppNotification n = saved(1).get(0);
        assertEquals(NotificationService.MAX_TITLE, n.getTitle().length());
        assertEquals(NotificationService.MAX_BODY, n.getBody().length());
    }

    @Test
    void orderManagerAlertsSkipDisabledStaffNonManagersAndWhoDidIt() {
        AdminAccount off = new AdminAccount("off@shop.co.ke", AdminRole.ORDER_MANAGER);
        off.setEnabled(false);
        when(admins.findAllByOrderByEmailAsc()).thenReturn(List.of(
                new AdminAccount("boss@shop.co.ke", AdminRole.ADMIN),
                new AdminAccount("om@shop.co.ke", AdminRole.ORDER_MANAGER),
                new AdminAccount("om2@shop.co.ke", AdminRole.ORDER_MANAGER),
                new AdminAccount("rider@shop.co.ke", AdminRole.DELIVERY),
                new AdminAccount("till@shop.co.ke", AdminRole.CASHIER),
                off));

        service.sendToOrderManagers(NotificationType.NEW_ORDER, "New", "body", "admin", "ES-1", "OM@shop.co.ke");

        Set<String> to = saved(2).stream().map(AppNotification::getRecipientEmail).collect(Collectors.toSet());
        assertEquals(Set.of("boss@shop.co.ke", "om2@shop.co.ke"), to);
    }

    @Test
    void ownerAlertsGoOnlyToTheRolesThatHandleMoney() {
        when(admins.findAllByOrderByEmailAsc()).thenReturn(List.of(
                new AdminAccount("root@shop.co.ke", AdminRole.SUPER_ADMIN),
                new AdminAccount("boss@shop.co.ke", AdminRole.ADMIN),
                new AdminAccount("om@shop.co.ke", AdminRole.ORDER_MANAGER)));

        service.sendToOwners(NotificationType.PAYMENT_ATTENTION, "Check", "body", "admin", "ES-1");

        Set<String> to = saved(2).stream().map(AppNotification::getRecipientEmail).collect(Collectors.toSet());
        assertEquals(Set.of("root@shop.co.ke", "boss@shop.co.ke"), to);
    }

    @Test
    void aStorageFailureNeverEscapesAndNobodyIsToldAboutAMissingRow() {
        when(repo.save(any(AppNotification.class))).thenThrow(new RuntimeException("db down"));
        AtomicInteger pings = new AtomicInteger();
        service.addListener("buyer@x.com", pings::incrementAndGet);

        assertDoesNotThrow(() -> service.send("buyer@x.com", NotificationType.PAYMENT_RECEIVED, "Paid", "Thanks", null, null));
        assertEquals(0, pings.get());
    }

    @Test
    void readingAndMarkingUseTheNormalisedEmail() {
        when(repo.countByRecipientEmailAndReadAtIsNull("buyer@x.com")).thenReturn(3L);
        assertEquals(3, service.unreadCount(" BUYER@x.com "));

        service.markRead(" BUYER@x.com ", 7L);
        verify(repo).markRead(eq(7L), eq("buyer@x.com"), any(Instant.class));

        service.markAllRead("Buyer@x.com");
        verify(repo).markAllRead(eq("buyer@x.com"), any(Instant.class));

        service.markRead("buyer@x.com", null);                        // no id: nothing to mark
        verify(repo, times(1)).markRead(any(), any(), any(Instant.class));
    }
}
