package io.maddennis.sales;

import jakarta.persistence.*;

/** Snapshot of what was sold: name and price as they were at the till. */
@Entity
@Table(name = "pos_sale_items")
public class PosSaleItem {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private PosSale sale;

    @Column(nullable = false)
    private Long productId;
    @Column(nullable = false)
    private String productName;
    @Column(nullable = false)
    private long unitPrice;
    @Column(nullable = false)
    private int quantity;

    protected PosSaleItem() {}

    PosSaleItem(PosSale sale, Long productId, String productName, long unitPrice, int quantity) {
        this.sale = sale;
        this.productId = productId;
        this.productName = productName;
        this.unitPrice = unitPrice;
        this.quantity = quantity;
    }

    public Long getProductId() { return productId; }
    public String getProductName() { return productName; }
    public long getUnitPrice() { return unitPrice; }
    public int getQuantity() { return quantity; }
    public long getLineTotal() { return unitPrice * quantity; }
}
