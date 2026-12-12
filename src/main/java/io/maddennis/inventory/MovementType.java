package io.maddennis.inventory;

public enum MovementType {
    INITIAL("Opening stock"),
    RESTOCK("Stock received"),
    ADJUSTMENT("Stock count correction"),
    ONLINE_RESERVED("Online order placed"),
    ONLINE_RELEASED("Online order cancelled / expired"),
    LATE_PAYMENT("Payment arrived after order was cancelled"),
    SHOP_SALE("Shop sale"),
    SHOP_VOID("Shop sale voided"),
    REFUND_RESTOCK("Refunded goods returned");

    private final String label;
    MovementType(String label) { this.label = label; }
    public String label() { return label; }
}
