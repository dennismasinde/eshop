package io.maddennis.library;

import jakarta.persistence.*;
import java.time.Instant;

/** One product a signed-in customer has opened. Re-opening only refreshes {@code viewedAt}. */
@Entity
@Table(name = "viewed_products",
        uniqueConstraints = @UniqueConstraint(name = "uk_viewed_customer_product", columnNames = {"customer_sub", "product_id"}))
public class ViewedProduct {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "customer_sub", nullable = false, length = 64)
    private String customerSub;
    @Column(name = "product_id", nullable = false)
    private long productId;
    @Column(nullable = false)
    private Instant viewedAt;

    protected ViewedProduct() {}
    public ViewedProduct(String customerSub, long productId) {
        this.customerSub = customerSub;
        this.productId = productId;
        this.viewedAt = Instant.now();
    }
    public long getProductId() { return productId; }
    public void touch() { this.viewedAt = Instant.now(); }
}
