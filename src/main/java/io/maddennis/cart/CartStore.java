package io.maddennis.cart;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.Map;

/** Database storage for signed-in customers' carts. {@link CartService} is the only caller. */
@Service
public class CartStore {

    private final CartItemRepository items;

    public CartStore(CartItemRepository items) { this.items = items; }

    @Transactional(readOnly = true)
    public Map<Long, Integer> load(String sub) {
        Map<Long, Integer> out = new LinkedHashMap<>();
        for (CartItem i : items.findByCustomerSubOrderByIdAsc(sub)) out.put(i.getProductId(), i.getQuantity());
        return out;
    }

    /** Adds {@code delta} to a line, never above {@code limit}. */
    @Transactional
    public void add(String sub, long productId, int delta, int limit) {
        CartItem existing = items.findByCustomerSubAndProductId(sub, productId).orElse(null);
        int next = Math.min(limit, (existing == null ? 0 : existing.getQuantity()) + delta);
        if (next <= 0) return;
        if (existing == null) items.save(new CartItem(sub, productId, next));
        else existing.setQuantity(next);
    }

    /** Sets a line's quantity (capped at {@code limit}); zero/negative or no stock removes it. Unknown lines are ignored. */
    @Transactional
    public void setQuantity(String sub, long productId, int qty, int limit) {
        CartItem existing = items.findByCustomerSubAndProductId(sub, productId).orElse(null);
        if (existing == null) return;
        if (qty <= 0 || limit <= 0) items.delete(existing);
        else existing.setQuantity(Math.min(qty, limit));
    }

    @Transactional
    public void remove(String sub, long productId) { items.deleteByCustomerSubAndProductId(sub, productId); }

    @Transactional
    public void clear(String sub) { items.deleteByCustomerSub(sub); }

    /** Folds a guest cart (built before signing in) into the saved cart. */
    @Transactional
    public void merge(String sub, Map<Long, Integer> guest, int maxPerLine) {
        guest.forEach((productId, qty) -> add(sub, productId, qty, maxPerLine));
    }
}
