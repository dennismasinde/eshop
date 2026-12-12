package io.maddennis.order;

import io.maddennis.ShopConfig;
import io.maddennis.auth.AdminAccount;
import io.maddennis.auth.AdminAccountRepository;
import io.maddennis.auth.AdminRole;
import io.maddennis.cart.PricingService;
import io.maddennis.inventory.InventoryService;
import io.maddennis.inventory.MovementType;
import io.maddennis.notify.OrderNotifier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** Delivery hand-off, delivery outcome and refunds. Plain unit tests with mocked repositories. */
class OrderFulfilmentTest {

    private OrderRepository orders;
    private AdminAccountRepository admins;
    private InventoryService inventory;
    private OrderNotifier notifier;
    private OrderService service;

    private final AdminAccount manager = new AdminAccount("om@shop.co.ke", AdminRole.ORDER_MANAGER);
    private final AdminAccount owner = new AdminAccount("boss@shop.co.ke", AdminRole.ADMIN);
    private final AdminAccount rider = new AdminAccount("rider@shop.co.ke", AdminRole.DELIVERY);
    private final AdminAccount otherRider = new AdminAccount("other@shop.co.ke", AdminRole.DELIVERY);
    private CustomerOrder order;

    @BeforeEach
    void setUp() {
        orders = mock(OrderRepository.class);
        admins = mock(AdminAccountRepository.class);
        inventory = mock(InventoryService.class);
        notifier = mock(OrderNotifier.class);
        service = new OrderService(orders, mock(PricingService.class), new DeliveryFeeService(300, 600),
                new ShopConfig("Eshop", "KES"), inventory, admins, notifier);

        order = new CustomerOrder("ES-TEST0001", "sub-1", "buyer@x.com", "Buyer",
                new DeliveryDetails("Buyer", "254712345678", "Nairobi", "Westlands", "Rd 1", null),
                "254712345678", 10_000, 300, "KES");
        order.addItem(7L, "Phone X", 5_000, 2);
        order.markPaid();
        when(orders.lockByOrderNumber("ES-TEST0001")).thenReturn(Optional.of(order));
        when(admins.findByEmailIgnoreCase("rider@shop.co.ke")).thenReturn(Optional.of(rider));
        when(admins.findByEmailIgnoreCase("om@shop.co.ke")).thenReturn(Optional.of(manager));
    }

    // ---- roles

    @Test
    void deliveryRoleOnlySeesDeliveries() {
        AdminRole r = AdminRole.DELIVERY;
        assertTrue(r.canDeliver());
        assertFalse(r.canSell());
        assertFalse(r.canManageOrders());
        assertFalse(r.canManageCatalog());
        assertFalse(r.canViewReports());
        assertFalse(r.canRefund());
        assertFalse(r.usesAdminWorkspace());
        assertTrue(AdminRole.ORDER_MANAGER.usesAdminWorkspace());
        assertFalse(AdminRole.ORDER_MANAGER.canRefund());
        assertTrue(AdminRole.ADMIN.canRefund());
    }

    // ---- dispatch

    @Test
    void managerDispatchesPaidOrderToADeliveryPerson() {
        service.dispatch(manager, "ES-TEST0001", "Rider@shop.co.ke");
        assertEquals(FulfilmentStatus.OUT_FOR_DELIVERY, order.getFulfilment());
        assertEquals("rider@shop.co.ke", order.getAssignedTo());
        assertNotNull(order.getDispatchedAt());
    }

    @Test
    void oldOrdersWithoutFulfilmentCountAsNotDispatched() {
        assertEquals(FulfilmentStatus.NOT_DISPATCHED, order.getFulfilment());
    }

    @Test
    void onlyOrderManagersAndOwnersMayDispatch() {
        assertThrows(SecurityException.class, () -> service.dispatch(rider, "ES-TEST0001", "rider@shop.co.ke"));
        assertThrows(SecurityException.class, () -> service.dispatch(new AdminAccount("c@shop.co.ke", AdminRole.CASHIER), "ES-TEST0001", "rider@shop.co.ke"));
        AdminAccount off = new AdminAccount("x@shop.co.ke", AdminRole.ADMIN);
        off.setEnabled(false);
        assertThrows(SecurityException.class, () -> service.dispatch(off, "ES-TEST0001", "rider@shop.co.ke"));
    }

    @Test
    void cannotDispatchUnpaidOrRefundedOrDeliveredOrders() {
        CustomerOrder unpaid = new CustomerOrder("ES-UNPAID01", "sub-1", "b@x.com", "B",
                new DeliveryDetails("B", "254712345678", "Nairobi", "T", "A", null), "254712345678", 100, 0, "KES");
        when(orders.lockByOrderNumber("ES-UNPAID01")).thenReturn(Optional.of(unpaid));
        assertThrows(IllegalStateException.class, () -> service.dispatch(manager, "ES-UNPAID01", "rider@shop.co.ke"));

        service.dispatch(manager, "ES-TEST0001", "rider@shop.co.ke");
        service.markDelivered(rider, "ES-TEST0001", null);
        assertThrows(IllegalStateException.class, () -> service.dispatch(manager, "ES-TEST0001", "rider@shop.co.ke"));
    }

    @Test
    void assigneeMustBeAnEnabledDeliveryPerson() {
        assertThrows(IllegalArgumentException.class, () -> service.dispatch(manager, "ES-TEST0001", "om@shop.co.ke"));   // order manager cannot deliver
        assertThrows(IllegalArgumentException.class, () -> service.dispatch(manager, "ES-TEST0001", "nobody@shop.co.ke"));
        assertThrows(IllegalArgumentException.class, () -> service.dispatch(manager, "ES-TEST0001", null));
        assertEquals(FulfilmentStatus.NOT_DISPATCHED, order.getFulfilment());
    }

    // ---- delivery outcome

    @Test
    void deliveryPersonMarksOwnOrderDelivered() {
        service.dispatch(manager, "ES-TEST0001", "rider@shop.co.ke");
        service.markDelivered(rider, "ES-TEST0001", "  Received by Jane ");
        assertEquals(FulfilmentStatus.DELIVERED, order.getFulfilment());
        assertEquals("Received by Jane", order.getDeliveryNote());
        assertEquals("rider@shop.co.ke", order.getDeliveryUpdatedBy());
        assertNotNull(order.getDeliveredAt());
    }

    @Test
    void deliveryPersonCannotTouchSomeoneElsesOrder() {
        service.dispatch(manager, "ES-TEST0001", "rider@shop.co.ke");
        assertThrows(SecurityException.class, () -> service.markDelivered(otherRider, "ES-TEST0001", null));
        assertThrows(SecurityException.class, () -> service.markDeliveryFailed(otherRider, "ES-TEST0001", "x"));
        assertEquals(FulfilmentStatus.OUT_FOR_DELIVERY, order.getFulfilment());
    }

    @Test
    void outcomeOnlyForOrdersThatAreOutForDelivery() {
        assertThrows(IllegalStateException.class, () -> service.markDelivered(owner, "ES-TEST0001", null));
        service.dispatch(manager, "ES-TEST0001", "rider@shop.co.ke");
        service.markDelivered(rider, "ES-TEST0001", null);
        assertThrows(IllegalStateException.class, () -> service.markDeliveryFailed(rider, "ES-TEST0001", "late"));
    }

    @Test
    void failedDeliveryNeedsAReasonAndCanBeSentOutAgain() {
        service.dispatch(manager, "ES-TEST0001", "rider@shop.co.ke");
        assertThrows(IllegalArgumentException.class, () -> service.markDeliveryFailed(rider, "ES-TEST0001", "  "));
        service.markDeliveryFailed(rider, "ES-TEST0001", "Customer unreachable by phone");
        assertEquals(FulfilmentStatus.DELIVERY_FAILED, order.getFulfilment());
        assertEquals("Customer unreachable by phone", order.getDeliveryNote());

        service.dispatch(manager, "ES-TEST0001", "rider@shop.co.ke");     // second attempt
        assertEquals(FulfilmentStatus.OUT_FOR_DELIVERY, order.getFulfilment());
    }

    // ---- refunds

    @Test
    void ownerRefundsAndGoodsGoBackToStock() {
        service.refund(owner, "ES-TEST0001", 10_300, "Customer changed mind", true);
        assertTrue(order.isRefunded());
        assertTrue(order.isFullyRefunded());
        assertEquals(10_300, order.getRefundAmountValue());
        verify(inventory).add(eq(7L), eq(2), eq(MovementType.REFUND_RESTOCK), eq("ES-TEST0001"), eq("boss@shop.co.ke"), anyString());
    }

    @Test
    void refundWithoutRestockLeavesStockAlone() {
        service.refund(owner, "ES-TEST0001", 500, "Goodwill", false);
        assertTrue(order.isRefunded());
        assertFalse(order.isFullyRefunded());
        verifyNoInteractions(inventory);
    }

    @Test
    void refundRulesAreEnforced() {
        assertThrows(SecurityException.class, () -> service.refund(manager, "ES-TEST0001", 100, "x", false));   // order managers cannot refund
        assertThrows(IllegalArgumentException.class, () -> service.refund(owner, "ES-TEST0001", 100, " ", false));
        assertThrows(IllegalArgumentException.class, () -> service.refund(owner, "ES-TEST0001", 0, "x", false));
        assertThrows(IllegalArgumentException.class, () -> service.refund(owner, "ES-TEST0001", 10_301, "x", false));
        service.refund(owner, "ES-TEST0001", 100, "x", false);
        assertThrows(IllegalStateException.class, () -> service.refund(owner, "ES-TEST0001", 100, "again", false));
    }

    @Test
    void cannotRefundWhileOutForDeliveryOrWhenUnpaid() {
        service.dispatch(manager, "ES-TEST0001", "rider@shop.co.ke");
        assertThrows(IllegalStateException.class, () -> service.refund(owner, "ES-TEST0001", 100, "x", false));

        CustomerOrder unpaid = new CustomerOrder("ES-UNPAID01", "sub-1", "b@x.com", "B",
                new DeliveryDetails("B", "254712345678", "Nairobi", "T", "A", null), "254712345678", 100, 0, "KES");
        when(orders.lockByOrderNumber("ES-UNPAID01")).thenReturn(Optional.of(unpaid));
        assertThrows(IllegalStateException.class, () -> service.refund(owner, "ES-UNPAID01", 50, "x", false));
    }

    @Test
    void refundedOrderCannotBeDispatched() {
        service.refund(owner, "ES-TEST0001", 10_300, "x", false);
        assertThrows(IllegalStateException.class, () -> service.dispatch(manager, "ES-TEST0001", "rider@shop.co.ke"));
    }

    // ---- notifications

    @Test
    void dispatchNotifiesWithWhatChanged() {
        service.dispatch(manager, "ES-TEST0001", "Rider@shop.co.ke");
        verify(notifier).dispatched(order, "rider@shop.co.ke", FulfilmentStatus.NOT_DISPATCHED, null, "om@shop.co.ke");
    }

    @Test
    void reassigningRemembersWhoHadItBefore() {
        service.dispatch(manager, "ES-TEST0001", "rider@shop.co.ke");
        when(admins.findByEmailIgnoreCase("other@shop.co.ke")).thenReturn(Optional.of(otherRider));
        service.dispatch(manager, "ES-TEST0001", "other@shop.co.ke");
        verify(notifier).dispatched(order, "other@shop.co.ke", FulfilmentStatus.OUT_FOR_DELIVERY, "rider@shop.co.ke", "om@shop.co.ke");
    }

    @Test
    void deliveryOutcomesAreAnnounced() {
        service.dispatch(manager, "ES-TEST0001", "rider@shop.co.ke");
        service.markDeliveryFailed(rider, "ES-TEST0001", "Customer unreachable by phone");
        verify(notifier).deliveryFailed(order, "rider@shop.co.ke", "Customer unreachable by phone");

        service.dispatch(manager, "ES-TEST0001", "rider@shop.co.ke");
        service.markDelivered(rider, "ES-TEST0001", "Jane");
        verify(notifier).delivered(order, "rider@shop.co.ke");
    }

    @Test
    void refundIsAnnounced() {
        service.refund(owner, "ES-TEST0001", 500, "Goodwill", false);
        verify(notifier).refunded(order, 500);
    }

    @Test
    void nothingIsAnnouncedWhenTheActionIsRejected() {
        assertThrows(SecurityException.class, () -> service.dispatch(rider, "ES-TEST0001", "rider@shop.co.ke"));
        assertThrows(IllegalStateException.class, () -> service.markDelivered(owner, "ES-TEST0001", null));
        assertThrows(IllegalArgumentException.class, () -> service.markDeliveryFailed(rider, "ES-TEST0001", " "));
        assertThrows(SecurityException.class, () -> service.refund(manager, "ES-TEST0001", 100, "x", false));
        verifyNoInteractions(notifier);
    }
}
