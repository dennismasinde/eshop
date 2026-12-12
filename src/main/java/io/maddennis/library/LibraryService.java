package io.maddennis.library;

import io.maddennis.catalog.Product;
import io.maddennis.catalog.ProductRepository;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** A customer's saved products and recently viewed history. Only signed-in customers have either. */
@Service
public class LibraryService {

    /** Oldest history entries beyond this are dropped. */
    static final int HISTORY_LIMIT = 30;

    private final SavedProductRepository saved;
    private final ViewedProductRepository viewed;
    private final ProductRepository products;

    public LibraryService(SavedProductRepository saved, ViewedProductRepository viewed, ProductRepository products) {
        this.saved = saved;
        this.viewed = viewed;
        this.products = products;
    }

    @Transactional(readOnly = true)
    public Set<Long> savedIds(String sub) {
        Set<Long> ids = new HashSet<>();
        saved.findByCustomerSubOrderByIdDesc(sub).forEach(s -> ids.add(s.getProductId()));
        return ids;
    }

    /** Saves the product if it isn't saved, otherwise removes it. Returns true when it is saved afterwards. */
    @Transactional
    public boolean toggleSaved(String sub, long productId) {
        if (saved.existsByCustomerSubAndProductId(sub, productId)) {
            saved.deleteByCustomerSubAndProductId(sub, productId);
            return false;
        }
        saved.save(new SavedProduct(sub, productId));
        return true;
    }

    /** Saved products, newest first. Products that were unpublished or deleted are left out. */
    @Transactional(readOnly = true)
    public List<Product> saved(String sub) {
        return activeInOrder(saved.findByCustomerSubOrderByIdDesc(sub).stream().map(SavedProduct::getProductId).toList());
    }

    @Transactional
    public void recordView(String sub, long productId) {
        ViewedProduct existing = viewed.findByCustomerSubAndProductId(sub, productId).orElse(null);
        if (existing != null) existing.touch();
        else viewed.save(new ViewedProduct(sub, productId));
        List<ViewedProduct> all = viewed.findByCustomerSubOrderByViewedAtDesc(sub);
        if (all.size() > HISTORY_LIMIT) viewed.deleteAll(all.subList(HISTORY_LIMIT, all.size()));
    }

    /** Recently viewed products, most recent first. */
    @Transactional(readOnly = true)
    public List<Product> history(String sub) {
        return activeInOrder(viewed.findByCustomerSubOrderByViewedAtDesc(sub).stream().map(ViewedProduct::getProductId).toList());
    }

    @Transactional
    public void clearHistory(String sub) { viewed.deleteByCustomerSub(sub); }

    private List<Product> activeInOrder(List<Long> ids) {
        Map<Long, Product> byId = new HashMap<>();
        for (Product p : products.findAllById(ids)) if (p.isActive()) byId.put(p.getId(), p);
        List<Product> out = new ArrayList<>();
        for (Long id : ids) { Product p = byId.get(id); if (p != null) out.add(p); }
        return out;
    }
}
