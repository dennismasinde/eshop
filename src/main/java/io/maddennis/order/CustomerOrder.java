package io.maddennis.order;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "shop_orders", indexes = @Index(columnList = "customer_sub"))
public class CustomerOrder {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, updatable = false, length = 24)
    private String orderNumber;

    @Column(name = "customer_sub", nullable = false, updatable = false, length = 64)
    private String customerSub;
    @Column(nullable = false)
    private String customerEmail;
    @Column(nullable = false)
    private String customerName;

    @Column(nullable = false, length = 16)
    private String contactPhone;
    @Column(nullable = false)
    private String deliveryCounty;
    @Column(nullable = false)
    private String deliveryTown;
    @Column(nullable = false, length = 500)
    private String deliveryAddress;
    @Column(length = 500)
    private String deliveryNotes;

    @Column(nullable = false)
    private long subtotal;
    @Column(nullable = false)
    private long deliveryFee;
    @Column(nullable = false)
    private long total;
    @Column(nullable = false, length = 8)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private OrderStatus status = OrderStatus.PENDING_PAYMENT;

    @Column(nullable = false, updatable = false)
    private Instant createdAt = Instant.now();
    private Instant paidAt;

    // ---- Fulfilment (delivery). Columns added after launch, so all are nullable; null fulfilment = not dispatched.
    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private FulfilmentStatus fulfilment;
    /** Email of the delivery person this order was handed to. */
    @Column(length = 320)
    private String assignedTo;
    private Instant dispatchedAt;
    private Instant deliveredAt;
    /** Last delivery update (delivered or failed) and who recorded it. */
    private Instant deliveryUpdatedAt;
    @Column(length = 320)
    private String deliveryUpdatedBy;
    /** Free text: who received the goods, or why the delivery failed. */
    @Column(length = 255)
    private String deliveryNote;

    // ---- Refund. Recorded by the owner after the money has been returned to the customer.
    private Instant refundedAt;
    private Long refundAmount;
    @Column(length = 255)
    private String refundReason;
    @Column(length = 320)
    private String refundedBy;

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<OrderItem> items = new ArrayList<>();

    protected CustomerOrder() {}

    CustomerOrder(String orderNumber, String customerSub, String customerEmail, String customerName,
                  DeliveryDetails d, String contactPhone, long subtotal, long deliveryFee, String currency) {
        this.orderNumber = orderNumber;
        this.customerSub = customerSub;
        this.customerEmail = customerEmail;
        this.customerName = customerName;
        this.contactPhone = contactPhone;
        this.deliveryCounty = d.county();
        this.deliveryTown = d.town();
        this.deliveryAddress = d.address();
        this.deliveryNotes = d.notes();
        this.subtotal = subtotal;
        this.deliveryFee = deliveryFee;
        this.total = subtotal + deliveryFee;
        this.currency = currency;
    }

    void addItem(Long productId, String name, long unitPrice, int qty) {
        items.add(new OrderItem(this, productId, name, unitPrice, qty));
    }

    public void updateStatus(OrderStatus status) { this.status = status; if (status == OrderStatus.PAID && this.paidAt == null) this.paidAt = Instant.now(); }

    public void markPaid() {
        this.status = OrderStatus.PAID;
        this.paidAt = Instant.now();
    }

    // ------------------------------------------------------------------ fulfilment and refunds
    // Authorization and state rules live in OrderService; these only change the fields.

    public FulfilmentStatus getFulfilment() { return fulfilment == null ? FulfilmentStatus.NOT_DISPATCHED : fulfilment; }

    void dispatchTo(String deliveryPerson) {
        this.fulfilment = FulfilmentStatus.OUT_FOR_DELIVERY;
        this.assignedTo = deliveryPerson;
        this.dispatchedAt = Instant.now();
    }

    void recordDelivered(String actor, String note) {
        this.fulfilment = FulfilmentStatus.DELIVERED;
        this.deliveredAt = Instant.now();
        this.deliveryUpdatedAt = this.deliveredAt;
        this.deliveryUpdatedBy = actor;
        this.deliveryNote = note;
    }

    void recordDeliveryFailed(String actor, String reason) {
        this.fulfilment = FulfilmentStatus.DELIVERY_FAILED;
        this.deliveryUpdatedAt = Instant.now();
        this.deliveryUpdatedBy = actor;
        this.deliveryNote = reason;
    }

    void recordRefund(long amount, String reason, String actor) {
        this.refundedAt = Instant.now();
        this.refundAmount = amount;
        this.refundReason = reason;
        this.refundedBy = actor;
    }

    public boolean isRefunded() { return refundedAt != null; }
    public boolean isFullyRefunded() { return refundedAt != null && refundAmount != null && refundAmount >= total; }
    public long getRefundAmountValue() { return refundAmount == null ? 0 : refundAmount; }

    public String getAssignedTo() { return assignedTo; }
    public Instant getDispatchedAt() { return dispatchedAt; }
    public Instant getDeliveredAt() { return deliveredAt; }
    public Instant getDeliveryUpdatedAt() { return deliveryUpdatedAt; }
    public String getDeliveryUpdatedBy() { return deliveryUpdatedBy; }
    public String getDeliveryNote() { return deliveryNote; }
    public Instant getRefundedAt() { return refundedAt; }
    public String getRefundReason() { return refundReason; }
    public String getRefundedBy() { return refundedBy; }

    public Long getId() { return id; }
    public String getOrderNumber() { return orderNumber; }
    public String getCustomerSub() { return customerSub; }
    public String getCustomerEmail() { return customerEmail; }
    public String getCustomerName() { return customerName; }
    public String getContactPhone() { return contactPhone; }
    public String getDeliveryCounty() { return deliveryCounty; }
    public String getDeliveryTown() { return deliveryTown; }
    public String getDeliveryAddress() { return deliveryAddress; }
    public String getDeliveryNotes() { return deliveryNotes; }
    public long getSubtotal() { return subtotal; }
    public long getDeliveryFee() { return deliveryFee; }
    public long getTotal() { return total; }
    public String getCurrency() { return currency; }
    public OrderStatus getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getPaidAt() { return paidAt; }
    public List<OrderItem> getItems() { return items; }
}
