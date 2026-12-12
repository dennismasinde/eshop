package io.maddennis.sales;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** A walk-in sale rung up at the till and paid on the spot. */
@Entity
@Table(name = "pos_sales", indexes = @Index(columnList = "created_at"))
public class PosSale {

    public enum Status { COMPLETED, VOIDED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, updatable = false, length = 24)
    private String receiptNumber;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 16)
    private PaymentMethod paymentMethod;
    /** M-Pesa confirmation code or card slip number. */
    @Column(length = 64, updatable = false)
    private String paymentReference;

    @Column(nullable = false, updatable = false)
    private long subtotal;
    @Column(nullable = false, updatable = false)
    private long discount;
    @Column(nullable = false, updatable = false)
    private long total;
    @Column(nullable = false, updatable = false, length = 8)
    private String currency;

    @Column(length = 120, updatable = false)
    private String customerName;
    @Column(length = 16, updatable = false)
    private String customerPhone;

    @Column(nullable = false, updatable = false, length = 320)
    private String soldBy;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Status status = Status.COMPLETED;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    private Instant voidedAt;
    @Column(length = 320)
    private String voidedBy;
    @Column(length = 255)
    private String voidReason;

    @OneToMany(mappedBy = "sale", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<PosSaleItem> items = new ArrayList<>();

    protected PosSale() {}

    PosSale(String receiptNumber, PaymentMethod method, String paymentReference, long subtotal, long discount,
            String currency, String customerName, String customerPhone, String soldBy) {
        this.receiptNumber = receiptNumber;
        this.paymentMethod = method;
        this.paymentReference = paymentReference;
        this.subtotal = subtotal;
        this.discount = discount;
        this.total = subtotal - discount;
        this.currency = currency;
        this.customerName = customerName;
        this.customerPhone = customerPhone;
        this.soldBy = soldBy;
    }

    void addItem(Long productId, String name, long unitPrice, int qty) {
        items.add(new PosSaleItem(this, productId, name, unitPrice, qty));
    }

    void voidSale(String by, String reason) {
        this.status = Status.VOIDED;
        this.voidedAt = Instant.now();
        this.voidedBy = by;
        this.voidReason = reason;
    }

    public Long getId() { return id; }
    public String getReceiptNumber() { return receiptNumber; }
    public PaymentMethod getPaymentMethod() { return paymentMethod; }
    public String getPaymentReference() { return paymentReference; }
    public long getSubtotal() { return subtotal; }
    public long getDiscount() { return discount; }
    public long getTotal() { return total; }
    public String getCurrency() { return currency; }
    public String getCustomerName() { return customerName; }
    public String getCustomerPhone() { return customerPhone; }
    public String getSoldBy() { return soldBy; }
    public Status getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getVoidedAt() { return voidedAt; }
    public String getVoidedBy() { return voidedBy; }
    public String getVoidReason() { return voidReason; }
    public List<PosSaleItem> getItems() { return items; }
}
