package io.maddennis.cart;

import io.maddennis.catalog.Product;

import java.util.List;

public record PricedCart(List<PricedLine> lines, long subtotal, List<String> issues, List<Long> unavailableIds) {

    public record PricedLine(Product product, int quantity) {
        public long lineTotal() { return product.getPrice() * quantity; }
    }

    public boolean isEmpty() { return lines.isEmpty(); }
    public boolean hasIssues() { return !issues.isEmpty(); }
}
