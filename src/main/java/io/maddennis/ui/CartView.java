package io.maddennis.ui;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.html.*;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.textfield.IntegerField;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.router.RouterLink;
import io.maddennis.ShopConfig;
import io.maddennis.cart.CartService;
import io.maddennis.cart.PricedCart;
import io.maddennis.cart.PricingService;
import io.maddennis.catalog.Product;

@Route(value = "cart", layout = MainLayout.class)
@PageTitle("Your cart")
public class CartView extends Div {

    private final CartService cart;
    private final PricingService pricing;
    private final ShopConfig shop;

    public CartView(CartService cart, PricingService pricing, ShopConfig shop) {
        this.cart = cart;
        this.pricing = pricing;
        this.shop = shop;
        addClassName("page");
        refresh();
    }

    private void refresh() {
        removeAll();
        PricedCart priced = pricing.price(cart.lines());
        priced.unavailableIds().forEach(cart::remove); // products that were removed from the catalogue

        Div heading = new Div(new Span("YOUR SELECTION"), new H1("Your cart"));
        heading.addClassName("page-heading");
        heading.getComponentAt(0).getElement().getClassList().add("eyebrow");
        heading.getComponentAt(1).getElement().getClassList().add("page-title");
        add(heading);

        if (priced.isEmpty()) {
            Button shopBtn = new Button("Browse products", e -> UI.getCurrent().navigate(ShopView.class));
            shopBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
            Div empty = new Div(new Paragraph("Your cart is empty."), shopBtn);
            empty.addClassName("empty-state");
            add(empty);
            return;
        }

        Div lines = new Div();
        lines.addClassName("cart-lines");
        for (PricedCart.PricedLine line : priced.lines()) lines.add(row(line));

        Div summary = new Div();
        summary.addClassName("summary-card");
        summary.add(new H3("Order summary"), summaryRow("Subtotal", shop.money(priced.subtotal()), false));
        Paragraph note = new Paragraph("Delivery fee is calculated at checkout from your county.");
        note.addClassName("muted");
        summary.add(note);
        for (String issue : priced.issues()) {
            Paragraph w = new Paragraph(issue);
            w.addClassName("notice-warning");
            summary.add(w);
        }
        Button checkout = new Button("Checkout", VaadinIcon.ARROW_RIGHT.create());
        checkout.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        checkout.setWidthFull();
        checkout.setEnabled(!priced.hasIssues());
        checkout.addClickListener(e -> UI.getCurrent().navigate(CheckoutView.class));
        summary.add(checkout);

        Div layout = new Div(lines, summary);
        layout.addClassName("two-col");
        add(layout);
    }

    private Div row(PricedCart.PricedLine line) {
        Product p = line.product();
        Image img = new Image(p.imageSrc(), p.getName());
        img.addClassName("cart-thumb");

        RouterLink name = new RouterLink();
        name.setRoute(ProductView.class, p.getId());
        name.setText(p.getName());
        name.addClassName("product-name");
        Span unit = new Span(shop.money(p.getPrice()) + " each");
        unit.addClassName("muted");
        Div info = new Div(name, unit);
        info.addClassName("cart-info");

        IntegerField qty = new IntegerField();
        qty.setStepButtonsVisible(true);
        qty.setMin(1);
        qty.setMax(Math.max(1, Math.min(CartService.MAX_PER_LINE, p.getStock())));
        qty.setValue(line.quantity());
        qty.setWidth("8em");
        qty.setAriaLabel("Quantity of " + p.getName());
        qty.addValueChangeListener(e -> {
            if (!e.isFromClient()) return;
            Integer v = e.getValue();
            cart.setQuantity(p.getId(), v == null ? 1 : v, p.getStock());
            refresh();
        });

        Span total = new Span(shop.money(line.lineTotal()));
        total.addClassName("line-total");

        Button remove = new Button(VaadinIcon.TRASH.create());
        remove.addThemeVariants(ButtonVariant.LUMO_TERTIARY);
        remove.setAriaLabel("Remove " + p.getName());
        remove.addClickListener(e -> { cart.remove(p.getId()); refresh(); });

        Div row = new Div(img, info, qty, total, remove);
        row.addClassName("cart-row");
        return row;
    }

    static Div summaryRow(String label, String value, boolean strong) {
        Div r = new Div(new Span(label), new Span(value));
        r.addClassName("summary-row");
        if (strong) r.addClassName("summary-total");
        return r;
    }
}
