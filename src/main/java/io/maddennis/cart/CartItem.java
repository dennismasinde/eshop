package io.maddennis.cart;

import jakarta.persistence.*;
import java.time.Instant;

/** One saved cart line of a signed-in customer. Shared by every device the customer signs in on. */
@Entity
@Table(name = "cart_items",
        uniqueConstraints = @UniqueConstraint(name = "uk_cart_customer_product", columnNames = {"customer_sub", "product_id"}))
public class CartItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Google "sub" of the customer (same key the orders use). */
    @Column(name = "customer_sub", nullable = false, length = 64)
    private String customerSub;

    @Column(name = "product_id", nullable = false)
    private long productId;

    @Column(nullable = false)
    private int quantity;

    @Column(nullable = false)
    private Instant updatedAt;

    protected CartItem() {}

    public CartItem(String customerSub, long productId, int quantity) {
        this.customerSub = customerSub;
        this.productId = productId;
        this.quantity = quantity;
        this.updatedAt = Instant.now();
    }

    public long getProductId() { return productId; }
    public int getQuantity() { return quantity; }

    public void setQuantity(int quantity) {
        this.quantity = quantity;
        this.updatedAt = Instant.now();
    }
}
