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
import java.util.Set;

@Route(value = "history", layout = MainLayout.class)
@PageTitle("History")
public class HistoryView extends Div implements BeforeEnterObserver {

    private final AuthService auth;
    private final LibraryService library;
    private final ShopConfig shop;
    private final CartService cart;
    private final Div body = new Div();
    private String sub;

    public HistoryView(AuthService auth, LibraryService library, ShopConfig shop, CartService cart) {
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

        Div heading = PageHeading.of("YOUR ACCOUNT", "History", "Products you've looked at recently.");
        Button clear = new Button("Clear history", e -> { library.clearHistory(sub); render(); });
        clear.addThemeVariants(ButtonVariant.LUMO_TERTIARY);
        Div row = new Div(heading, clear);
        row.addClassName("page-heading-row");
        add(row, body);
        render();
    }

    private void render() {
        body.removeAll();
        List<Product> list = library.history(sub);
        if (list.isEmpty()) {
            Button browse = new Button("Browse products", e -> UI.getCurrent().navigate(ShopView.class));
            browse.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
            Div empty = new Div(new Paragraph("Products you open will show up here."), browse);
            empty.addClassName("empty-state");
            body.add(empty);
            return;
        }
        Set<Long> saved = library.savedIds(sub);
        Div grid = new Div();
        grid.addClassName("product-grid");
        for (Product p : list) grid.add(new ProductCard(p, shop, cart, library, sub, saved.contains(p.getId()), null));
        body.add(grid);
    }
}
