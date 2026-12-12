package io.maddennis.ui;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.html.*;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.IntegerField;
import com.vaadin.flow.router.BeforeEvent;
import com.vaadin.flow.router.HasUrlParameter;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.router.RouterLink;
import io.maddennis.ShopConfig;
import io.maddennis.auth.AuthService;
import io.maddennis.auth.ShopUser;
import io.maddennis.cart.CartService;
import io.maddennis.catalog.Product;
import io.maddennis.catalog.ProductService;
import io.maddennis.library.LibraryService;

@Route(value = "product", layout = MainLayout.class)
@PageTitle("Product")
public class ProductView extends Div implements HasUrlParameter<Long> {

    private final AuthService auth;
    private final LibraryService library;
    private final ProductService products;
    private final CartService cart;
    private final ShopConfig shop;

    public ProductView(ProductService products, CartService cart, ShopConfig shop, AuthService auth, LibraryService library) {
        this.auth = auth;
        this.library = library;
        this.products = products;
        this.cart = cart;
        this.shop = shop;
        addClassName("page");
    }

    @Override
    public void setParameter(BeforeEvent event, Long id) {
        removeAll();
        Product p = id == null ? null : products.find(id).orElse(null);
        if (p == null) {
            Div empty = new Div(new H2("Product not found"), new RouterLink("Back to the shop", ShopView.class));
            empty.addClassName("empty-state");
            add(empty);
            return;
        }
        UI.getCurrent().getPage().setTitle(p.getName());
        String sub = auth.currentUser().map(ShopUser::googleSub).orElse(null);
        if (sub != null) library.recordView(sub, p.getId());

        RouterLink back = new RouterLink("← All products", ShopView.class);
        back.addClassName("back-link");

        Image img = new Image(p.imageSrc(), p.getName());
        img.addClassName("detail-img");
        VerticalLayout gallery = new VerticalLayout(img);
        gallery.setPadding(false); gallery.setSpacing(true);
        if (p.imageUrls().size() > 1) {
            HorizontalLayout thumbs = new HorizontalLayout(); thumbs.addClassName("product-thumbnails");
            for (String url : p.imageUrls()) {
                Image thumb = new Image(url, p.getName()); thumb.setWidth("68px"); thumb.setHeight("58px");
                thumb.getStyle().set("object-fit", "cover").set("border-radius", "9px").set("cursor", "pointer");
                thumb.addClickListener(e -> img.setSrc(url)); thumbs.add(thumb);
            }
            gallery.add(thumbs);
        }

        Span brand = new Span(p.getBrand());
        brand.addClassName("product-brand");
        H1 name = new H1(p.getName());
        name.addClassName("detail-name");
        Span price = new Span(shop.money(p.getPrice()));
        price.addClassName("detail-price");
        Paragraph desc = new Paragraph(p.getDescription() == null ? "" : p.getDescription());

        SaveToggle heart = new SaveToggle(library, sub, p.getId(), sub != null && library.savedIds(sub).contains(p.getId()), null);
        Div nameRow = new Div(name, heart);
        nameRow.addClassName("detail-name-row");
        Div info = new Div(brand, nameRow, price, ProductCard.stockLabel(p), desc);
        info.addClassName("detail-info");

        if (p.getSpecs() != null && !p.getSpecs().isBlank()) {
            Div specs = new Div();
            specs.addClassName("spec-list");
            for (String line : p.getSpecs().split("\n")) {
                int i = line.indexOf(':');
                Div row = new Div();
                row.addClassName("spec-row");
                row.add(new Span(i > 0 ? line.substring(0, i).trim() : line.trim()),
                        new Span(i > 0 ? line.substring(i + 1).trim() : ""));
                specs.add(row);
            }
            info.add(new H3("Specifications"), specs);
        }

        if (p.getStock() > 0) {
            IntegerField qty = new IntegerField();
            qty.setStepButtonsVisible(true);
            qty.setMin(1);
            qty.setMax(Math.min(CartService.MAX_PER_LINE, p.getStock()));
            qty.setValue(1);
            qty.setWidth("8em");
            qty.setAriaLabel("Quantity");
            Button add = new Button("Add to cart", VaadinIcon.CART.create());
            add.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
            add.addClickListener(e -> {
                cart.add(p.getId(), quantity(qty), p.getStock());
                Notification.show(p.getName() + " added to cart", 2500, Notification.Position.BOTTOM_START);
            });
            Button buy = new Button("Buy now");
            buy.addClickListener(e -> {
                cart.add(p.getId(), quantity(qty), p.getStock());
                UI.getCurrent().navigate(CartView.class);
            });
            Div buyRow = new Div(qty, add, buy);
            buyRow.addClassName("buy-row");
            info.addComponentAtIndex(5, buyRow);
        }

        Div layout = new Div(gallery, info);
        layout.addClassName("detail-layout");
        add(back, layout);
    }

    private static int quantity(IntegerField f) {
        Integer v = f.getValue();
        return v == null || v < 1 ? 1 : v;
    }
}
