package io.maddennis.sales;

import io.maddennis.ShopConfig;
import io.maddennis.auth.AdminAccount;
import io.maddennis.catalog.Product;
import io.maddennis.catalog.ProductRepository;
import io.maddennis.inventory.InventoryService;
import io.maddennis.inventory.MovementType;
import io.maddennis.order.PhoneNumbers;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * In-shop sales. Authorization is enforced here (not only in the UI), prices come from
 * the database, and stock is taken atomically in the same transaction as the sale, so a
 * sale either fully happens or leaves no trace.
 */
@Service
public class PosService {

    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    public record Line(Long productId, int quantity) {}

    public record Request(List<Line> lines, long discount, PaymentMethod method, String paymentReference,
                          String customerName, String customerPhone) {}

    private final ProductRepository products;
    private final PosSaleRepository sales;
    private final InventoryService inventory;
    private final ShopConfig shop;

    public PosService(ProductRepository products, PosSaleRepository sales, InventoryService inventory, ShopConfig shop) {
        this.products = products;
        this.sales = sales;
        this.inventory = inventory;
        this.shop = shop;
    }

    @Transactional
    public PosSale sell(AdminAccount seller, Request r) {
        if (seller == null || !seller.isEnabled() || !seller.getRole().canSell())
            throw new SecurityException("You are not allowed to make shop sales.");
        if (r.lines() == null || r.lines().isEmpty()) throw new IllegalArgumentException("Add at least one item.");
        if (r.method() == null) throw new IllegalArgumentException("Choose how the customer paid.");

        Map<Long, Integer> qty = new LinkedHashMap<>();
        for (Line l : r.lines()) {
            if (l.productId() == null || l.quantity() <= 0) throw new IllegalArgumentException("Every item needs a quantity of at least 1.");
            qty.merge(l.productId(), l.quantity(), Integer::sum);
        }
        Map<Long, Product> byId = products.findAllById(qty.keySet()).stream()
                .collect(Collectors.toMap(Product::getId, p -> p));

        long subtotal = 0;
        for (var e : qty.entrySet()) {
            Product p = byId.get(e.getKey());
            if (p == null) throw new IllegalArgumentException("A product in this sale no longer exists.");
            subtotal += p.getPrice() * e.getValue();
        }
        if (r.discount() < 0 || r.discount() > subtotal)
            throw new IllegalArgumentException("The discount must be between 0 and the sale subtotal.");

        String reference = blankToNull(r.paymentReference());
        if (r.method() == PaymentMethod.MPESA && reference == null)
            throw new IllegalArgumentException("Enter the M-Pesa confirmation code.");
        String phone = blankToNull(r.customerPhone());
        if (phone != null) phone = PhoneNumbers.normalizeKenyan(phone);

        PosSale sale = new PosSale(newReceiptNumber(), r.method(), reference == null ? null : reference.toUpperCase(),
                subtotal, r.discount(), shop.currency(), blankToNull(r.customerName()), phone, seller.getEmail());
        for (var e : qty.entrySet()) {
            Product p = byId.get(e.getKey());
            sale.addItem(p.getId(), p.getName(), p.getPrice(), e.getValue());
        }
        for (var e : qty.entrySet()) {
            if (!inventory.tryRemove(e.getKey(), e.getValue(), MovementType.SHOP_SALE, sale.getReceiptNumber(), seller.getEmail())) {
                Product p = byId.get(e.getKey());
                throw new IllegalStateException("Not enough stock of " + p.getName() + " to sell " + e.getValue() + ".");
            }
        }
        return sales.save(sale);
    }

    /** Cancels a completed sale and puts the goods back on the shelf. */
    @Transactional
    public PosSale voidSale(AdminAccount actor, String receiptNumber, String reason) {
        if (actor == null || !actor.isEnabled() || !actor.getRole().canVoidSales())
            throw new SecurityException("You are not allowed to void sales.");
        if (reason == null || reason.isBlank()) throw new IllegalArgumentException("Give a reason for voiding the sale.");
        PosSale sale = sales.lockByReceiptNumber(receiptNumber)
                .orElseThrow(() -> new IllegalArgumentException("Receipt not found."));
        if (sale.getStatus() != PosSale.Status.COMPLETED) throw new IllegalStateException("This sale is already voided.");
        sale.voidSale(actor.getEmail(), reason.trim());
        for (PosSaleItem i : sale.getItems()) {
            inventory.add(i.getProductId(), i.getQuantity(), MovementType.SHOP_VOID, receiptNumber, actor.getEmail(), reason.trim());
        }
        return sale;
    }

    @Transactional(readOnly = true)
    public PosSale receipt(String receiptNumber) {
        return sales.findWithItemsByReceiptNumber(receiptNumber)
                .orElseThrow(() -> new IllegalArgumentException("Receipt not found."));
    }

    private static String newReceiptNumber() {
        StringBuilder sb = new StringBuilder("SH-");
        for (int i = 0; i < 8; i++) sb.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        return sb.toString();
    }

    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
