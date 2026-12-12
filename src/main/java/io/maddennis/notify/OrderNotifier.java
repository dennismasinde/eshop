package io.maddennis.notify;

import io.maddennis.ShopConfig;
import io.maddennis.order.CustomerOrder;
import io.maddennis.order.FulfilmentStatus;
import org.springframework.stereotype.Service;

import static io.maddennis.notify.NotificationType.*;

/**
 * All the wording of order and payment notifications lives here, so the services only say WHAT happened.
 * Customers are told in plain language; staff get what they need to act. Call these from inside the
 * transaction that changes the order: nothing is stored until that transaction commits.
 */
@Service
public class OrderNotifier {

    private static final String TO_DISPATCH = "admin?section=Orders&filter=TO_DISPATCH";
    private static final String DELIVERY_FAILED_LINK = "admin?section=Orders&filter=FAILED";
    private static final String ORDERS = "admin?section=Orders";

    private final NotificationService notifications;
    private final ShopConfig shop;

    public OrderNotifier(NotificationService notifications, ShopConfig shop) {
        this.notifications = notifications;
        this.shop = shop;
    }

    // ------------------------------------------------------------------ payment

    /** A payment settled and the order is now paid. */
    public void paymentReceived(CustomerOrder o) {
        String n = o.getOrderNumber();
        notifications.send(o.getCustomerEmail(), PAYMENT_RECEIVED, "Payment received",
                "We've received " + shop.money(o.getTotal()) + " for order " + n + ". We'll arrange delivery and keep you updated here.",
                customerLink(o), n);
        notifications.sendToOrderManagers(NEW_ORDER, "New order to dispatch",
                n + " · " + shop.money(o.getTotal()) + " · " + o.getCustomerName() + ", " + o.getDeliveryTown() + ", " + o.getDeliveryCounty(),
                TO_DISPATCH, n, null);
    }

    /** The shopper paid after the order had been cancelled or expired; the order was honoured and stock re-taken. */
    public void latePayment(CustomerOrder o) {
        paymentReceived(o);
        notifications.sendToOwners(PAYMENT_ATTENTION, "Late payment: " + o.getOrderNumber(),
                "Payment arrived after the order was cancelled or expired. It was marked paid and the stock taken again. Check for negative stock.",
                ORDERS, o.getOrderNumber());
    }

    /** A payment attempt failed or was reversed while the order is still unpaid. */
    public void paymentFailed(CustomerOrder o) {
        notifications.send(o.getCustomerEmail(), PAYMENT_FAILED, "Payment not completed",
                "Your payment attempt for order " + o.getOrderNumber() + " didn't go through. Open the order to try again.",
                customerLink(o), o.getOrderNumber());
    }

    /** Pesapal reports a payment whose amount or currency differs from the order. The order is NOT marked paid. */
    public void paymentMismatch(CustomerOrder o, String reference) {
        String n = o.getOrderNumber();
        notifications.send(o.getCustomerEmail(), PAYMENT_REVIEW, "Payment needs checking",
                "We received a payment for order " + n + ", but it doesn't match the order amount. Our team is reviewing it and will contact you.",
                customerLink(o), n);
        notifications.sendToOwners(PAYMENT_ATTENTION, "Payment mismatch: " + n,
                "Pesapal reported a payment (ref " + reference + ") whose amount or currency differs from the order. The order was NOT marked paid. Check it in Pesapal.",
                ORDERS, n);
    }

    /** A second payment arrived for an order that was already paid. */
    public void duplicatePayment(CustomerOrder o, String reference) {
        String n = o.getOrderNumber();
        notifications.send(o.getCustomerEmail(), PAYMENT_REVIEW, "We received more than one payment",
                "Order " + n + " was paid more than once. Our team will review it and contact you.",
                customerLink(o), n);
        notifications.sendToOwners(PAYMENT_ATTENTION, "Duplicate payment: " + n,
                "A second payment (ref " + reference + ") arrived for an order that was already paid. A refund may be needed.",
                ORDERS, n);
    }

    // ------------------------------------------------------------------ order lifecycle

    /** An unpaid order was cancelled, by the shop or because it expired. */
    public void orderCancelled(CustomerOrder o, String actor) {
        boolean expired = actor != null && actor.startsWith("system");
        notifications.send(o.getCustomerEmail(), ORDER_CANCELLED, "Order cancelled",
                expired ? "Order " + o.getOrderNumber() + " wasn't paid in time, so it was cancelled and the items were released."
                        : "Order " + o.getOrderNumber() + " was cancelled by the shop. If you paid for it, please contact us.",
                customerLink(o), o.getOrderNumber());
    }

    /**
     * An order was handed to a delivery person.
     *
     * @param before   how the order stood before this hand-off
     * @param previous who it was assigned to before (null if nobody)
     * @param actor    who did the hand-off; they are not told about their own action
     */
    public void dispatched(CustomerOrder o, String deliveryPerson, FulfilmentStatus before, String previous, String actor) {
        String n = o.getOrderNumber();
        boolean wasOut = before == FulfilmentStatus.OUT_FOR_DELIVERY;
        boolean samePerson = previous != null && previous.equalsIgnoreCase(deliveryPerson);
        if (wasOut && samePerson) return;                                   // nothing changed

        if (!wasOut) {                                                       // first dispatch, or another attempt after a failure
            boolean again = before == FulfilmentStatus.DELIVERY_FAILED;
            notifications.send(o.getCustomerEmail(), ORDER_DISPATCHED, again ? "Out for delivery again" : "Out for delivery",
                    "Order " + n + " is on its way to " + o.getDeliveryTown() + ". Please keep your phone nearby: our delivery person will call you.",
                    customerLink(o), n);
        }
        if (!deliveryPerson.equalsIgnoreCase(actor)) {
            notifications.send(deliveryPerson, DELIVERY_ASSIGNED, "New delivery assigned",
                    n + " for " + o.getCustomerName() + " in " + o.getDeliveryTown() + ", " + o.getDeliveryCounty() + " (" + shop.money(o.getTotal()) + ").",
                    "deliveries", n);
        }
        if (wasOut && previous != null && !previous.equalsIgnoreCase(actor)) {
            notifications.send(previous, DELIVERY_UNASSIGNED, "Delivery reassigned",
                    n + " was moved to another delivery person. You no longer need to deliver it.", "deliveries", n);
        }
    }

    /** The delivery was recorded as successful. */
    public void delivered(CustomerOrder o, String actor) {
        String n = o.getOrderNumber();
        String note = o.getDeliveryNote();
        notifications.send(o.getCustomerEmail(), ORDER_DELIVERED, "Order delivered",
                "Order " + n + " was delivered." + (note == null ? "" : " Received by: " + note + ".") + " Thank you for shopping with us!",
                customerLink(o), n);
        notifications.sendToOrderManagers(ORDER_DELIVERED, "Order delivered",
                n + " was delivered by " + shortName(actor) + (note == null ? "." : " (" + note + ")."),
                ORDERS, n, actor);
    }

    /** The delivery was recorded as failed. */
    public void deliveryFailed(CustomerOrder o, String actor, String reason) {
        String n = o.getOrderNumber();
        String why = reason == null || reason.isBlank() ? "no reason given" : reason;
        notifications.send(o.getCustomerEmail(), DELIVERY_FAILED, "We couldn't deliver your order",
                "Delivery of order " + n + " wasn't successful (" + why + "). We'll contact you to arrange another attempt.",
                customerLink(o), n);
        notifications.sendToOrderManagers(DELIVERY_FAILED, "Delivery failed: " + n,
                shortName(actor) + " couldn't deliver " + n + ": " + why + ". Send it out again or refund it.",
                DELIVERY_FAILED_LINK, n, actor);
    }

    /** A refund was recorded (after the money went back to the customer). */
    public void refunded(CustomerOrder o, long amount) {
        notifications.send(o.getCustomerEmail(), ORDER_REFUNDED, "Refund recorded",
                "We've refunded " + shop.money(amount) + " for order " + o.getOrderNumber() + ". It may take a little while to show in your account.",
                customerLink(o), o.getOrderNumber());
    }

    // ------------------------------------------------------------------ helpers

    private static String customerLink(CustomerOrder o) { return "order/" + o.getOrderNumber(); }

    private static String shortName(String email) {
        if (email == null) return "someone";
        int at = email.indexOf('@');
        return at > 0 ? email.substring(0, at) : email;
    }
}
