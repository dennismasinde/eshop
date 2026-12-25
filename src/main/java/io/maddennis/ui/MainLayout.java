package io.maddennis.ui;

import io.maddennis.TenantTheme;
import com.vaadin.flow.component.AttachEvent;
import com.vaadin.flow.component.DetachEvent;
import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.HasElement;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.avatar.Avatar;
import com.vaadin.flow.component.contextmenu.ContextMenu;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.Icon;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.router.AfterNavigationEvent;
import com.vaadin.flow.router.AfterNavigationObserver;
import com.vaadin.flow.router.HighlightConditions;
import com.vaadin.flow.router.RouterLayout;
import com.vaadin.flow.router.RouterLink;
import com.vaadin.flow.shared.Registration;
import com.vaadin.flow.spring.annotation.SpringComponent;
import com.vaadin.flow.spring.annotation.UIScope;
import io.maddennis.ShopConfig;
import io.maddennis.auth.AdminRole;
import io.maddennis.auth.AuthService;
import io.maddennis.auth.ShopUser;
import io.maddennis.cart.CartService;
import io.maddennis.notify.NotificationService;
import io.maddennis.notify.WebPushService;
import org.springframework.beans.factory.annotation.Value;

import java.util.Optional;

/** Header (brand, cart, account), content slot and footer for every page. */
@SpringComponent
@UIScope
public class MainLayout extends Div implements RouterLayout, AfterNavigationObserver {

    // Mobile bottom bar: same structure as the administration one (tabs, centre "+", tray with the rest).
    private final Div bottomNav = new Div();
    private final Div bottomBackdrop = new Div();
    private final Div headerLinks = new Div();   // client navigation in the header
    private final Div staffLinks = new Div();    // staff navigation in the header (administration, till, deliveries)
    private RouterLink cartLinkRef;
    private final Div moreBar = new Div();
    private final Div fab = new Div();
    private boolean moreOpen;

    private final Div main = new Div();
    private final Span cartCount = new Span("0");
    private final CartService cart;
    private final String googleClientId;
    private final boolean signedIn;
    private Registration cartRegistration;

    public MainLayout(AuthService auth, CartService cart, ShopConfig shop, NotificationService notifications, WebPushService push,
                      TenantTheme theme, @Value("${google.client-id:}") String googleClientId) {
        this.cart = cart;
        this.googleClientId = googleClientId;
        addClassName("shop-root");

        Div header = new Div();
        header.addClassName("shop-header");
        Div inner = new Div();
        inner.addClassName("shop-header-inner");

        Div brandWrap = new Div();
        brandWrap.addClassName("brand-wrap");
        RouterLink brand = new RouterLink(shop.name(), ShopView.class);
        brand.addClassName("shop-brand");
        Span brandCaption = new Span(theme.tagline());
        brandCaption.addClassName("brand-caption");
        brandWrap.add(brand, brandCaption);
        Div links = headerLinks;
        links.addClassName("header-links");
        links.add(headerLink("Shop", ShopView.class));

        RouterLink cartLink = new RouterLink("", CartView.class);
        cartLink.addClassName("cart-link");
        this.cartLinkRef = cartLink;
        cartLink.getElement().setAttribute("aria-label", "Shopping cart");
        cartCount.addClassName("cart-count");
        cartLink.add(VaadinIcon.CART.create(), cartCount);

        Div actions = new Div();
        actions.addClassName("shop-actions");
        actions.add(cartLink);

        Optional<ShopUser> user = auth.currentUser();
        this.signedIn = user.isPresent();
        if (user.isPresent()) {
            ShopUser u = user.get();
            actions.addComponentAtIndex(0, new NotificationBell(notifications, push, u.email()));   // bell, cart, account
            links.add(headerLink("Orders", OrdersView.class), headerLink("History", HistoryView.class), headerLink("Saved", SavedView.class));
            Div trigger = new Div();
            trigger.addClassName("user-trigger");
            Avatar avatar = new Avatar(u.displayName(), u.picture());
            Span name = new Span(u.displayName());
            name.addClassName("user-name");
            Icon chevron = VaadinIcon.CHEVRON_DOWN_SMALL.create();
            trigger.add(avatar, name, chevron);
            ContextMenu menu = new ContextMenu(trigger);
            menu.setOpenOnClick(true);
            menu.addItem("My orders", e -> UI.getCurrent().navigate(OrdersView.class));
            menu.addItem("Notifications", e -> UI.getCurrent().navigate(NotificationsView.class));
            Optional<AdminRole> role = auth.currentRole();
            if (role.isPresent()) {
                menu.addItem("Back to shop", e -> UI.getCurrent().navigate(ShopView.class));   // the header link is hidden on phones
                RouterLink back = headerLink("← Back to shop", ShopView.class, false);
                back.addClassName("back-link");
                staffLinks.add(back);
                // The work areas this role may use, as one segmented switcher (the open one is highlighted).
                Div switcher = new Div();
                switcher.addClassName("staff-switcher");
                if (role.get().usesAdminWorkspace()) switcher.add(headerLink("Administration", AdminView.class, true));
                if (role.get().canSell()) switcher.add(headerLink("Point of sale", PosView.class, true));
                if (role.get().canDeliver()) switcher.add(headerLink("Deliveries", DeliveriesView.class, true));
                if (switcher.getChildren().findAny().isPresent()) staffLinks.add(switcher);
            }
            if (role.map(AdminRole::canSell).orElse(false)) menu.addItem("Point of sale", e -> UI.getCurrent().navigate(PosView.class));
            if (role.map(AdminRole::canDeliver).orElse(false)) menu.addItem("My deliveries", e -> UI.getCurrent().navigate(DeliveriesView.class));
            if (role.map(AdminRole::usesAdminWorkspace).orElse(false)) menu.addItem("Administration", e -> UI.getCurrent().navigate(AdminView.class));
            menu.addItem("Sign out", e -> auth.logout());
            actions.add(trigger);
        } else {
            RouterLink signIn = new RouterLink("Sign in", SignInView.class);
            signIn.addClassName("sign-in-link");
            actions.add(signIn);
        }

        staffLinks.addClassNames("header-links", "header-staff-links");
        staffLinks.setVisible(false);
        inner.add(brandWrap, links, staffLinks, actions);
        header.add(inner);

        main.addClassName("shop-main");
        Div footer = new Div(new Span("© " + java.time.Year.now() + " " + shop.name() + ". Secure payments by Pesapal (M-Pesa & cards)."));
        footer.addClassName("shop-footer");

        buildBottomNav(auth);
        add(header, main, footer, bottomBackdrop, bottomNav);
    }

    /** Home, History, a centre "+", Saved and Orders. The "+" opens a tray with notifications and sign out. Staff reach admin, till and deliveries from the avatar menu. */
    private void buildBottomNav(AuthService auth) {
        Div bar = new Div();
        bar.addClassName("bottom-bar");
        RouterLink home = navLink("Home", VaadinIcon.HOME, ShopView.class);
        home.getElement().addEventListener("click", e -> UI.getCurrent().getPage().executeJs("window.scrollTo({top:0,behavior:'smooth'})"));
        bar.add(home, navLink("History", VaadinIcon.CLOCK, HistoryView.class));

        fab.addClassName("bottom-fab");
        fab.add(VaadinIcon.PLUS.create());
        fab.getElement().setAttribute("aria-label", "More");
        fab.getElement().setAttribute("aria-expanded", "false");
        makeButton(fab, () -> setMoreOpen(!moreOpen));
        bar.add(fab, navLink("Saved", VaadinIcon.HEART, SavedView.class), navLink("Orders", VaadinIcon.CLIPBOARD_TEXT, OrdersView.class));

        moreBar.addClassName("bottom-more");
        if (signedIn) {
            moreItem("Notifications", VaadinIcon.BELL, () -> UI.getCurrent().navigate(NotificationsView.class));
            moreItem("Sign out", VaadinIcon.SIGN_OUT, auth::logout);
        } else {
            moreItem("Sign in", VaadinIcon.USER, () -> UI.getCurrent().navigate(SignInView.class));
        }

        bottomNav.addClassName("bottom-nav");
        bottomNav.getElement().setAttribute("role", "navigation");
        bottomNav.getElement().setAttribute("aria-label", "Main");
        bottomNav.add(moreBar, bar);
        bottomBackdrop.addClassName("bottom-backdrop");
        bottomBackdrop.addClickListener(e -> setMoreOpen(false));
    }

    private void moreItem(String label, VaadinIcon icon, Runnable action) {
        Div item = new Div(icon.create(), new Span(label));
        item.addClassName("more-item");
        makeButton(item, () -> { setMoreOpen(false); action.run(); });
        moreBar.add(item);
    }

    /** Click and Enter/Space both run the action; the element is announced as a button. */
    private static void makeButton(Div d, Runnable action) {
        d.getElement().setAttribute("role", "button");
        d.getElement().setAttribute("tabindex", "0");
        d.addClickListener(e -> action.run());
        d.getElement().addEventListener("keydown", e -> action.run())
                .setFilter("event.key === 'Enter' || event.key === ' '");
    }

    private void setMoreOpen(boolean open) {
        moreOpen = open;
        bottomNav.setClassName("open", open);
        bottomBackdrop.setClassName("open", open);
        fab.getElement().setAttribute("aria-expanded", String.valueOf(open));
    }

    /**
     * Client pages and staff pages (administration, till, deliveries) never share navigation: staff pages drop the
     * client links, the cart and the client bottom bar. Administration brings its own bottom bar on phones; the till
     * and deliveries have none, so there the staff links stay reachable under the header.
     */
    @Override
    public void afterNavigation(AfterNavigationEvent event) {
        String path = event.getLocation().getPath();
        boolean staff = path.startsWith("admin") || path.startsWith("pos") || path.startsWith("deliveries");
        boolean ownBar = path.startsWith("admin");
        bottomNav.setVisible(!staff);
        bottomBackdrop.setVisible(!staff);
        headerLinks.setVisible(!staff);
        staffLinks.setVisible(staff && staffLinks.getChildren().findAny().isPresent());
        cartLinkRef.setVisible(!staff);
        setClassName("staff-area", staff);
        setClassName("staff-nobar", staff && !ownBar);
        setMoreOpen(false);
        fab.setClassName("has-active", path.equals("notifications"));   // the open page is behind the "+"
    }

    private static RouterLink headerLink(String label, Class<? extends Component> view) {
        return headerLink(label, view, true);
    }

    private static RouterLink headerLink(String label, Class<? extends Component> view, boolean highlight) {
        RouterLink link = new RouterLink(label, view);
        link.addClassName("header-nav-link");
        if (highlight) link.setHighlightCondition(HighlightConditions.sameLocation());
        return link;
    }

    private static RouterLink navLink(String label, VaadinIcon icon, Class<? extends Component> view) {
        RouterLink link = new RouterLink();
        link.setRoute(view);
        Span text = new Span(label);
        text.addClassName("bottom-label");
        link.addClassName("bottom-item");
        link.add(icon.create(), text);
        link.setHighlightCondition(HighlightConditions.sameLocation());
        return link;
    }

    @Override
    protected void onAttach(AttachEvent event) {
        UI ui = event.getUI();
        updateCount(cart.itemCount());
        cartRegistration = cart.addCountListener(n -> {
            try { ui.access(() -> updateCount(n)); } catch (RuntimeException ignored) { /* UI already closed */ }
        });
        if (!signedIn) GoogleSignIn.install(ui, googleClientId);
    }

    @Override
    protected void onDetach(DetachEvent event) {
        if (cartRegistration != null) { cartRegistration.remove(); cartRegistration = null; }
    }

    private void updateCount(int n) {
        cartCount.setText(String.valueOf(n));
        cartCount.setVisible(n > 0);
    }

    @Override
    public void showRouterLayoutContent(HasElement content) {
        main.getElement().removeAllChildren();
        if (content != null) main.getElement().appendChild(content.getElement());
    }
}
