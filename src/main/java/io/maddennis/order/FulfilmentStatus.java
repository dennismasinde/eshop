package io.maddennis.order;

/**
 * Where a PAID online order is on its way to the customer. Kept separate from {@link OrderStatus}
 * (which is about payment) so that existing orders and the payment flow are untouched.
 * A missing value on an old row means {@link #NOT_DISPATCHED}.
 */
public enum FulfilmentStatus {
    NOT_DISPATCHED("Not dispatched"),
    OUT_FOR_DELIVERY("Out for delivery"),
    DELIVERED("Delivered"),
    DELIVERY_FAILED("Delivery failed");

    private final String label;
    FulfilmentStatus(String label) { this.label = label; }
    public String label() { return label; }
}
