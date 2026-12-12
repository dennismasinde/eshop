package io.maddennis.ui;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Image;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.router.RouterLink;
import io.maddennis.ShopConfig;
import io.maddennis.cart.CartService;
import io.maddennis.catalog.Product;
import io.maddennis.library.LibraryService;

class ProductCard extends Div {

    ProductCard(Product p, ShopConfig shop, CartService cart) {
        this(p, shop, cart, null, null, false, null);
    }

    /** @param sub the signed-in customer's key, or null for a guest; the heart is shown whenever {@code library} is given */
    ProductCard(Product p, ShopConfig shop, CartService cart, LibraryService library, String sub, boolean saved, Runnable onSaveChange) {
        addClassName("product-card");

        Image img = new Image(p.imageSrc(), p.getName());
        img.addClassName("product-img");
        RouterLink imgLink = new RouterLink();
        imgLink.setRoute(ProductView.class, p.getId());
        imgLink.add(img);

        Span brand = new Span(p.getBrand());
        brand.addClassName("product-brand");
        RouterLink name = new RouterLink();
        name.setRoute(ProductView.class, p.getId());
        name.setText(p.getName());
        name.addClassName("product-name");

        Span price = new Span(shop.money(p.getPrice()));
        price.addClassName("product-price");
        Span stock = stockLabel(p);

        Button add = new Button("Add to cart", VaadinIcon.CART.create());
        add.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        add.setEnabled(p.getStock() > 0);
        add.setWidthFull();
        add.addClickListener(e -> {
            cart.add(p.getId(), 1, p.getStock());
            Notification.show(p.getName() + " added to cart", 2500, Notification.Position.BOTTOM_START);
        });

        Div media = new Div(imgLink);
        media.addClassName("product-media");
        Span chip = new Span(p.getCategory().label());
        chip.addClassName("product-chip");
        media.add(chip);
        if (library != null) media.add(new SaveToggle(library, sub, p.getId(), saved, onSaveChange));

        Div foot = new Div(price, stock);
        foot.addClassName("product-foot");

        add(media, brand, name, foot, add);
    }

    static Span stockLabel(Product p) {
        Span s;
        if (p.getStock() <= 0) { s = new Span("Out of stock"); s.addClassName("stock-out"); }
        else if (p.getStock() <= 5) { s = new Span("Only " + p.getStock() + " left"); s.addClassName("stock-low"); }
        else { s = new Span("In stock"); s.addClassName("stock-ok"); }
        s.addClassName("stock-label");
        return s;
    }
}
