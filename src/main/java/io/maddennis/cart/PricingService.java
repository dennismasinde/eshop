package io.maddennis.cart;

import io.maddennis.catalog.Product;
import io.maddennis.catalog.ProductRepository;
import io.maddennis.cart.PricedCart.PricedLine;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/** Turns cart lines into authoritative prices and stock checks from the database. */
@Service
public class PricingService {

    private final ProductRepository products;

    public PricingService(ProductRepository products) { this.products = products; }

    @Transactional(readOnly = true)
    public PricedCart price(List<CartLine> cart) {
        Map<Long, Product> byId = new HashMap<>();
        for (Product p : products.findAllById(cart.stream().map(CartLine::productId).toList())) byId.put(p.getId(), p);

        List<PricedLine> lines = new ArrayList<>();
        List<String> issues = new ArrayList<>();
        List<Long> unavailable = new ArrayList<>();
        long subtotal = 0;
        for (CartLine line : cart) {
            Product p = byId.get(line.productId());
            if (p == null || !p.isActive()) { unavailable.add(line.productId()); continue; }
            if (p.getStock() <= 0) issues.add(p.getName() + " is out of stock.");
            else if (line.quantity() > p.getStock()) issues.add("Only " + p.getStock() + " of " + p.getName() + " left in stock.");
            lines.add(new PricedLine(p, line.quantity()));
            subtotal += p.getPrice() * line.quantity();
        }
        return new PricedCart(lines, subtotal, issues, unavailable);
    }
}
