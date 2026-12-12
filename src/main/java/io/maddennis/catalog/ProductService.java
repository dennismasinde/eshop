package io.maddennis.catalog;

import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

@Service
public class ProductService {

    public enum SortOption {
        NEWEST("Newest", Sort.by(Sort.Direction.DESC, "id")),
        PRICE_LOW("Price: low to high", Sort.by("price")),
        PRICE_HIGH("Price: high to low", Sort.by(Sort.Direction.DESC, "price")),
        NAME("Name A-Z", Sort.by("name"));

        private final String label;
        private final Sort sort;
        SortOption(String label, Sort sort) { this.label = label; this.sort = sort; }
        public String label() { return label; }
        Sort sort() { return sort; }
    }

    private final ProductRepository products;

    public ProductService(ProductRepository products) { this.products = products; }

    @Transactional(readOnly = true)
    public List<Product> browse(String query, Category category, SortOption sort) {
        Sort s = (sort == null ? SortOption.NEWEST : sort).sort();
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT).replace("%", "").replace("_", "");
        if (q.isEmpty()) {
            return category == null ? products.findByActiveTrue(s) : products.findByActiveTrueAndCategory(category, s);
        }
        return category == null ? products.search(q, s) : products.searchInCategory(q, category, s);
    }

    @Transactional(readOnly = true)
    public Optional<Product> find(Long id) {
        return products.findById(id).filter(Product::isActive);
    }
}
