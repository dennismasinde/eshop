package io.maddennis.ui;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.router.BeforeEnterObserver;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import io.maddennis.ShopConfig;
import io.maddennis.auth.AuthService;
import io.maddennis.auth.ShopUser;
import io.maddennis.cart.CartService;
import io.maddennis.catalog.Product;
import io.maddennis.library.LibraryService;
import java.util.List;

@Route(value = "saved", layout = MainLayout.class)
@PageTitle("Saved")
public class SavedView extends Div implements BeforeEnterObserver {

    private final AuthService auth;
    private final LibraryService library;
    private final ShopConfig shop;
    private final CartService cart;
    private final Div body = new Div();
    private String sub;

    public SavedView(AuthService auth, LibraryService library, ShopConfig shop, CartService cart) {
        this.auth = auth;
        this.library = library;
        this.shop = shop;
        this.cart = cart;
        addClassName("page");
    }

    @Override
    public void beforeEnter(BeforeEnterEvent event) {
        var user = auth.currentUser();
        if (user.isEmpty()) { event.rerouteTo(SignInView.class); return; }
        sub = user.map(ShopUser::googleSub).get();
        removeAll();
        add(PageHeading.of("YOUR ACCOUNT", "Saved", "Products you've hearted, kept for later."), body);
        render();
    }

    private void render() {
        body.removeAll();
        List<Product> list = library.saved(sub);
        if (list.isEmpty()) {
            Button browse = new Button("Browse products", e -> UI.getCurrent().navigate(ShopView.class));
            browse.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
            Div empty = new Div(new Paragraph("Nothing saved yet. Tap the heart on a product to keep it here."), browse);
            empty.addClassName("empty-state");
            body.add(empty);
            return;
        }
        Div grid = new Div();
        grid.addClassName("product-grid");
        for (Product p : list) grid.add(new ProductCard(p, shop, cart, library, sub, true, this::render));
        body.add(grid);
    }
}
