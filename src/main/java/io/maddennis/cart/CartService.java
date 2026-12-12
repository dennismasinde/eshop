package io.maddennis.cart;

import com.vaadin.flow.shared.Registration;
import com.vaadin.flow.spring.annotation.VaadinSessionScope;
import io.maddennis.auth.AuthService;
import io.maddennis.auth.ShopUser;
import org.springframework.stereotype.Component;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.IntConsumer;

/**
 * The shopper's cart. It only remembers product ids and quantities; prices are always looked up
 * from the database by {@link PricingService}.
 *
 * Signed-out shoppers have a cart in this browser session. Once signed in, the cart lives in the
 * database under the customer's Google id, so every device shows the same cart. A cart built
 * before signing in is merged into the saved one at the first cart action after sign-in.
 */
@Component
@VaadinSessionScope
public class CartService implements Serializable {

    public static final int MAX_PER_LINE = 10;

    private final AuthService auth;
    private final CartStore store;

    /** Guest cart (only used while nobody is signed in). */
    private final Map<Long, Integer> quantities = new LinkedHashMap<>();
    private String mergedFor;
    private transient List<IntConsumer> listeners;

    public CartService(AuthService auth, CartStore store) {
        this.auth = auth;
        this.store = store;
    }

    public synchronized void add(long productId, int qty, int maxAvailable) {
        int limit = Math.max(0, Math.min(MAX_PER_LINE, maxAvailable));
        String sub = signedInSub();
        if (sub != null) {
            store.add(sub, productId, Math.max(1, qty), limit);
        } else {
            int next = Math.min(limit, quantities.getOrDefault(productId, 0) + Math.max(1, qty));
            if (next <= 0) return;
            quantities.put(productId, next);
        }
        fire();
    }

    public synchronized void setQuantity(long productId, int qty, int maxAvailable) {
        int limit = Math.max(0, Math.min(MAX_PER_LINE, maxAvailable));
        String sub = signedInSub();
        if (sub != null) {
            store.setQuantity(sub, productId, qty, limit);
        } else {
            if (!quantities.containsKey(productId)) return;
            if (qty <= 0 || limit == 0) quantities.remove(productId);
            else quantities.put(productId, Math.min(qty, limit));
        }
        fire();
    }

    public synchronized void remove(long productId) {
        String sub = signedInSub();
        if (sub != null) store.remove(sub, productId);
        else if (quantities.remove(productId) == null) return;
        fire();
    }

    public synchronized void clear() {
        String sub = signedInSub();
        if (sub != null) store.clear(sub);
        else if (quantities.isEmpty()) return;
        else quantities.clear();
        fire();
    }

    public synchronized List<CartLine> lines() {
        List<CartLine> out = new ArrayList<>();
        current().forEach((id, q) -> out.add(new CartLine(id, q)));
        return out;
    }

    public synchronized int itemCount() {
        return current().values().stream().mapToInt(Integer::intValue).sum();
    }

    /** Called (possibly from another UI's thread) whenever the item count changes. */
    public synchronized Registration addCountListener(IntConsumer listener) {
        if (listeners == null) listeners = new ArrayList<>();
        listeners.add(listener);
        return () -> { synchronized (CartService.this) { if (listeners != null) listeners.remove(listener); } };
    }

    /** The cart's current contents: the saved cart when signed in (always fresh from the database), else the guest cart. */
    private Map<Long, Integer> current() {
        String sub = signedInSub();
        return sub != null ? store.load(sub) : quantities;
    }

    /** The signed-in customer's id, after folding any guest cart into their saved cart. Null when signed out. */
    private String signedInSub() {
        Optional<ShopUser> user = auth.currentUser();
        if (user.isEmpty()) return null;
        String sub = user.get().googleSub();
        if (!sub.equals(mergedFor)) {
            if (!quantities.isEmpty()) store.merge(sub, quantities, MAX_PER_LINE);
            quantities.clear();
            mergedFor = sub;
        }
        return sub;
    }

    private void fire() {
        if (listeners == null) return;
        int count = itemCount();
        for (IntConsumer l : new ArrayList<>(listeners)) l.accept(count);
    }
}
