package io.maddennis.ui;

import io.maddennis.TenantTheme;
import io.maddennis.auth.AdminRole;
import com.vaadin.flow.server.VaadinSession;
import com.vaadin.flow.router.BeforeEnterObserver;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.component.Text;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H1;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.select.Select;
import com.vaadin.flow.component.tabs.Tab;
import com.vaadin.flow.component.tabs.Tabs;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.data.value.ValueChangeMode;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import io.maddennis.ShopConfig;
import io.maddennis.auth.AuthService;
import io.maddennis.auth.ShopUser;
import io.maddennis.cart.CartService;
import io.maddennis.catalog.Category;
import io.maddennis.catalog.CategoryService;
import io.maddennis.catalog.Product;
import io.maddennis.catalog.ProductService;
import io.maddennis.catalog.ProductService.SortOption;
import io.maddennis.library.LibraryService;

import java.util.List;
import java.util.Set;

@Route(value = "", layout = MainLayout.class)
@PageTitle("Shop phones, laptops & more")
public class ShopView extends Div implements BeforeEnterObserver {

    private final AuthService auth;
    private final LibraryService library;
    private final ProductService products;
    private final CartService cart;
    private final ShopConfig shop;
    private final List<Category> categories;

    private final Tabs tabs = new Tabs();
    private final TextField search = new TextField();
    private final Select<SortOption> sort = new Select<>();
    private final Div grid = new Div();

    /**
     * A delivery person lands on their deliveries the first time they open the shop in a session; after that the shop is
     * open to them like anyone else (a new session, for example after reopening the app, lands them again).
     */
    @Override
    public void beforeEnter(BeforeEnterEvent event) {
        VaadinSession vs = VaadinSession.getCurrent();
        if (vs == null || vs.getAttribute("rider.landed") != null) return;
        auth.currentAdmin().filter(a -> a.getRole() == AdminRole.DELIVERY).ifPresent(a -> {
            vs.setAttribute("rider.landed", Boolean.TRUE);
            event.forwardTo(DeliveriesView.class);
        });
    }

    public ShopView(ProductService products, CartService cart, ShopConfig shop, CategoryService categoryService,
                    AuthService auth, LibraryService library, TenantTheme theme) {
        this.auth = auth;
        this.library = library;
        this.products = products;
        this.cart = cart;
        this.shop = shop;
        this.categories = categoryService.active();
        addClassName("page");

        Div hero = new Div();
        hero.addClassName("shop-hero");
        Div heroCopy = new Div();
        heroCopy.addClassName("shop-hero-copy");
        Span eyebrow = new Span(theme.heroEyebrow());
        eyebrow.addClassName("eyebrow");
        H1 title = new H1();
        title.addClassName("hero-title");
        Span accent = new Span(theme.heroAccent());
        accent.addClassName("hero-accent");
        title.add(new Text(theme.heroTitle() + " "), accent);
        Paragraph sub = new Paragraph(theme.heroSubtitle());
        sub.addClassName("hero-subtitle");
        heroCopy.add(eyebrow, title, sub);
        hero.add(heroCopy);

        tabs.add(new Tab("All"));
        for (Category c : categories) tabs.add(new Tab(c.label()));
        tabs.addSelectedChangeListener(e -> refresh());
        tabs.addClassName("category-tabs");

        search.setPlaceholder("Search phones, laptops, brands…");
        search.setPrefixComponent(VaadinIcon.SEARCH.create());
        search.setClearButtonVisible(true);
        search.setValueChangeMode(ValueChangeMode.LAZY);
        search.setValueChangeTimeout(300);
        search.addValueChangeListener(e -> refresh());
        search.addClassName("search-field");

        sort.setItems(SortOption.values());
        sort.setItemLabelGenerator(SortOption::label);
        sort.setValue(SortOption.NEWEST);
        sort.addValueChangeListener(e -> refresh());
        sort.setAriaLabel("Sort products");

        Div toolbar = new Div(search, sort);
        toolbar.addClassName("toolbar");
        grid.addClassName("product-grid");

        Div bar = new Div(tabs, toolbar);
        bar.addClassName("catalogue-bar");
        add(hero, bar, grid);
        refresh();
    }

    private Category selectedCategory() {
        int i = tabs.getSelectedIndex();
        return i <= 0 || i > categories.size() ? null : categories.get(i - 1);
    }

    private void refresh() {
        grid.removeAll();
        List<Product> found = products.browse(search.getValue(), selectedCategory(), sort.getValue());
        if (found.isEmpty()) {
            Div empty = new Div(new Paragraph("No products match your search. Try another keyword or category."));
            empty.addClassName("empty-state");
            grid.add(empty);
            return;
        }
        String sub = auth.currentUser().map(ShopUser::googleSub).orElse(null);
        Set<Long> saved = sub == null ? Set.of() : library.savedIds(sub);
        for (Product p : found) grid.add(new ProductCard(p, shop, cart, library, sub, saved.contains(p.getId()), null));
    }
}
