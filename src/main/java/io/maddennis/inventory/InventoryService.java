package io.maddennis.inventory;

import io.maddennis.catalog.Product;
import io.maddennis.catalog.ProductRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * The only place stock changes. Every change is an atomic database update (so two sales
 * can never both take the last unit) and is written to the stock ledger in the same
 * transaction. Methods join the caller's transaction, so a failed sale rolls back its
 * stock movements too.
 */
@Service
public class InventoryService {

    private final ProductRepository products;
    private final StockMovementRepository movements;

    public InventoryService(ProductRepository products, StockMovementRepository movements) {
        this.products = products;
        this.movements = movements;
    }

    /** Takes stock if enough is on hand. Returns false (changing nothing) when it is not. */
    @Transactional
    public boolean tryRemove(Long productId, int qty, MovementType type, String reference, String actor) {
        requirePositive(qty);
        if (products.removeIfAvailable(productId, qty) == 0) return false;
        record(productId, -qty, type, reference, actor, null);
        return true;
    }

    /** Takes stock even if it goes negative (money already received for goods we no longer have). */
    @Transactional
    public void forceRemove(Long productId, int qty, MovementType type, String reference, String actor) {
        requirePositive(qty);
        if (products.adjustStock(productId, -qty) == 0) throw new IllegalArgumentException("Unknown product " + productId);
        record(productId, -qty, type, reference, actor, null);
    }

    /** Adds stock (receiving goods, releasing a reservation, restocking a voided sale). */
    @Transactional
    public void add(Long productId, int qty, MovementType type, String reference, String actor, String note) {
        requirePositive(qty);
        if (products.adjustStock(productId, qty) == 0) throw new IllegalArgumentException("Unknown product " + productId);
        record(productId, qty, type, reference, actor, note);
    }

    /** Sets the on-hand quantity to a counted value, logging the difference. */
    @Transactional
    public void setOnHand(Long productId, int counted, String actor, String note) {
        if (counted < 0) throw new IllegalArgumentException("Stock cannot be negative.");
        Product p = products.lockById(productId).orElseThrow(() -> new IllegalArgumentException("Unknown product " + productId));
        int delta = counted - p.getStock();
        if (delta == 0) return;
        p.setStock(counted);
        products.saveAndFlush(p);
        movements.save(new StockMovement(productId, p.getName(), MovementType.ADJUSTMENT, delta, counted, null, actor, note));
    }

    @Transactional(readOnly = true)
    public List<StockMovement> recent() { return movements.findTop300ByOrderByCreatedAtDescIdDesc(); }

    private void record(Long productId, int delta, MovementType type, String reference, String actor, String note) {
        Integer balance = products.stockOf(productId);
        String name = products.nameOf(productId);
        movements.save(new StockMovement(productId, name == null ? "#" + productId : name, type, delta,
                balance == null ? 0 : balance, reference, actor, note));
    }

    private static void requirePositive(int qty) {
        if (qty <= 0) throw new IllegalArgumentException("Quantity must be at least 1.");
    }
}
