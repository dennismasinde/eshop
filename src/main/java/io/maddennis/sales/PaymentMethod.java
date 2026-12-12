package io.maddennis.sales;

public enum PaymentMethod {
    CASH("Cash"), MPESA("M-Pesa"), CARD("Card");

    private final String label;
    PaymentMethod(String label) { this.label = label; }
    public String label() { return label; }
}
