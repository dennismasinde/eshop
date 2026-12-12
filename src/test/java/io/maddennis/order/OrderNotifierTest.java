package io.maddennis.order;

import io.maddennis.ShopConfig;
import io.maddennis.notify.NotificationService;
import io.maddennis.notify.NotificationType;
import io.maddennis.notify.OrderNotifier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

/** Who is told what, and who is left alone. Lives in the order package because it builds orders directly. */
class OrderNotifierTest {

    private static final String NUMBER = "ES-TEST0001";
    private static final String CUSTOMER_LINK = "order/ES-TEST0001";

    private NotificationService notifications;
    private OrderNotifier notifier;
    private CustomerOrder order;

    @BeforeEach
    void setUp() {
        notifications = mock(NotificationService.class);
        notifier = new OrderNotifier(notifications, new ShopConfig("Eshop", "KES"));
        order = new CustomerOrder(NUMBER, "sub-1", "buyer@x.com", "Buyer",
                new DeliveryDetails("Buyer", "254712345678", "Nairobi", "Westlands", "Rd 1", null),
                "254712345678", 10_000, 300, "KES");
        order.addItem(7L, "Phone X", 5_000, 2);
        order.markPaid();
    }

    // ---- payment

    @Test
    void paymentReceivedTellsTheCustomerAndTheOrderManagers() {
        notifier.paymentReceived(order);
        verify(notifications).send(eq("buyer@x.com"), eq(NotificationType.PAYMENT_RECEIVED), eq("Payment received"),
                contains("KES 10,300"), eq(CUSTOMER_LINK), eq(NUMBER));
        verify(notifications).sendToOrderManagers(eq(NotificationType.NEW_ORDER), eq("New order to dispatch"), contains(NUMBER),
                eq("admin?section=Orders&filter=TO_DISPATCH"), eq(NUMBER), isNull());
    }

    @Test
    void aLatePaymentAlsoAlertsTheOwners() {
        notifier.latePayment(order);
        verify(notifications).send(eq("buyer@x.com"), eq(NotificationType.PAYMENT_RECEIVED), anyString(), anyString(), anyString(), anyString());
        verify(notifications).sendToOwners(eq(NotificationType.PAYMENT_ATTENTION), contains(NUMBER), anyString(), anyString(), eq(NUMBER));
    }

    @Test
    void aFailedPaymentOnlyTellsTheCustomer() {
        notifier.paymentFailed(order);
        verify(notifications).send(eq("buyer@x.com"), eq(NotificationType.PAYMENT_FAILED), anyString(), contains(NUMBER), eq(CUSTOMER_LINK), eq(NUMBER));
        verifyNoMoreInteractions(notifications);
    }

    @Test
    void aMismatchAndADuplicateNeedAHumanButOnlyTheCustomerHearsItGently() {
        notifier.paymentMismatch(order, "ES-TEST0001-ABC123");
        verify(notifications).send(eq("buyer@x.com"), eq(NotificationType.PAYMENT_REVIEW), anyString(), anyString(), anyString(), anyString());
        verify(notifications).sendToOwners(eq(NotificationType.PAYMENT_ATTENTION), contains("mismatch"), contains("ES-TEST0001-ABC123"), anyString(), eq(NUMBER));

        notifier.duplicatePayment(order, "ES-TEST0001-XYZ789");
        verify(notifications).sendToOwners(eq(NotificationType.PAYMENT_ATTENTION), contains("Duplicate"), contains("ES-TEST0001-XYZ789"), anyString(), eq(NUMBER));
    }

    // ---- cancel

    @Test
    void anExpiredOrderSaysItWasNotPaidInTime() {
        notifier.orderCancelled(order, "system: unpaid order expired");
        verify(notifications).send(eq("buyer@x.com"), eq(NotificationType.ORDER_CANCELLED), eq("Order cancelled"), contains("in time"), eq(CUSTOMER_LINK), eq(NUMBER));
    }

    @Test
    void anOrderCancelledByTheShopSaysSo() {
        notifier.orderCancelled(order, "om@shop.co.ke");
        verify(notifications).send(eq("buyer@x.com"), eq(NotificationType.ORDER_CANCELLED), anyString(), contains("cancelled by the shop"), anyString(), anyString());
    }

    // ---- dispatch

    @Test
    void firstDispatchTellsTheCustomerAndTheDeliveryPerson() {
        notifier.dispatched(order, "rider@shop.co.ke", FulfilmentStatus.NOT_DISPATCHED, null, "om@shop.co.ke");
        verify(notifications).send(eq("buyer@x.com"), eq(NotificationType.ORDER_DISPATCHED), eq("Out for delivery"), contains("Westlands"), eq(CUSTOMER_LINK), eq(NUMBER));
        verify(notifications).send(eq("rider@shop.co.ke"), eq(NotificationType.DELIVERY_ASSIGNED), anyString(), contains(NUMBER), eq("deliveries"), eq(NUMBER));
        verify(notifications, never()).send(anyString(), eq(NotificationType.DELIVERY_UNASSIGNED), anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void sendingItOutAgainAfterAFailureSaysAgain() {
        notifier.dispatched(order, "rider@shop.co.ke", FulfilmentStatus.DELIVERY_FAILED, "rider@shop.co.ke", "om@shop.co.ke");
        verify(notifications).send(eq("buyer@x.com"), eq(NotificationType.ORDER_DISPATCHED), eq("Out for delivery again"), anyString(), anyString(), anyString());
    }

    @Test
    void reassigningDoesNotBotherTheCustomerButMovesTheJobBetweenDeliveryPeople() {
        notifier.dispatched(order, "other@shop.co.ke", FulfilmentStatus.OUT_FOR_DELIVERY, "rider@shop.co.ke", "om@shop.co.ke");
        verify(notifications, never()).send(eq("buyer@x.com"), any(), anyString(), anyString(), anyString(), anyString());
        verify(notifications).send(eq("other@shop.co.ke"), eq(NotificationType.DELIVERY_ASSIGNED), anyString(), anyString(), anyString(), anyString());
        verify(notifications).send(eq("rider@shop.co.ke"), eq(NotificationType.DELIVERY_UNASSIGNED), anyString(), contains(NUMBER), eq("deliveries"), eq(NUMBER));
    }

    @Test
    void dispatchingToTheSamePersonAgainChangesNothing() {
        notifier.dispatched(order, "rider@shop.co.ke", FulfilmentStatus.OUT_FOR_DELIVERY, "Rider@shop.co.ke", "om@shop.co.ke");
        verifyNoInteractions(notifications);
    }

    @Test
    void anOwnerDispatchingToThemselvesIsNotNotifiedAboutItsOwnAction() {
        notifier.dispatched(order, "boss@shop.co.ke", FulfilmentStatus.NOT_DISPATCHED, null, "boss@shop.co.ke");
        verify(notifications).send(eq("buyer@x.com"), eq(NotificationType.ORDER_DISPATCHED), anyString(), anyString(), anyString(), anyString());
        verify(notifications, never()).send(eq("boss@shop.co.ke"), any(), anyString(), anyString(), anyString(), anyString());
    }

    // ---- delivery outcome

    @Test
    void deliveredTellsTheCustomerAndTheManagersExceptWhoRecordedIt() {
        order.dispatchTo("rider@shop.co.ke");
        order.recordDelivered("rider@shop.co.ke", "Jane");
        notifier.delivered(order, "rider@shop.co.ke");
        verify(notifications).send(eq("buyer@x.com"), eq(NotificationType.ORDER_DELIVERED), eq("Order delivered"), contains("Received by: Jane"), eq(CUSTOMER_LINK), eq(NUMBER));
        verify(notifications).sendToOrderManagers(eq(NotificationType.ORDER_DELIVERED), anyString(), contains("rider"), anyString(), eq(NUMBER), eq("rider@shop.co.ke"));
    }

    @Test
    void aFailedDeliveryGivesTheCustomerTheReasonAndTheManagersAJobToDo() {
        notifier.deliveryFailed(order, "rider@shop.co.ke", "Customer unreachable by phone");
        verify(notifications).send(eq("buyer@x.com"), eq(NotificationType.DELIVERY_FAILED), anyString(), contains("Customer unreachable by phone"), eq(CUSTOMER_LINK), eq(NUMBER));
        verify(notifications).sendToOrderManagers(eq(NotificationType.DELIVERY_FAILED), contains(NUMBER), contains("Customer unreachable by phone"),
                eq("admin?section=Orders&filter=FAILED"), eq(NUMBER), eq("rider@shop.co.ke"));
    }

    // ---- refund

    @Test
    void aRefundTellsTheCustomerTheAmount() {
        notifier.refunded(order, 500);
        verify(notifications).send(eq("buyer@x.com"), eq(NotificationType.ORDER_REFUNDED), anyString(), contains("KES 500"), eq(CUSTOMER_LINK), eq(NUMBER));
    }
}
