package io.maddennis.notify;

/**
 * What a notification is about. The tone only decides how it is drawn (icon colour); keep every name
 * within 32 characters because the column is a VARCHAR(32).
 */
public enum NotificationType {
    // ---- for the customer
    PAYMENT_RECEIVED(Tone.SUCCESS),
    PAYMENT_FAILED(Tone.ERROR),
    PAYMENT_REVIEW(Tone.WARNING),
    ORDER_CANCELLED(Tone.ERROR),
    ORDER_DISPATCHED(Tone.INFO),
    ORDER_DELIVERED(Tone.SUCCESS),
    DELIVERY_FAILED(Tone.WARNING),
    ORDER_REFUNDED(Tone.INFO),
    // ---- for staff
    NEW_ORDER(Tone.INFO),
    DELIVERY_ASSIGNED(Tone.INFO),
    DELIVERY_UNASSIGNED(Tone.WARNING),
    PAYMENT_ATTENTION(Tone.ERROR);

    public enum Tone { SUCCESS, INFO, WARNING, ERROR }

    private final Tone tone;

    NotificationType(Tone tone) { this.tone = tone; }

    public Tone tone() { return tone; }
}
