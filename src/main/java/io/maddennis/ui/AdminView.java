package io.maddennis.ui;

import java.util.function.Supplier;
import java.util.function.Consumer;
import java.util.concurrent.atomic.AtomicReference;
import java.nio.charset.StandardCharsets;
import java.io.ByteArrayInputStream;
import com.vaadin.flow.server.StreamResource;
import com.vaadin.flow.component.select.Select;
import com.vaadin.flow.component.html.Anchor;
import com.vaadin.flow.component.AttachEvent;
import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.checkbox.Checkbox;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.datepicker.DatePicker;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H1;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.H3;
import com.vaadin.flow.component.html.Image;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.Icon;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.EmailField;
import com.vaadin.flow.component.textfield.NumberField;
import com.vaadin.flow.component.textfield.TextArea;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.component.upload.Upload;
import com.vaadin.flow.server.streams.UploadHandler;
import com.vaadin.flow.data.value.ValueChangeMode;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.router.BeforeEnterObserver;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import io.maddennis.ShopConfig;
import io.maddennis.auth.AdminAccount;
import io.maddennis.auth.AdminAccessService;
import io.maddennis.auth.AdminAccountRepository;
import io.maddennis.auth.AdminRole;
import io.maddennis.auth.AuthService;
import io.maddennis.catalog.Category;
import io.maddennis.catalog.CategoryService;
import io.maddennis.catalog.Product;
import io.maddennis.catalog.ProductImageStorage;
import io.maddennis.catalog.ProductRepository;
import io.maddennis.inventory.InventoryService;
import io.maddennis.inventory.MovementType;
import io.maddennis.inventory.StockMovement;
import io.maddennis.order.CustomerOrder;
import io.maddennis.order.FulfilmentStatus;
import io.maddennis.order.OrderService;
import io.maddennis.sales.PaymentMethod;
import io.maddennis.sales.PosSale;
import io.maddennis.sales.PosSaleItem;
import io.maddennis.sales.PosSaleRepository;
import io.maddennis.sales.PosService;
import io.maddennis.sales.SalesReportService;
import io.maddennis.order.OrderItem;
import io.maddennis.order.OrderRepository;
import io.maddennis.order.OrderStatus;
import io.maddennis.payment.PaymentRepository;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Administration workspace: a sidebar of sections on the left and a card-based
 * content area on the right. Sections a role may not use are hidden from the sidebar.
 * On phones the sidebar gives way to a floating bottom bar: four main sections, and a centre "+" that
 * expands a second pill with the rest (and the till). This bar exists only on this page.
 */
@Route(value = "admin", layout = MainLayout.class)
@PageTitle("Shop administration")
public class AdminView extends Div implements BeforeEnterObserver {

    private static final DateTimeFormatter DATE =
            DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm").withZone(ZoneId.of("Africa/Nairobi"));
    private static final int LOW_STOCK = 5;

    private record Section(String title, String subtitle, VaadinIcon icon) {}

    private static final Map<String, Section> SECTIONS = new LinkedHashMap<>();
    static {
        SECTIONS.put("Overview", new Section("Overview", "Sales, orders and stock at a glance.", VaadinIcon.DASHBOARD));
        SECTIONS.put("Products", new Section("Products", "Create, edit and publish what you sell.", VaadinIcon.CUBES));
        SECTIONS.put("Categories", new Section("Categories", "How the catalogue is organised.", VaadinIcon.TAGS));
        SECTIONS.put("Inventory", new Section("Inventory", "Receive stock and correct counts.", VaadinIcon.ARCHIVE));
        SECTIONS.put("Stock log", new Section("Stock log", "Every stock movement: sales, restocks and corrections.", VaadinIcon.LIST));
        SECTIONS.put("Orders", new Section("Orders", "Track online payment and fulfilment.", VaadinIcon.CART));
        SECTIONS.put("Shop sales", new Section("Shop sales", "Walk-in sales rung up at the till.", VaadinIcon.CASH));
        SECTIONS.put("Administrators", new Section("Administrators", "Who can manage this store.", VaadinIcon.USERS));
    }

    private final AuthService auth;
    private final ShopConfig shop;
    private final AdminAccountRepository admins;
    private final AdminAccessService access;
    private final ProductRepository products;
    private final ProductImageStorage images;
    private final OrderRepository orders;
    private final PaymentRepository payments;
    private final InventoryService inventory;
    private final CategoryService categoryService;
    private final OrderService orderService;
    private final PosService pos;
    private final PosSaleRepository posSales;
    private final SalesReportService reports;

    private final Div sidebarNav = new Div();
    // Phone navigation (shown by CSS at 860px and below, in place of the sidebar)
    private static final List<String> PREFERRED_MAIN = List.of("Overview", "Orders", "Products", "Inventory");
    private final Div bottomNav = new Div();
    private final Div bottomBackdrop = new Div();
    private final Div moreBar = new Div();
    private final Div fab = new Div();
    private final Map<String, Div> bottomItems = new HashMap<>();
    private Set<String> moreKeys = Set.of();
    private boolean moreOpen;
    private final Div content = new Div();
    private final Div headerActions = new Div();   // the buttons at the top right of the page (Add product, Export CSV, ...)
    private boolean sidebarCollapsed;
    private Div collapseToggle;
    private final Div panel = new Div();
    private final Div header = new Div();
    private final Map<String, Div> navItems = new HashMap<>();
    private final Map<Dialog, List<String>> pendingImages = new HashMap<>();
    private String currentTab = "Overview";

    // Filters of the Orders and Shop sales pages; kept here so they survive the panel being rebuilt after an action.
    private OrderFilter orderFilter = OrderFilter.ALL;
    private LocalDate orderFrom;
    private LocalDate orderTo;
    private String orderQuery = "";
    private String inventoryQuery = "";
    private String inventoryCategory;
    private StockFilter inventoryStock;
    private int inventoryPage;
    private String stockQuery = "";
    private MovementType stockType;
    private int stockRangeDays;                 // 0 = all time
    private int stockPage;
    private String salesQuery = "";
    private int salesPage;
    private int orderPage;
    private static final int ORDER_PAGE_SIZE = 10;
    private SalesFilter salesFilter = SalesFilter.ALL;
    private LocalDate salesFrom;
    private LocalDate salesTo;

    // Products list: filters survive refresh() after a save or a publish toggle.
    private static final int PRODUCT_PAGE_SIZE = 10;
    private String productQuery = "";
    private String categoryQuery = "";
    private String productCategory;            // category label; null = all
    private String productBrand;               // null = all
    private StockFilter productStock;          // null = any
    private StatusFilter productStatus = StatusFilter.ALL;
    private int productPage;

    private enum StatusFilter {
        ALL("All"), PUBLISHED("Published"), DRAFTS("Drafts");
        private final String label;
        StatusFilter(String label) { this.label = label; }
        boolean matches(Product p) {
            return switch (this) { case ALL -> true; case PUBLISHED -> p.isActive(); case DRAFTS -> !p.isActive(); };
        }
    }

    private enum StockFilter {
        IN("In stock"), LOW("Low stock"), OUT("Out of stock");
        private final String label;
        StockFilter(String label) { this.label = label; }
        boolean matches(Product p) {
            int n = p.getStock();
            return switch (this) { case IN -> n > LOW_STOCK; case LOW -> n > 0 && n <= LOW_STOCK; case OUT -> n <= 0; };
        }
    }

    /** Sidebar groups, in the order the sections are declared above. */
    /** Outline icons and labels for the desktop sidebar only; the phone bottom bar keeps the icons in SECTIONS. */
    private static final Map<String, VaadinIcon> SIDEBAR_ICON = Map.of(
            "Overview", VaadinIcon.HOME_O, "Products", VaadinIcon.TAG, "Categories", VaadinIcon.GRID_SMALL_O,
            "Inventory", VaadinIcon.CUBE, "Stock log", VaadinIcon.TIME_BACKWARD, "Orders", VaadinIcon.CART_O,
            "Shop sales", VaadinIcon.SHOP, "Administrators", VaadinIcon.USERS);
    private static final Map<String, String> SIDEBAR_LABEL = Map.of("Stock log", "Stock Log", "Shop sales", "Shop Sales");
    private final Div sidebarHandle = new Div();   // the small tab on the sidebar's right edge

    private static final Map<String, String> GROUP_OF = Map.of(
            "Overview", "MAIN", "Products", "CATALOG", "Categories", "CATALOG", "Inventory", "STOCK", "Stock log", "STOCK",
            "Orders", "COMMERCE", "Shop sales", "COMMERCE", "Administrators", "MANAGEMENT");

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.ENGLISH);
    private static final Instant FAR_FUTURE = Instant.parse("2100-01-01T00:00:00Z");

    /** Quick views of the orders list. Each order falls under the filters that describe it. */
    private enum OrderFilter {
        ALL("All"), TO_DISPATCH("To dispatch"), OUT_FOR_DELIVERY("Out for delivery"), DELIVERED("Delivered"),
        FAILED("Delivery failed"), REFUNDED("Refunds"), AWAITING_PAYMENT("Awaiting payment"), CANCELLED("Cancelled");

        private final String label;
        OrderFilter(String label) { this.label = label; }

        boolean matches(CustomerOrder o) {
            boolean paid = o.getStatus() == OrderStatus.PAID;
            return switch (this) {
                case ALL -> true;
                case TO_DISPATCH -> paid && !o.isRefunded() && o.getFulfilment() == FulfilmentStatus.NOT_DISPATCHED;
                case OUT_FOR_DELIVERY -> paid && !o.isRefunded() && o.getFulfilment() == FulfilmentStatus.OUT_FOR_DELIVERY;
                case DELIVERED -> paid && o.getFulfilment() == FulfilmentStatus.DELIVERED;
                case FAILED -> paid && !o.isRefunded() && o.getFulfilment() == FulfilmentStatus.DELIVERY_FAILED;
                case REFUNDED -> o.isRefunded();
                case AWAITING_PAYMENT -> o.getStatus() == OrderStatus.PENDING_PAYMENT;
                case CANCELLED -> o.getStatus() == OrderStatus.CANCELLED;
            };
        }
    }

    /** Quick views of the shop sales list. */
    private enum SalesFilter {
        ALL("All sales"), CASH("Cash"), MPESA("M-Pesa"), CARD("Card"), VOIDED("Voided");

        private final String label;
        SalesFilter(String label) { this.label = label; }

        boolean matches(PosSale s) {
            boolean done = s.getStatus() == PosSale.Status.COMPLETED;
            return switch (this) {
                case ALL -> true;
                case CASH -> done && s.getPaymentMethod() == PaymentMethod.CASH;
                case MPESA -> done && s.getPaymentMethod() == PaymentMethod.MPESA;
                case CARD -> done && s.getPaymentMethod() == PaymentMethod.CARD;
                case VOIDED -> !done;
            };
        }
    }

    public AdminView(AuthService auth, AdminAccountRepository admins, AdminAccessService access,
                     ProductRepository products, ProductImageStorage images, OrderRepository orders,
                     PaymentRepository payments, InventoryService inventory, OrderService orderService,
                     PosService pos, PosSaleRepository posSales, SalesReportService reports,
                     CategoryService categoryService, ShopConfig shop) {
        this.shop = shop;
        this.auth = auth;
        this.admins = admins;
        this.access = access;
        this.products = products;
        this.images = images;
        this.orders = orders;
        this.payments = payments;
        this.inventory = inventory;
        this.categoryService = categoryService;
        this.orderService = orderService;
        this.pos = pos;
        this.posSales = posSales;
        this.reports = reports;

        addClassName("admin-shell");
        Div sidebar = new Div();
        sidebar.addClassName("admin-sidebar");
        collapseToggle = new Div();
        collapseToggle.addClassName("admin-collapse");
        makeButton(collapseToggle, () -> setSidebarCollapsed(!sidebarCollapsed, true));
        sidebarHandle.addClassName("sidebar-handle");
        makeButton(sidebarHandle, () -> setSidebarCollapsed(!sidebarCollapsed, true));
        setSidebarCollapsed(false, false);
        sidebarNav.addClassName("admin-nav");
        sidebar.add(collapseToggle, sidebarNav, sidebarHandle);

        header.addClassNames("admin-header", "page-heading");
        headerActions.addClassName("admin-header-actions");
        panel.addClassName("admin-panel");
        content.addClassName("admin-content");
        content.add(header, panel);

        add(sidebar, content, bottomBackdrop, bottomNav);
        buildNav();
        show("Overview");
    }

    @Override
    protected void onAttach(AttachEvent attachEvent) {
        super.onAttach(attachEvent);
        attachEvent.getUI().getPage()
                .executeJs("try { return localStorage.getItem('admin.sidebar'); } catch (e) { return null; }")
                .then(String.class, v -> setSidebarCollapsed("collapsed".equals(v), false));
    }

    private void setSidebarCollapsed(boolean collapsed, boolean remember) {
        sidebarCollapsed = collapsed;
        setClassName("sidebar-collapsed", collapsed);
        collapseToggle.removeAll();
        Div logo = new Div(VaadinIcon.BOLT.create());
        logo.addClassName("sidebar-logo");
        Span label = new Span(collapsed ? "Expand Sidebar" : "Collapse Sidebar");
        label.addClassName("collapse-label");
        Icon panelIcon = VaadinIcon.EXPAND_SQUARE.create();
        panelIcon.addClassName("collapse-panel");
        collapseToggle.add(logo, label, panelIcon);
        sidebarHandle.removeAll();
        sidebarHandle.add((collapsed ? VaadinIcon.STEP_FORWARD : VaadinIcon.STEP_BACKWARD).create());
        sidebarHandle.getElement().setAttribute("aria-label", collapsed ? "Expand sidebar" : "Collapse sidebar");
        collapseToggle.getElement().setAttribute("aria-label", collapsed ? "Expand sidebar" : "Collapse sidebar");
        collapseToggle.getElement().setAttribute("title", collapsed ? "Expand sidebar" : "Collapse sidebar");
        if (remember) {
            UI.getCurrent().getPage().executeJs("try { localStorage.setItem('admin.sidebar', $0); } catch (e) {}",
                    collapsed ? "collapsed" : "open");
        }
    }

    @Override
    public void beforeEnter(BeforeEnterEvent e) {
        if (auth.currentUser().isEmpty()) { e.forwardTo(SignInView.class); return; }
        Optional<AdminAccount> admin = auth.currentAdmin();
        if (admin.isEmpty()) { e.forwardTo(ShopView.class); return; }
        if (admin.get().getRole() == AdminRole.CASHIER) e.forwardTo(PosView.class);          // cashiers only use the till
        else if (admin.get().getRole() == AdminRole.DELIVERY) e.forwardTo(DeliveriesView.class); // delivery people only see their deliveries
        else openFromLink(e);
    }

    /** Notifications link here as /admin?section=Orders&filter=TO_DISPATCH. Unknown or not-allowed values are ignored. */
    private void openFromLink(BeforeEnterEvent e) {
        var params = e.getLocation().getQueryParameters().getParameters();
        List<String> section = params.get("section");
        if (section == null || section.isEmpty() || !SECTIONS.containsKey(section.get(0)) || !allowed(section.get(0))) return;
        List<String> filter = params.get("filter");
        if (filter != null && !filter.isEmpty()) {
            try {
                orderFilter = OrderFilter.valueOf(filter.get(0));
                orderFrom = null;       // show the whole history so the order being pointed at is not hidden by a day range
                orderTo = null;
                orderPage = 0;
            } catch (IllegalArgumentException ignored) { /* unknown filter: keep the current one */ }
        }
        show(section.get(0));
    }

    // ------------------------------------------------------------------ navigation

    private AdminRole role() {
        return auth.currentAdmin().map(AdminAccount::getRole).orElse(AdminRole.ADMIN);
    }

    private boolean allowed(String tab) { return allowedFor(role(), tab); }

    private static boolean allowedFor(AdminRole role, String tab) {
        return switch (tab) {
            case "Administrators" -> role == AdminRole.SUPER_ADMIN;
            case "Products", "Categories" -> role.canManageCatalog();
            case "Inventory", "Stock log" -> role.canManageStock();
            case "Orders", "Shop sales" -> role.canManageOrders();
            default -> role.canViewReports();
        };
    }

    /** Re-checks, at the moment of the action, that the signed-in person is still an enabled admin allowed to do it. */
    private AdminAccount requireAdmin(String tab) {
        AdminAccount a = auth.currentAdmin().orElseThrow(() -> new SecurityException("Your administrator access has ended."));
        if (!allowedFor(a.getRole(), tab)) throw new SecurityException("You do not have access to this action.");
        return a;
    }

    private static void fail(Exception ex) {
        Notification.show(ex.getMessage() == null ? "Something went wrong." : ex.getMessage(), 4000, Notification.Position.MIDDLE);
    }

    private void buildNav() {
        sidebarNav.removeAll();
        navItems.clear();
        String[] lastGroup = {null};
        SECTIONS.forEach((key, section) -> {
            if (!allowed(key)) return;
            String group = GROUP_OF.getOrDefault(key, "MORE");
            if (!group.equals(lastGroup[0])) {
                Span g = new Span(group);
                g.addClassName("admin-nav-group");
                sidebarNav.add(g);
                lastGroup[0] = group;
            }
            Icon icon = SIDEBAR_ICON.getOrDefault(key, section.icon()).create();
            Span text = new Span(SIDEBAR_LABEL.getOrDefault(key, section.title()));
            Div item = new Div(icon, text);
            item.addClassName("admin-nav-item");
            item.getElement().setAttribute("title", section.title());
            item.addClickListener(e -> show(key));
            navItems.put(key, item);
            sidebarNav.add(item);
        });
        buildMobileNav();
    }

    /** Up to four main sections on the bar (preferred ones first), the rest and the till behind the centre button. */
    private void buildMobileNav() {
        bottomNav.removeAll();
        bottomItems.clear();
        moreBar.removeAll();

        List<String> allowedTabs = SECTIONS.keySet().stream().filter(this::allowed).toList();
        List<String> main = new ArrayList<>();
        PREFERRED_MAIN.forEach(k -> { if (allowedTabs.contains(k)) main.add(k); });
        for (String k : allowedTabs) { if (main.size() >= 4) break; if (!main.contains(k)) main.add(k); }
        List<String> more = new ArrayList<>(allowedTabs);
        more.removeAll(main);
        moreKeys = Set.copyOf(more);
        boolean hasMore = !more.isEmpty();

        Div bar = new Div();
        bar.addClassName("bottom-bar");
        int half = (main.size() + 1) / 2;
        for (int i = 0; i < main.size(); i++) {
            if (i == half && hasMore) bar.add(fab);
            String key = main.get(i);
            Section section = SECTIONS.get(key);
            Span name = new Span(section.title());
            name.addClassName("bottom-label");
            Div item = new Div(section.icon().create(), name);
            item.addClassName("bottom-item");
            item.getElement().setAttribute("aria-label", section.title());
            item.getElement().setAttribute("title", section.title());
            makeButton(item, () -> show(key));
            bottomItems.put(key, item);
            bar.add(item);
        }
        if (hasMore && main.size() <= half) bar.add(fab);   // very short lists: the button goes last

        if (hasMore) {
            fab.addClassName("bottom-fab");
            fab.removeAll();
            fab.add(VaadinIcon.PLUS.create());
            fab.getElement().setAttribute("aria-label", "More sections");
            fab.getElement().setAttribute("aria-expanded", "false");
            makeButton(fab, () -> setMoreOpen(!moreOpen));
            moreBar.addClassName("bottom-more");
            for (String key : more) {
                Section section = SECTIONS.get(key);
                Div item = new Div(section.icon().create(), new Span(section.title()));
                item.addClassName("more-item");
                makeButton(item, () -> show(key));
                bottomItems.put(key, item);
                moreBar.add(item);
            }
            bottomNav.add(moreBar);
        }
        bottomNav.addClassName("bottom-nav");
        bottomNav.getElement().setAttribute("role", "navigation");
        bottomNav.getElement().setAttribute("aria-label", "Administration sections");
        bottomNav.add(bar);

        bottomBackdrop.addClassName("bottom-backdrop");
        bottomBackdrop.addClickListener(e -> setMoreOpen(false));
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

    private void show(String tab) {
        if (!allowed(tab)) tab = "Overview";
        currentTab = tab;
        navItems.forEach((k, item) -> item.setClassName("active", k.equals(currentTab)));
        bottomItems.forEach((k, item) -> item.setClassName("active", k.equals(currentTab)));
        fab.setClassName("has-active", moreKeys.contains(currentTab));   // the open section is behind the centre button
        setMoreOpen(false);

        Section s = SECTIONS.get(tab);
        header.removeAll();
        headerActions.removeAll();
        Span eyebrow = new Span("ADMINISTRATION");
        eyebrow.addClassName("eyebrow");
        H1 title = new H1(s.title());
        title.addClassName("page-title");
        Paragraph sub = new Paragraph(s.subtitle());
        sub.addClassName("page-subtitle");
        Div heading = new Div(eyebrow, title, sub);
        heading.addClassName("admin-heading");
        header.add(heading, headerActions);

        panel.removeAll();
        switch (tab) {
            case "Products" -> productsPanel();
            case "Categories" -> categoriesPanel();
            case "Inventory" -> inventoryPanel();
            case "Orders" -> ordersPanel();
            case "Shop sales" -> shopSalesPanel();
            case "Stock log" -> stockLogPanel();
            case "Administrators" -> adminsPanel();
            default -> overviewPanel();
        }
    }

    /** Rebuilds the section that is currently open (after a save, toggle, etc.). */
    private void refresh() { show(currentTab); }

    // ------------------------------------------------------------------ small building blocks

    private static String kes(long amount) { return "KES " + String.format("%,d", amount); }

    private static Div card(Component... children) {
        Div d = new Div(children);
        d.addClassName("admin-card");
        return d;
    }

    private static Div cardHead(String title, Component action) {
        H2 h = new H2(title);
        Div d = new Div(h);
        d.addClassName("admin-card-head");
        if (action != null) d.add(action);
        return d;
    }

    private static Span pill(String text, String kind) {
        Span s = new Span(text);
        s.addClassNames("pill", kind);
        return s;
    }

    private static Span stockPill(Product p) {
        if (p.getStock() <= 0) return pill("Out of stock", "pill-red");
        if (p.getStock() <= LOW_STOCK) return pill("Low stock", "pill-amber");
        return pill("In stock", "pill-green");
    }

    private static Div metric(String label, String value, String hint, VaadinIcon icon) {
        Div bubble = new Div(icon.create());
        bubble.addClassName("metric-icon");
        Span l = new Span(label);
        l.addClassName("metric-label");
        Div top = new Div(bubble, l);
        top.addClassName("metric-top");
        Span v = new Span(value);
        v.addClassName("metric-value");
        Span h = new Span(hint);
        h.addClassName("metric-hint");
        Div d = new Div(top, v, h);
        d.addClassName("admin-metric");
        return d;
    }

    private static Image thumb(Product p) {
        Image img = new Image(p.imageSrc(), p.getName());
        img.addClassName("admin-thumb");
        return img;
    }

    private static <T> Grid<T> styledGrid() {
        Grid<T> g = new Grid<>();
        g.setAllRowsVisible(true);
        g.setWidthFull();
        return g;
    }

    private static TextField searchField(String placeholder) {
        TextField t = new TextField();
        t.setPlaceholder(placeholder);
        t.setPrefixComponent(VaadinIcon.SEARCH.create());
        t.setClearButtonVisible(true);
        t.setValueChangeMode(ValueChangeMode.LAZY);
        t.setValueChangeTimeout(250);
        t.addClassName("admin-search");
        return t;
    }

    private Button primary(String label, VaadinIcon icon, com.vaadin.flow.component.ComponentEventListener<com.vaadin.flow.component.ClickEvent<Button>> l) {
        Button b = new Button(label, icon.create(), l);
        b.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        return b;
    }

    // ------------------------------------------------------------------ overview

    private void overviewPanel() {
        List<CustomerOrder> all = orders.findAllWithItems();
        List<Product> catalogue = products.findAll();
        var today = reports.summary(SalesReportService.startOfToday(), 5);
        var month = reports.summary(SalesReportService.daysAgo(30), 5);
        long pending = all.stream().filter(o -> o.getStatus() == OrderStatus.PENDING_PAYMENT).count();
        long toDispatch = all.stream().filter(o -> OrderFilter.TO_DISPATCH.matches(o)).count();
        long low = catalogue.stream().filter(p -> p.isActive() && p.getStock() <= LOW_STOCK).count();

        Div metrics = new Div(
                metric("Sales today", kes(today.totalRevenue()),
                        today.shopCount() + " in shop · " + today.onlineCount() + " online", VaadinIcon.WALLET),
                metric("Last 30 days", kes(month.totalRevenue()),
                        "Shop " + kes(month.shopRevenue()) + " · Online " + kes(month.onlineRevenue()), VaadinIcon.CHART_LINE),
                metric("To dispatch", String.valueOf(toDispatch), "Paid online orders not yet sent out", VaadinIcon.TRUCK),
                metric("Awaiting payment", String.valueOf(pending), "Online orders holding stock", VaadinIcon.CLOCK),
                metric("Low stock", String.valueOf(low), LOW_STOCK + " units or fewer", VaadinIcon.WARNING));
        metrics.addClassName("metric-row");

        List<CustomerOrder> latest = all.stream().sorted(Comparator.comparing(CustomerOrder::getCreatedAt).reversed()).limit(8).toList();
        Grid<CustomerOrder> recent = orderGrid(false);
        recent.setItems(latest);
        Div recentGrid = new Div(recent);
        recentGrid.addClassName("admin-grid-wrap");
        Div recentList = new Div();
        recentList.addClassNames("admin-card-list", "recent-orders-list");
        latest.forEach(o -> recentList.add(recentOrderRow(o)));
        Div recentCard = card(cardHead("Recent orders", viewAll("Orders")), recentGrid, recentList);
        recentCard.addClassName("grow");

        Div side = new Div(topProductsCard(month.topProducts()), stockHealthCard(catalogue), lowStockCard(catalogue));
        side.addClassName("admin-side-stack");

        Div split = new Div(recentCard, side);
        split.addClassName("admin-split");

        Paragraph note = new Paragraph("Sales count PAID online orders and completed (not voided) shop sales. Online totals include delivery; shop totals are after discounts.");
        note.addClassName("muted");
        panel.add(metrics, split, note);
    }

    private Div topProductsCard(List<SalesReportService.TopProduct> top) {
        Div list = new Div();
        if (top.isEmpty()) {
            Span none = new Span("No sales in the last 30 days.");
            none.addClassName("muted");
            list.add(none);
        }
        int rank = 0;
        for (var t : top) {
            Span badge = new Span("#" + (++rank));
            badge.addClassName("rank-badge");
            Span name = new Span(t.name());
            name.addClassName("low-name");
            Span figures = new Span(t.units() + " sold · " + kes(t.itemSales()));
            figures.addClassName("muted");
            Div text = new Div(name, figures);
            text.addClassName("top-text");
            Div row = new Div(badge, text);
            row.addClassNames("low-row", "top-row");
            list.add(row);
        }
        return card(cardHead("Top products (30 days)", viewAll("Products")), list);
    }

    /** A quiet "View all" link to another section; null when the signed-in role cannot open that section. */
    private Button viewAll(String section) {
        if (!allowed(section)) return null;
        Button b = new Button("View all", VaadinIcon.ARROW_RIGHT.create(), e -> show(section));
        b.setIconAfterText(true);
        b.addThemeVariants(ButtonVariant.LUMO_TERTIARY, ButtonVariant.LUMO_SMALL);
        b.addClassName("view-all");
        return b;
    }

    /** Phone layout of one recent order: number and customer with the date, total and status on the right. */
    private Component recentOrderRow(CustomerOrder o) {
        Span title = new Span(o.getOrderNumber() + " \u00b7 " + o.getCustomerName());
        title.addClassName("ror-title");
        Span placed = new Span(DATE.format(o.getCreatedAt()));
        placed.addClassName("muted");
        Div left = new Div(title, placed);
        left.addClassName("ror-left");
        Span total = new Span(kes(o.getTotal()));
        total.addClassName("aoc-total");
        Div right = new Div(total, Ui.statusPill(o.getStatus()));
        right.addClassName("ror-right");
        Div row = new Div(left, right);
        row.addClassName("recent-order-row");
        row.addClickListener(e -> orderDetails(o.getOrderNumber()));
        return row;
    }

    private Div stockHealthCard(List<Product> catalogue) {
        List<Product> live = catalogue.stream().filter(Product::isActive).toList();
        long out = live.stream().filter(p -> p.getStock() <= 0).count();
        long low = live.stream().filter(p -> p.getStock() > 0 && p.getStock() <= LOW_STOCK).count();
        long ok = live.size() - out - low;

        Div bar = new Div();
        bar.addClassName("stock-bar");
        addSegment(bar, "seg-green", ok);
        addSegment(bar, "seg-amber", low);
        addSegment(bar, "seg-red", out);
        if (live.isEmpty()) addSegment(bar, "seg-grey", 1);

        Div legend = new Div(
                legendItem("pill-green", "In stock", ok),
                legendItem("pill-amber", "Low", low),
                legendItem("pill-red", "Out", out));
        legend.addClassName("stock-legend");

        Span total = new Span(live.size() + " published products");
        total.addClassName("muted");
        return card(cardHead("Stock health", null), total, bar, legend);
    }

    private static void addSegment(Div bar, String cls, long n) {
        if (n <= 0) return;
        Div seg = new Div();
        seg.addClassNames("stock-seg", cls);
        seg.getStyle().set("flex-grow", String.valueOf(n));
        bar.add(seg);
    }

    private static Span legendItem(String kind, String label, long n) {
        Span dot = new Span();
        dot.addClassNames("legend-dot", kind);
        Span s = new Span(dot, new Span(label + ": " + n));
        s.addClassName("legend-item");
        return s;
    }

    private Div lowStockCard(List<Product> catalogue) {
        Div list = new Div();
        list.addClassName("low-list");
        List<Product> low = catalogue.stream()
                .filter(p -> p.isActive() && p.getStock() <= LOW_STOCK)
                .sorted(Comparator.comparingInt(Product::getStock))
                .limit(6).toList();
        if (low.isEmpty()) {
            Span none = new Span("Nothing is running low. Nice.");
            none.addClassName("muted");
            list.add(none);
        }
        for (Product p : low) {
            Span name = new Span(p.getName());
            name.addClassName("low-name");
            Div row = new Div(thumb(p), name, stockPill(p));
            row.addClassName("low-row");
            list.add(row);
        }
        Button manage = new Button("Manage inventory", e -> show("Inventory"));
        manage.addThemeVariants(ButtonVariant.LUMO_TERTIARY);
        manage.setVisible(allowed("Inventory"));
        return card(cardHead("Needs restocking", manage), list);
    }

    // ------------------------------------------------------------------ products

    private void productsPanel() {
        List<Product> all = products.findAll();
        AtomicReference<List<Product>> shown = new AtomicReference<>(List.of());

        Button addDesktop = primary("Add product", VaadinIcon.PLUS, e -> productDialog(null));
        addDesktop.addClassName("desktop-add");
        headerActions.add(addDesktop, exportProductsButton(shown));

        TextField search = searchField("Search products, brands or categories");
        search.setValue(productQuery);
        Select<String> category = filterSelect("All categories",
                all.stream().map(p -> p.getCategory().label()).distinct().sorted().toList(), productCategory);
        Select<String> brand = filterSelect("All brands",
                all.stream().map(Product::getBrand).filter(b -> b != null && !b.isBlank()).distinct().sorted().toList(), productBrand);

        Div chips = new Div();
        chips.addClassName("filter-chips");
        Div results = new Div();
        Runnable render = () -> renderProducts(all, chips, results, shown);

        search.addValueChangeListener(e -> { productQuery = e.getValue() == null ? "" : e.getValue().trim(); productPage = 0; render.run(); });
        category.addValueChangeListener(e -> { productCategory = isAllOption(e.getValue()) ? null : e.getValue(); productPage = 0; render.run(); });
        brand.addValueChangeListener(e -> { productBrand = isAllOption(e.getValue()) ? null : e.getValue(); productPage = 0; render.run(); });

        Button addMobile = primary("Add", VaadinIcon.PLUS, e -> productDialog(null));
        addMobile.addClassName("mobile-add");
        Div mainRow = new Div(search, addMobile);   // on phones: one row of its own, so the filters fall below it
        mainRow.addClassName("tools-main-row");
        Div tools = new Div(mainRow, category, brand);
        tools.addClassName("admin-tools");
        panel.add(card(tools, chips, results));
        render.run();
    }

    /** A shaded information strip with an icon, for the notes at the top of a screen. */
    private static Div callout(String text) {
        Div d = new Div(VaadinIcon.INFO_CIRCLE_O.create(), new Span(text));
        d.addClassName("admin-callout");
        return d;
    }

    /** A button that downloads whatever the supplier returns, as a CSV that opens cleanly in Excel. */
    private static Component csvButton(String label, String fileName, Supplier<String> csv) {
        StreamResource res = new StreamResource(fileName, () -> new ByteArrayInputStream(("\uFEFF" + csv.get()).getBytes(StandardCharsets.UTF_8)));
        Button b = new Button(label, VaadinIcon.DOWNLOAD_ALT.create());
        Anchor a = new Anchor(res, "");
        a.getElement().setAttribute("download", true);
        a.add(b);
        a.addClassName("admin-export");
        return a;
    }

    /** "Showing 1-10 of 42 things", and the pager when there is more than one page. */
    private static Div listFooter(int from, int to, int total, String noun, int page, int pages, Consumer<Integer> go) {
        Span count = new Span("Showing " + (from + 1) + "\u2013" + to + " of " + total + " " + noun + (total == 1 ? "" : "s"));
        count.addClassName("muted");
        Div footer = new Div(count);
        footer.addClassName("admin-list-footer");
        if (pages > 1) footer.add(pager(page, pages, go));
        return footer;
    }

    private static boolean isAllOption(String value) { return value == null || value.startsWith("All "); }

    private static Select<String> filterSelect(String allLabel, List<String> options, String current) {
        Select<String> s = new Select<>();
        List<String> items = new ArrayList<>();
        items.add(allLabel);
        items.addAll(options);
        s.setItems(items);
        s.setValue(current != null && options.contains(current) ? current : allLabel);
        s.addClassName("admin-filter");
        return s;
    }

    /** Applies the filters, then draws the status and stock chips, the table (desktop) or cards (phone), and the pager. */
    private void renderProducts(List<Product> all, Div chips, Div results, AtomicReference<List<Product>> shown) {
        // chips: counts are over the whole catalogue so they stay put while filtering
        chips.removeAll();
        for (StatusFilter f : StatusFilter.values()) {
            long n = all.stream().filter(f::matches).count();
            chips.add(filterChip(f.label, n, f == productStatus, () -> { productStatus = f; productPage = 0; renderProducts(all, chips, results, shown); }));
        }
        Span divider = new Span();
        divider.addClassName("chip-divider");
        chips.add(divider);
        for (StockFilter f : StockFilter.values()) {
            long n = all.stream().filter(f::matches).count();
            chips.add(filterChip(f.label, n, f == productStock, () -> {
                productStock = productStock == f ? null : f;   // clicking the open one clears it
                productPage = 0;
                renderProducts(all, chips, results, shown);
            }));
        }

        String q = productQuery.toLowerCase(Locale.ROOT);
        List<Product> filtered = all.stream()
                .filter(productStatus::matches)
                .filter(p -> productStock == null || productStock.matches(p))
                .filter(p -> productCategory == null || productCategory.equals(p.getCategory().label()))
                .filter(p -> productBrand == null || productBrand.equals(p.getBrand()))
                .filter(p -> q.isEmpty()
                        || p.getName().toLowerCase(Locale.ROOT).contains(q)
                        || (p.getBrand() != null && p.getBrand().toLowerCase(Locale.ROOT).contains(q))
                        || p.getCategory().label().toLowerCase(Locale.ROOT).contains(q))
                .sorted(Comparator.comparing(Product::getId).reversed())   // newest first
                .toList();
        shown.set(filtered);

        int pages = Math.max(1, (filtered.size() + PRODUCT_PAGE_SIZE - 1) / PRODUCT_PAGE_SIZE);
        productPage = Math.min(productPage, pages - 1);
        int from = productPage * PRODUCT_PAGE_SIZE;
        int to = Math.min(filtered.size(), from + PRODUCT_PAGE_SIZE);
        List<Product> page = filtered.subList(from, to);

        results.removeAll();
        if (filtered.isEmpty()) {
            Paragraph none = new Paragraph("No products match these filters.");
            none.addClassName("muted");
            results.add(none);
            return;
        }
        Grid<Product> g = productGrid();
        g.setItems(page);
        Div gridWrap = new Div(g);
        gridWrap.addClassName("admin-grid-wrap");
        Div cards = new Div();
        cards.addClassName("admin-card-list");
        page.forEach(p -> cards.add(productCard(p)));

        Span count = new Span("Showing " + (from + 1) + "\u2013" + to + " of " + filtered.size() + " product" + (filtered.size() == 1 ? "" : "s"));
        count.addClassName("muted");
        Div footer = new Div(count);
        footer.addClassName("admin-list-footer");
        if (pages > 1) footer.add(pager(productPage, pages, p -> { productPage = p; renderProducts(all, chips, results, shown); }));
        results.add(gridWrap, cards, footer);
    }

    private static Div filterChip(String label, long count, boolean active, Runnable onClick) {
        Span n = new Span(String.valueOf(count));
        n.addClassName("count");
        Div chip = new Div(new Span(label), n);
        chip.addClassName("filter-chip");
        chip.setClassName("active", active);
        chip.getElement().setAttribute("role", "button");
        chip.getElement().setAttribute("tabindex", "0");
        chip.getElement().setAttribute("aria-pressed", String.valueOf(active));
        chip.addClickListener(e -> onClick.run());
        chip.getElement().addEventListener("keydown", e -> onClick.run()).setFilter("event.key === 'Enter' || event.key === ' '");
        return chip;
    }

    /** Previous, 1 2 3 \u2026 N, Next. Shows the first, last and current pages with their neighbours. */
    private static Div pager(int page, int pages, Consumer<Integer> go) {
        Div d = new Div();
        d.addClassName("admin-pager");
        Button prev = new Button("Previous", e -> go.accept(page - 1));
        prev.setEnabled(page > 0);
        prev.addThemeVariants(ButtonVariant.LUMO_SMALL);
        d.add(prev);
        java.util.TreeSet<Integer> show = new java.util.TreeSet<>();
        for (int i : new int[] {0, page - 1, page, page + 1, pages - 1}) if (i >= 0 && i < pages) show.add(i);
        int last = -1;
        for (int i : show) {
            if (last >= 0 && i > last + 1) { Span gap = new Span("\u2026"); gap.addClassName("pager-gap"); d.add(gap); }
            Button b = new Button(String.valueOf(i + 1), e -> go.accept(i));
            b.addThemeVariants(ButtonVariant.LUMO_SMALL);
            if (i == page) { b.addClassName("current"); b.getElement().setAttribute("aria-current", "page"); }
            d.add(b);
            last = i;
        }
        Button next = new Button("Next", e -> go.accept(page + 1));
        next.setEnabled(page < pages - 1);
        next.addThemeVariants(ButtonVariant.LUMO_SMALL);
        d.add(next);
        return d;
    }

    private Grid<Product> productGrid() {
        Grid<Product> g = styledGrid();
        g.addComponentColumn(AdminView::thumb).setHeader("").setAutoWidth(true).setFlexGrow(0);
        g.addColumn(Product::getName).setHeader("Product").setFlexGrow(1);
        g.addColumn(Product::getBrand).setHeader("Brand");
        g.addColumn(p -> p.getCategory().label()).setHeader("Category");
        g.addColumn(p -> kes(p.getPrice())).setHeader("Price");
        g.addComponentColumn(AdminView::stockCell).setHeader("Stock");
        g.addComponentColumn(p -> p.isActive() ? pill("Published", "pill-green") : pill("Draft", "pill-grey")).setHeader("Status");
        g.addComponentColumn(this::productActions).setHeader("Actions").setAutoWidth(true);
        return g;
    }

    /** Edit and Publish/Unpublish, the same buttons in the table and on the phone cards. */
    private Component productActions(Product p) {
        Button edit = new Button("Edit", VaadinIcon.EDIT.create(), e -> productDialog(p));
        edit.addThemeVariants(ButtonVariant.LUMO_SMALL);
        Button toggle = new Button(p.isActive() ? "Unpublish" : "Publish",
                (p.isActive() ? VaadinIcon.EYE_SLASH : VaadinIcon.EYE).create(), e -> {
            try {
                requireAdmin("Products");
                Product fresh = products.findById(p.getId()).orElseThrow();   // not the list's stale copy (it would overwrite stock)
                fresh.setActive(!fresh.isActive());
                products.save(fresh);
                refresh();
            } catch (Exception ex) { fail(ex); }
        });
        toggle.addThemeVariants(ButtonVariant.LUMO_SMALL);
        Div a = new Div(edit, toggle);
        a.addClassName("row-actions");
        return a;
    }

    /** Phone layout of one product: photo, name, price and stock, with the actions underneath. */
    private Component productCard(Product p) {
        Span name = new Span(p.getName());
        name.addClassName("apc-name");
        Span status = p.isActive() ? pill("Published", "pill-green") : pill("Draft", "pill-grey");
        Div top = new Div(name, status);
        top.addClassName("apc-top");
        Span meta = new Span((p.getBrand() == null || p.getBrand().isBlank() ? "" : p.getBrand() + " \u00b7 ") + "Category: " + p.getCategory().label());
        meta.addClassName("muted");
        Span price = new Span(kes(p.getPrice()));
        price.addClassName("apc-price");
        Div line = new Div(price, stockPill(p));
        line.addClassName("apc-line");
        Div body = new Div(top, meta, line, productActions(p));
        body.addClassName("apc-body");
        Div card = new Div(thumb(p), body);
        card.addClassName("admin-product-card");
        return card;
    }

    /** Downloads the products that match the current filters (not just the visible page) as a spreadsheet-ready CSV. */
    private Component exportProductsButton(AtomicReference<List<Product>> shown) {
        StreamResource csv = new StreamResource("products.csv", () -> {
            StringBuilder sb = new StringBuilder("\uFEFFName,Brand,Category,Price (KES),Stock,Status\n");
            for (Product p : shown.get()) {
                sb.append(csvCell(p.getName())).append(',').append(csvCell(p.getBrand())).append(',')
                  .append(csvCell(p.getCategory().label())).append(',').append(p.getPrice()).append(',')
                  .append(p.getStock()).append(',').append(p.isActive() ? "Published" : "Draft").append('\n');
            }
            return new ByteArrayInputStream(sb.toString().getBytes(StandardCharsets.UTF_8));
        });
        Button b = new Button("Export CSV", VaadinIcon.DOWNLOAD_ALT.create());
        Anchor a = new Anchor(csv, "");
        a.getElement().setAttribute("download", true);
        a.add(b);
        a.addClassName("admin-export");
        return a;
    }

    private static String csvCell(String v) {
        if (v == null) return "";
        String x = v.replace("\"", "\"\"");
        return x.contains(",") || x.contains("\"") || x.contains("\n") ? "\"" + x + "\"" : x;
    }

    private static Component stockCell(Product p) {
        Span qty = new Span(String.valueOf(p.getStock()));
        qty.addClassName("stock-qty");
        Div d = new Div(qty, stockPill(p));
        d.addClassName("stock-cell");
        return d;
    }

    private void productDialog(Product existing) {
        final Product p = existing;
        Dialog d = new Dialog();
        d.setHeaderTitle(p == null ? "Add product" : "Edit product");
        d.setWidth("min(760px, 96vw)");

        TextField name = new TextField("Product name");
        TextField brand = new TextField("Brand");
        ComboBox<Category> category = new ComboBox<>("Category");
        List<Category> pickable = new ArrayList<>(categoryService.active());
        if (p != null && pickable.stream().noneMatch(c -> c.getId().equals(p.getCategory().getId()))) pickable.add(p.getCategory());   // keep an archived category selectable for its existing products
        category.setItems(pickable);
        category.setItemLabelGenerator(Category::label);
        TextArea description = new TextArea("Description");
        TextArea specs = new TextArea("Specifications (one Label: value per line)");
        description.setWidthFull();
        specs.setWidthFull();
        NumberField price = new NumberField("Price (KES)");
        NumberField stock = new NumberField(p == null ? "Opening stock" : "Stock on hand");
        price.setMin(0);
        stock.setMin(0);
        Checkbox active = new Checkbox("Published", p == null || p.isActive());

        if (p != null) {
            name.setValue(p.getName());
            brand.setValue(p.getBrand());
            category.setValue(p.getCategory());
            description.setValue(Optional.ofNullable(p.getDescription()).orElse(""));
            specs.setValue(Optional.ofNullable(p.getSpecs()).orElse(""));
            price.setValue((double) p.getPrice());
            stock.setValue((double) p.getStock());
            stock.setReadOnly(true);
            stock.setHelperText("Change stock under Inventory so it is logged.");
        }

        // Working list of this product's images (main first). Nothing is written until "Save product",
        // so images can be replaced, removed and re-ordered, not only appended.
        final List<String> imgs = new ArrayList<>(p == null ? List.of()
                : products.findById(p.getId()).orElseThrow().storedImageUrls());
        Div gallery = new Div();
        gallery.getStyle().set("display", "flex").set("flex-wrap", "wrap").set("gap", "12px");
        final Runnable[] render = new Runnable[1];
        render[0] = () -> {
            gallery.removeAll();
            for (int i = 0; i < imgs.size(); i++) {
                final int idx = i;
                Image im = new Image(imgs.get(i), "Product image " + (i + 1));
                im.setWidth("96px");
                im.setHeight("96px");
                im.getStyle().set("object-fit", "cover").set("border-radius", "8px");
                Button main = new Button(idx == 0 ? "Main" : "Make main", e -> {
                    imgs.add(0, imgs.remove(idx));
                    render[0].run();
                });
                main.setEnabled(idx != 0);
                main.addThemeVariants(ButtonVariant.LUMO_TERTIARY, ButtonVariant.LUMO_SMALL);
                Button remove = new Button(VaadinIcon.TRASH.create(), e -> {
                    imgs.remove(idx);
                    render[0].run();
                });
                remove.addThemeVariants(ButtonVariant.LUMO_TERTIARY, ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_ERROR);
                Div cell = new Div(im, new Div(main, remove));
                cell.getStyle().set("display", "flex").set("flex-direction", "column").set("align-items", "center");
                gallery.add(cell);
            }
        };
        render[0].run();

        final UI ui = UI.getCurrent();
        Upload upload = new Upload(UploadHandler.inMemory((meta, data) -> {
            try {
                String url = images.store(meta.fileName(), meta.contentType(), new ByteArrayInputStream(data));
                ui.access(() -> {
                    imgs.add(url);
                    render[0].run();
                    Notification.show("Image added. Click Save product to apply.");
                });
            } catch (Exception ex) {
                ui.access(() -> Notification.show("Image upload failed: " + ex.getMessage(), 4000, Notification.Position.MIDDLE));
            }
        }));
        upload.setAcceptedFileTypes("image/jpeg", "image/png", "image/webp", "image/gif");
        upload.setMaxFileSize(5 * 1024 * 1024);
        upload.setDropLabel(new Span("Drop product images here or browse (max 5 MB each)"));
        upload.addAllFinishedListener(ev -> upload.clearFileList());   // keep the uploader free for the next image

        HorizontalLayout numbers = new HorizontalLayout(price, stock);
        VerticalLayout form = new VerticalLayout(name, brand, category, description, specs, numbers, active,
                new H3("Product images"), gallery, upload);
        form.setPadding(false);
        form.setWidthFull();
        d.add(form);

        Button save = new Button("Save product", e -> {
            try {
                AdminAccount me = requireAdmin("Products");
                if (name.isEmpty() || brand.isEmpty() || category.isEmpty() || price.isEmpty() || stock.isEmpty())
                    throw new IllegalArgumentException("Complete all required fields.");
                if (price.getValue() < 0 || stock.getValue() < 0)
                    throw new IllegalArgumentException("Price and stock cannot be negative.");
                int opening = stock.getValue().intValue();
                Product target;
                if (p == null) {
                    target = new Product(name.getValue().trim(), brand.getValue().trim(), category.getValue(),
                            description.getValue(), specs.getValue(), price.getValue().longValue(), 0);
                } else {
                    target = products.findById(p.getId()).orElseThrow();   // fresh copy: never write back a stale stock figure
                }
                target.update(name.getValue().trim(), brand.getValue().trim(), category.getValue(),
                        description.getValue(), specs.getValue(), price.getValue().longValue(),
                        target.getStock(), active.getValue());
                target.setImages(imgs);
                target = products.save(target);
                if (p == null && opening > 0) {
                    inventory.add(target.getId(), opening, MovementType.INITIAL, null, me.getEmail(), "Opening stock");
                }
                pendingImages.remove(d);
                d.close();
                refresh();
                Notification.show("Product saved");
            } catch (Exception ex) {
                Notification.show(ex.getMessage(), 4000, Notification.Position.MIDDLE);
            }
        });
        save.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        Button cancel = new Button("Cancel", e -> { pendingImages.remove(d); d.close(); });
        d.getFooter().add(cancel, save);
        d.open();
    }

    // ------------------------------------------------------------------ categories

    private void categoriesPanel() {
        Div note = callout("Categories appear as tabs in the shop, in this order. Renaming keeps every product in place. "
                + "Archive a category to hide its tab from the shop without losing anything; its products and stock stay as they are, "
                + "and you can restore it at any time. Permanent delete is only for categories you will never need again, and "
                + "products still in it must be moved to another category first.");
        Map<Long, Long> counts = categoryService.productCounts();
        List<Category> list = categoryService.all();

        Grid<Category> g = styledGrid();
        g.addColumn(Category::getName).setHeader("Category").setFlexGrow(1);
        g.addColumn(Category::getCode).setHeader("Code");
        g.addComponentColumn(c -> {
            Span s = new Span(c.isActive() ? "Active" : "Archived");
            s.getElement().getThemeList().add("badge " + (c.isActive() ? "success" : "contrast") + " small");
            return s;
        }).setHeader("Status").setAutoWidth(true);
        g.addColumn(c -> counts.getOrDefault(c.getId(), 0L)).setHeader("Products").setAutoWidth(true);
        g.addComponentColumn(c -> categoryArrows(c, list)).setHeader("Order").setAutoWidth(true);
        g.addComponentColumn(c -> categoryActions(c, counts, list)).setHeader("Actions").setAutoWidth(true);
        g.setItems(list);
        Div gridWrap = new Div(g);
        gridWrap.addClassName("admin-grid-wrap");

        // Phones: one card per category, filtered by the search box
        Div cards = new Div();
        cards.addClassNames("admin-card-list", "category-cards");
        Runnable renderCards = () -> {
            cards.removeAll();
            String q = categoryQuery.toLowerCase(Locale.ROOT);
            list.stream()
                    .filter(c -> q.isEmpty() || c.getName().toLowerCase(Locale.ROOT).contains(q)
                            || String.valueOf(c.getCode()).toLowerCase(Locale.ROOT).contains(q))
                    .forEach(c -> cards.add(categoryCard(c, counts, list)));
        };
        TextField search = searchField("Search categories");
        search.setValue(categoryQuery);
        search.addValueChangeListener(e -> { categoryQuery = e.getValue() == null ? "" : e.getValue().trim(); renderCards.run(); });
        Button addMobile = primary("Add", VaadinIcon.PLUS, e -> categoryDialog(null));
        addMobile.addClassName("mobile-add");
        Div mobileTools = new Div(search, addMobile);
        mobileTools.addClassNames("admin-tools", "with-add", "mobile-only");
        renderCards.run();

        Button addDesktop = primary("Add category", VaadinIcon.PLUS, e -> categoryDialog(null));
        addDesktop.addClassName("desktop-add");
        Div tools = new Div(addDesktop);
        tools.addClassNames("admin-tools", "desktop-only");
        panel.add(card(mobileTools, note, tools, gridWrap, cards));
    }

    private Component categoryArrows(Category c, List<Category> list) {
        int i = list.indexOf(c);
        Button up = new Button(VaadinIcon.ARROW_UP.create(), e -> moveCategory(c, -1));
        Button down = new Button(VaadinIcon.ARROW_DOWN.create(), e -> moveCategory(c, 1));
        up.setEnabled(i > 0);
        down.setEnabled(i < list.size() - 1);
        up.addThemeVariants(ButtonVariant.LUMO_TERTIARY, ButtonVariant.LUMO_SMALL);
        down.addThemeVariants(ButtonVariant.LUMO_TERTIARY, ButtonVariant.LUMO_SMALL);
        up.getElement().setAttribute("aria-label", "Move " + c.getName() + " up");
        down.getElement().setAttribute("aria-label", "Move " + c.getName() + " down");
        HorizontalLayout h = new HorizontalLayout(up, down);
        h.setSpacing(false);
        return h;
    }

    private Component categoryActions(Category c, Map<Long, Long> counts, List<Category> list) {
        Button rename = new Button("Rename", VaadinIcon.EDIT.create(), e -> categoryDialog(c));
        rename.addThemeVariants(ButtonVariant.LUMO_TERTIARY, ButtonVariant.LUMO_SMALL);
        Button toggle = c.isActive()
                ? new Button("Archive", VaadinIcon.ARCHIVE.create(), e -> archiveCategoryDialog(c, counts.getOrDefault(c.getId(), 0L)))
                : new Button("Restore", VaadinIcon.ARROW_BACKWARD.create(), e -> restoreCategory(c));
        toggle.addThemeVariants(ButtonVariant.LUMO_TERTIARY, ButtonVariant.LUMO_SMALL);
        Button delete = new Button("Delete", VaadinIcon.TRASH.create(), e -> deleteCategoryDialog(c, counts.getOrDefault(c.getId(), 0L), list));
        delete.addThemeVariants(ButtonVariant.LUMO_TERTIARY, ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_ERROR);
        HorizontalLayout h = new HorizontalLayout(rename, toggle, delete);
        h.setSpacing(false);
        h.addClassName("category-actions");
        return h;
    }

    /** Phone layout of one category: name, code, count and status with the order arrows, the three actions along the foot. */
    private Component categoryCard(Category c, Map<Long, Long> counts, List<Category> list) {
        long n = counts.getOrDefault(c.getId(), 0L);
        Span name = new Span(c.getName());
        name.addClassName("cc-name");
        Span code = new Span("Code: " + c.getCode());
        code.addClassName("muted");
        Span count = new Span(n + (n == 1 ? " product" : " products"));
        Span status = pill(c.isActive() ? "Active" : "Archived", c.isActive() ? "pill-green" : "pill-grey");
        Div line = new Div(count, new Span("\u00b7"), status);
        line.addClassName("aoc-line");
        Div text = new Div(name, code, line);
        text.addClassName("cc-text");
        Icon folder = VaadinIcon.FOLDER_O.create();
        folder.addClassName("cc-icon");
        Div body = new Div(folder, text, categoryArrows(c, list));
        body.addClassName("cc-body");
        Div card = new Div(body, categoryActions(c, counts, list));
        card.addClassName("category-card");
        return card;
    }

    private void moveCategory(Category c, int direction) {
        try {
            categoryService.move(requireAdmin("Categories"), c.getId(), direction);
            refresh();
        } catch (Exception ex) { fail(ex); }
    }

    private void categoryDialog(Category existing) {
        Dialog d = new Dialog();
        d.setHeaderTitle(existing == null ? "Add category" : "Rename category");
        TextField name = new TextField("Category name");
        name.setWidthFull();
        name.setMaxLength(64);
        if (existing != null) name.setValue(existing.getName());
        d.add(name);
        Button save = new Button("Save", e -> {
            try {
                AdminAccount me = requireAdmin("Categories");
                if (existing == null) categoryService.create(me, name.getValue());
                else categoryService.rename(me, existing.getId(), name.getValue());
                d.close();
                refresh();
                Notification.show("Category saved");
            } catch (Exception ex) { fail(ex); }
        });
        save.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        d.getFooter().add(new Button("Cancel", e -> d.close()), save);
        d.open();
    }

    private void archiveCategoryDialog(Category c, long productCount) {
        Dialog d = new Dialog();
        d.setHeaderTitle("Archive \"" + c.getName() + "\"?");
        d.add(new Paragraph("The category tab disappears from the shop. "
                + (productCount > 0 ? productCount + " product(s) keep their stock and stay in this category; they still show under All. " : "")
                + "You can restore it at any time."));
        Button confirm = new Button("Archive category", e -> {
            try {
                categoryService.archive(requireAdmin("Categories"), c.getId());
                d.close();
                refresh();
                Notification.show("Category archived");
            } catch (Exception ex) { fail(ex); }
        });
        confirm.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        d.getFooter().add(new Button("Cancel", e -> d.close()), confirm);
        d.open();
    }

    private void restoreCategory(Category c) {
        try {
            categoryService.restore(requireAdmin("Categories"), c.getId());
            refresh();
            Notification.show("Category restored");
        } catch (Exception ex) { fail(ex); }
    }

    private void deleteCategoryDialog(Category c, long productCount, List<Category> all) {
        Dialog d = new Dialog();
        d.setHeaderTitle("Permanently delete \"" + c.getName() + "\"?");
        ComboBox<Category> moveTo = new ComboBox<>("Move its products to");
        moveTo.setItems(all.stream().filter(o -> o.isActive() && !o.getId().equals(c.getId())).toList());
        moveTo.setItemLabelGenerator(Category::getName);
        moveTo.setWidthFull();
        if (productCount > 0) {
            d.add(new Paragraph(productCount + " product(s) use this category. Choose where they should go; this cannot be undone."), moveTo);
        } else {
            d.add(new Paragraph("No products use this category. This cannot be undone."));
        }
        Button confirm = new Button("Delete category", e -> {
            try {
                if (productCount > 0 && moveTo.isEmpty()) throw new IllegalArgumentException("Choose a category to move the products to.");
                categoryService.delete(requireAdmin("Categories"), c.getId(), moveTo.isEmpty() ? null : moveTo.getValue().getId());
                d.close();
                refresh();
                Notification.show("Category deleted");
            } catch (Exception ex) { fail(ex); }
        });
        confirm.addThemeVariants(ButtonVariant.LUMO_PRIMARY, ButtonVariant.LUMO_ERROR);
        d.getFooter().add(new Button("Cancel", e -> d.close()), confirm);
        d.open();
    }

    // ------------------------------------------------------------------ inventory

    private void inventoryPanel() {
        List<Product> all = products.findAll();
        AtomicReference<List<Product>> shown = new AtomicReference<>(List.of());
        headerActions.add(csvButton("Export stock report", "stock-report.csv", () -> {
            StringBuilder sb = new StringBuilder("Product,Category,On hand,Status\n");
            for (Product p : shown.get())
                sb.append(csvCell(p.getName())).append(',').append(csvCell(p.getCategory().label())).append(',').append(p.getStock()).append(',')
                  .append(p.getStock() <= 0 ? "Out of stock" : p.getStock() <= LOW_STOCK ? "Low stock" : "In stock").append('\n');
            return sb.toString();
        }));

        Div note = callout("Stock is shared by the website and the till. Online orders reserve stock when placed and shop sales take it "
                + "immediately. Receive new goods here, or set a counted quantity after a stock take; both are written to the Stock log.");

        TextField search = searchField("Search products or category");
        search.setValue(inventoryQuery);
        Select<String> category = filterSelect("All categories",
                all.stream().map(p -> p.getCategory().label()).distinct().sorted().toList(), inventoryCategory);
        Div chips = new Div();
        chips.addClassName("filter-chips");
        Div results = new Div();
        Runnable render = () -> renderInventory(all, chips, results, shown);
        search.addValueChangeListener(e -> { inventoryQuery = e.getValue() == null ? "" : e.getValue().trim(); inventoryPage = 0; render.run(); });
        category.addValueChangeListener(e -> { inventoryCategory = isAllOption(e.getValue()) ? null : e.getValue(); inventoryPage = 0; render.run(); });
        Div tools = new Div(search, category);
        tools.addClassName("admin-tools");
        panel.add(note, card(tools, chips, results));
        render.run();
    }

    private void renderInventory(List<Product> all, Div chips, Div results, AtomicReference<List<Product>> shown) {
        chips.removeAll();
        for (StockFilter f : StockFilter.values()) {
            long n = all.stream().filter(f::matches).count();
            chips.add(filterChip(f.label, n, f == inventoryStock, () -> {
                inventoryStock = inventoryStock == f ? null : f;
                inventoryPage = 0;
                renderInventory(all, chips, results, shown);
            }));
        }
        String q = inventoryQuery.toLowerCase(Locale.ROOT);
        List<Product> filtered = all.stream()
                .filter(p -> inventoryStock == null || inventoryStock.matches(p))
                .filter(p -> inventoryCategory == null || inventoryCategory.equals(p.getCategory().label()))
                .filter(p -> q.isEmpty() || p.getName().toLowerCase(Locale.ROOT).contains(q)
                        || p.getCategory().label().toLowerCase(Locale.ROOT).contains(q))
                .sorted(Comparator.comparing(Product::getName, String.CASE_INSENSITIVE_ORDER))
                .toList();
        shown.set(filtered);

        int pages = Math.max(1, (filtered.size() + PRODUCT_PAGE_SIZE - 1) / PRODUCT_PAGE_SIZE);
        inventoryPage = Math.min(inventoryPage, pages - 1);
        int from = inventoryPage * PRODUCT_PAGE_SIZE;
        int to = Math.min(filtered.size(), from + PRODUCT_PAGE_SIZE);

        results.removeAll();
        if (filtered.isEmpty()) {
            Paragraph none = new Paragraph("No products match these filters.");
            none.addClassName("muted");
            results.add(none);
            return;
        }
        List<Product> page = filtered.subList(from, to);
        Grid<Product> g = styledGrid();
        g.addComponentColumn(AdminView::thumb).setHeader("").setAutoWidth(true).setFlexGrow(0);
        g.addColumn(Product::getName).setHeader("Product").setFlexGrow(1);
        g.addColumn(p -> p.getCategory().label()).setHeader("Category");
        g.addComponentColumn(AdminView::stockCell).setHeader("On hand");
        g.addComponentColumn(this::receiveEditor).setHeader("Receive stock");
        g.addComponentColumn(this::countEditor).setHeader("Correct count");
        g.setItems(page);
        Div gridWrap = new Div(g);
        gridWrap.addClassName("admin-grid-wrap");

        Div cards = new Div();
        cards.addClassName("admin-card-list");
        for (Product p : page) {
            Span name = new Span(p.getName());
            name.addClassName("apc-name");
            Span meta = new Span(p.getCategory().label());
            meta.addClassName("muted");
            Div head = new Div(name, stockCell(p));
            head.addClassName("apc-top");
            Div body = new Div(head, meta, labelled("Receive stock", receiveEditor(p)), labelled("Correct count", countEditor(p)));
            body.addClassName("apc-body");
            Div card = new Div(thumb(p), body);
            card.addClassName("admin-product-card");
            cards.add(card);
        }
        results.add(gridWrap, cards, listFooter(from, to, filtered.size(), "product", inventoryPage, pages,
                p -> { inventoryPage = p; renderInventory(all, chips, results, shown); }));
    }

    private static Component labelled(String label, Component c) {
        Span l = new Span(label);
        l.addClassName("muted");
        Div d = new Div(l, c);
        d.addClassName("apc-edit");
        return d;
    }

    /** "+ qty" and Receive: adds delivered goods to the stock on hand. */
    private Component receiveEditor(Product p) {
        NumberField qty = new NumberField();
        qty.setWidth("100px");
        qty.setMin(1);
        qty.setStep(1);
        qty.setPlaceholder("+ qty");
        Button receive = new Button("Receive", e -> {
            try {
                AdminAccount me = requireAdmin("Inventory");
                if (qty.getValue() == null || qty.getValue() < 1 || qty.getValue() % 1 != 0)
                    throw new IllegalArgumentException("Enter a whole quantity of at least 1.");
                inventory.add(p.getId(), qty.getValue().intValue(), MovementType.RESTOCK, null, me.getEmail(), "Stock received");
                refresh();
                Notification.show("Stock received");
            } catch (Exception ex) { fail(ex); }
        });
        receive.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_PRIMARY);
        HorizontalLayout row = new HorizontalLayout(qty, receive);
        row.setAlignItems(FlexComponent.Alignment.CENTER);
        return row;
    }

    /** The counted quantity and Set count: replaces the stock on hand after a stock take. */
    private Component countEditor(Product p) {
        NumberField qty = new NumberField();
        qty.setWidth("100px");
        qty.setMin(0);
        qty.setStep(1);
        qty.setValue((double) p.getStock());
        Button save = new Button("Set count", e -> {
            try {
                AdminAccount me = requireAdmin("Inventory");
                if (qty.getValue() == null || qty.getValue() < 0 || qty.getValue() % 1 != 0)
                    throw new IllegalArgumentException("Enter a whole, non-negative stock quantity.");
                inventory.setOnHand(p.getId(), qty.getValue().intValue(), me.getEmail(), "Stock count");
                refresh();
                Notification.show("Stock updated");
            } catch (Exception ex) { fail(ex); }
        });
        save.addThemeVariants(ButtonVariant.LUMO_SMALL);
        HorizontalLayout row = new HorizontalLayout(qty, save);
        row.setAlignItems(FlexComponent.Alignment.CENTER);
        return row;
    }

    // ------------------------------------------------------------------ stock log

    private static final String[] STOCK_RANGES = {"All time", "Today", "Last 7 days", "Last 30 days"};
    private static final int[] STOCK_RANGE_DAYS = {0, 1, 7, 30};

    private void stockLogPanel() {
        List<StockMovement> all = inventory.recent();
        AtomicReference<List<StockMovement>> shown = new AtomicReference<>(List.of());
        headerActions.add(csvButton("Export CSV", "stock-log.csv", () -> {
            StringBuilder sb = new StringBuilder("When,Product,What happened,Change,Balance,Reference,By\n");
            for (StockMovement m : shown.get())
                sb.append(csvCell(DATE.format(m.getCreatedAt()))).append(',').append(csvCell(m.getProductName())).append(',')
                  .append(csvCell(m.getType().label())).append(',').append(m.getDelta()).append(',').append(m.getBalanceAfter()).append(',')
                  .append(csvCell(m.getReference())).append(',').append(csvCell(m.getActor())).append('\n');
            return sb.toString();
        }));

        Div note = callout("Showing the latest 300 movements.");
        TextField search = searchField("Search product, user or reference");
        search.setValue(stockQuery);
        List<String> typeLabels = java.util.Arrays.stream(MovementType.values()).map(MovementType::label).toList();
        Select<String> type = filterSelect("All movements", typeLabels, stockType == null ? null : stockType.label());
        Select<String> range = new Select<>();
        range.setItems(STOCK_RANGES);
        range.setValue(STOCK_RANGES[java.util.Arrays.stream(STOCK_RANGE_DAYS).boxed().toList().indexOf(stockRangeDays) < 0 ? 0
                : java.util.Arrays.stream(STOCK_RANGE_DAYS).boxed().toList().indexOf(stockRangeDays)]);
        range.addClassName("admin-filter");
        Div results = new Div();
        Runnable render = () -> renderStockLog(all, results, shown);
        search.addValueChangeListener(e -> { stockQuery = e.getValue() == null ? "" : e.getValue().trim(); stockPage = 0; render.run(); });
        type.addValueChangeListener(e -> {
            stockType = isAllOption(e.getValue()) ? null
                    : java.util.Arrays.stream(MovementType.values()).filter(t -> t.label().equals(e.getValue())).findFirst().orElse(null);
            stockPage = 0;
            render.run();
        });
        range.addValueChangeListener(e -> {
            int i = java.util.Arrays.asList(STOCK_RANGES).indexOf(e.getValue());
            stockRangeDays = i < 0 ? 0 : STOCK_RANGE_DAYS[i];
            stockPage = 0;
            render.run();
        });
        Div tools = new Div(search, type, range);
        tools.addClassName("admin-tools");
        panel.add(card(note, tools, results));
        render.run();
    }

    private void renderStockLog(List<StockMovement> all, Div results, AtomicReference<List<StockMovement>> shown) {
        String q = stockQuery.toLowerCase(Locale.ROOT);
        Instant since = stockRangeDays == 0 ? Instant.EPOCH
                : SalesReportService.startOfDay(LocalDate.now(SalesReportService.SHOP_ZONE).minusDays(stockRangeDays - 1L));
        List<StockMovement> filtered = all.stream()
                .filter(m -> stockType == null || m.getType() == stockType)
                .filter(m -> !m.getCreatedAt().isBefore(since))
                .filter(m -> q.isEmpty()
                        || String.valueOf(m.getProductName()).toLowerCase(Locale.ROOT).contains(q)
                        || String.valueOf(m.getReference()).toLowerCase(Locale.ROOT).contains(q)
                        || String.valueOf(m.getActor()).toLowerCase(Locale.ROOT).contains(q))
                .toList();
        shown.set(filtered);

        int pages = Math.max(1, (filtered.size() + PRODUCT_PAGE_SIZE - 1) / PRODUCT_PAGE_SIZE);
        stockPage = Math.min(stockPage, pages - 1);
        int from = stockPage * PRODUCT_PAGE_SIZE;
        int to = Math.min(filtered.size(), from + PRODUCT_PAGE_SIZE);

        results.removeAll();
        if (filtered.isEmpty()) {
            Paragraph none = new Paragraph("No stock movements match these filters.");
            none.addClassName("muted");
            results.add(none);
            return;
        }
        List<StockMovement> page = filtered.subList(from, to);
        Grid<StockMovement> g = styledGrid();
        g.addColumn(m -> DATE.format(m.getCreatedAt())).setHeader("When").setAutoWidth(true);
        g.addColumn(StockMovement::getProductName).setHeader("Product").setFlexGrow(1);
        g.addComponentColumn(m -> pill(m.getType().label(), "pill-grey")).setHeader("What happened").setAutoWidth(true);
        g.addComponentColumn(AdminView::changePill).setHeader("Change").setAutoWidth(true);
        g.addColumn(StockMovement::getBalanceAfter).setHeader("Balance").setAutoWidth(true);
        g.addColumn(m -> m.getReference() == null ? "\u2014" : m.getReference()).setHeader("Reference");
        g.addColumn(m -> m.getActor() == null ? "" : shortName(m.getActor())).setHeader("By");
        g.setItems(page);
        Div gridWrap = new Div(g);
        gridWrap.addClassName("admin-grid-wrap");

        Map<Long, Product> byId = new HashMap<>();
        products.findAll().forEach(p -> byId.put(p.getId(), p));
        Div cards = new Div();
        cards.addClassName("admin-card-list");
        for (StockMovement m : page) cards.add(stockMovementCard(m, byId.get(m.getProductId())));
        results.add(gridWrap, cards, listFooter(from, to, filtered.size(), "movement", stockPage, pages,
                p -> { stockPage = p; renderStockLog(all, results, shown); }));
    }

    /** Phone layout of one movement: the time, then photo, product, what happened, the change and balance, then who did it. */
    private static Component stockMovementCard(StockMovement m, Product product) {
        Span when = new Span(DATE.format(m.getCreatedAt()));
        when.addClassName("sl-when");

        Div product1 = new Div();
        product1.addClassName("sl-product");
        if (product != null) {
            Image img = thumb(product);
            img.addClassName("sl-thumb");
            product1.add(img);
        }
        Span name = new Span(m.getProductName());
        name.addClassName("sl-name");
        product1.add(name);

        int d = m.getDelta();
        Span change = new Span((d > 0 ? "+" : "") + d);
        change.addClassNames("sl-change", d > 0 ? "up" : d < 0 ? "down" : "flat");
        Span balance = new Span(String.valueOf(m.getBalanceAfter()));
        balance.addClassName("sl-balance");
        Div figures = new Div(pill(m.getType().label(), "pill-blue"), new Span("\u00b7"), change, new Span("\u00b7"), balance);
        figures.addClassName("sl-figures");
        Div row = new Div(product1, figures);
        row.addClassName("sl-row");

        Div card = new Div(when, row);
        card.addClassName("stock-log-card");
        if (m.getActor() != null) {
            com.vaadin.flow.component.avatar.Avatar av = new com.vaadin.flow.component.avatar.Avatar(shortName(m.getActor()));
            av.setThemeName("xsmall");
            Span by = new Span(shortName(m.getActor()));
            Div who = new Div(av, by);
            who.addClassName("sl-by");
            card.add(who);
        }
        if (m.getReference() != null) {
            Span ref = new Span("Ref: " + m.getReference());
            ref.addClassName("muted");
            card.add(ref);
        }
        return card;
    }

    private static Span changePill(StockMovement m) {
        int d = m.getDelta();
        return pill((d > 0 ? "+" : "") + d, d > 0 ? "pill-green" : d < 0 ? "pill-red" : "pill-grey");
    }

    // ------------------------------------------------------------------ orders

    private void ordersPanel() {
        Instant from = orderFrom == null ? Instant.EPOCH : SalesReportService.startOfDay(orderFrom);
        Instant to = orderTo == null ? FAR_FUTURE : SalesReportService.endOfDay(orderTo);
        List<CustomerOrder> inRange = orderService.listPlacedBetween(from, to);
        AtomicReference<List<CustomerOrder>> shown = new AtomicReference<>(List.of());

        headerActions.add(exportOrdersButton(shown));

        // Day range: by the day the order was placed
        LocalDate today = LocalDate.now(SalesReportService.SHOP_ZONE);
        DatePicker fromPicker = datePicker("Placed from", orderFrom, today, true);
        DatePicker toPicker = datePicker("Placed to", orderTo, today, true);
        fromPicker.addValueChangeListener(e -> { orderFrom = e.getValue(); orderPage = 0; refresh(); });
        toPicker.addValueChangeListener(e -> { orderTo = e.getValue(); orderPage = 0; refresh(); });
        Div dates = new Div(fromPicker, toPicker,
                quickButton("Today", () -> { orderFrom = today; orderTo = today; orderPage = 0; refresh(); }),
                quickButton("Yesterday", () -> { orderFrom = today.minusDays(1); orderTo = today.minusDays(1); orderPage = 0; refresh(); }),
                quickButton("Last 7 days", () -> { orderFrom = today.minusDays(6); orderTo = today; orderPage = 0; refresh(); }),
                quickButton("Last 30 days", () -> { orderFrom = today.minusDays(29); orderTo = today; orderPage = 0; refresh(); }),
                quickButton("All dates", () -> { orderFrom = null; orderTo = null; orderPage = 0; refresh(); }));
        dates.addClassName("date-tools");

        Div chips = new Div();
        chips.addClassName("filter-chips");
        Div results = new Div();
        Runnable render = () -> renderOrders(inRange, chips, results, shown);

        TextField search = searchField("Search order, customer, email or phone");
        search.setValue(orderQuery);
        search.addValueChangeListener(e -> { orderQuery = e.getValue() == null ? "" : e.getValue().trim(); orderPage = 0; render.run(); });
        Div tools = new Div(search);
        tools.addClassName("admin-tools");

        Div c = card(dates, chips, tools, results);
        if (inRange.size() >= 500) {
            Paragraph cap = new Paragraph("Showing the newest 500 orders in this range. Narrow the days to see older ones.");
            cap.addClassName("muted");
            c.add(cap);
        }
        panel.add(c);
        render.run();
    }

    /** Draws the status chips (counted for the chosen days), then the table or cards and the pager for the matching orders. */
    private void renderOrders(List<CustomerOrder> inRange, Div chips, Div results, AtomicReference<List<CustomerOrder>> shown) {
        chips.removeAll();
        for (OrderFilter f : OrderFilter.values()) {
            long n = inRange.stream().filter(f::matches).count();
            chips.add(filterChip(f.label, n, f == orderFilter, () -> {
                orderFilter = f;
                orderPage = 0;
                renderOrders(inRange, chips, results, shown);
            }));
        }

        String q = orderQuery.toLowerCase(Locale.ROOT);
        List<CustomerOrder> filtered = inRange.stream()
                .filter(orderFilter::matches)
                .filter(o -> q.isEmpty()
                        || String.valueOf(o.getOrderNumber()).toLowerCase(Locale.ROOT).contains(q)
                        || String.valueOf(o.getCustomerName()).toLowerCase(Locale.ROOT).contains(q)
                        || String.valueOf(o.getCustomerEmail()).toLowerCase(Locale.ROOT).contains(q))
                .toList();
        shown.set(filtered);

        int pages = Math.max(1, (filtered.size() + ORDER_PAGE_SIZE - 1) / ORDER_PAGE_SIZE);
        orderPage = Math.min(orderPage, pages - 1);
        int from = orderPage * ORDER_PAGE_SIZE;
        int to = Math.min(filtered.size(), from + ORDER_PAGE_SIZE);

        results.removeAll();
        if (filtered.isEmpty()) {
            Paragraph none = new Paragraph("No orders match these filters.");
            none.addClassName("muted");
            results.add(none);
            return;
        }
        List<CustomerOrder> page = filtered.subList(from, to);
        Grid<CustomerOrder> g = styledGrid();
        g.addColumn(CustomerOrder::getOrderNumber).setHeader("Order").setAutoWidth(true);
        g.addColumn(CustomerOrder::getCustomerName).setHeader("Customer");
        g.addColumn(o -> kes(o.getTotal())).setHeader("Total").setAutoWidth(true);
        g.addComponentColumn(o -> Ui.statusPill(o.getStatus())).setHeader("Payment").setAutoWidth(true);
        g.addComponentColumn(Ui::deliveryPill).setHeader("Delivery").setAutoWidth(true);
        g.addColumn(o -> o.getAssignedTo() == null ? "" : shortName(o.getAssignedTo())).setHeader("Delivery person").setAutoWidth(true);
        g.addColumn(o -> DATE.format(o.getCreatedAt())).setHeader("Placed").setAutoWidth(true);
        g.addComponentColumn(this::orderActions).setHeader("Manage").setAutoWidth(true);
        g.setItems(page);
        Div gridWrap = new Div(g);
        gridWrap.addClassName("admin-grid-wrap");

        Div cards = new Div();
        cards.addClassName("admin-card-list");
        page.forEach(o -> cards.add(orderCard(o)));

        Span count = new Span("Showing " + (from + 1) + "\u2013" + to + " of " + filtered.size() + " order" + (filtered.size() == 1 ? "" : "s"));
        count.addClassName("muted");
        Div footer = new Div(count);
        footer.addClassName("admin-list-footer");
        if (pages > 1) footer.add(pager(orderPage, pages, p -> { orderPage = p; renderOrders(inRange, chips, results, shown); }));
        results.add(gridWrap, cards, footer);
    }

    /** Phone layout of one order: who and when on the left, the total on the right, then the statuses and a full-width button. */
    private Component orderCard(CustomerOrder o) {
        Span number = new Span(o.getOrderNumber() + " \u00b7 " + o.getCustomerName());
        number.addClassName("aoc-number");
        Span placed = new Span("Placed: " + DATE.format(o.getCreatedAt()));
        placed.addClassName("muted");
        Div left = new Div(number, placed);
        left.addClassName("aoc-left");
        Span totalLabel = new Span("Total");
        totalLabel.addClassName("muted");
        Span total = new Span(kes(o.getTotal()));
        total.addClassName("aoc-total");
        Div right = new Div(totalLabel, total);
        right.addClassName("aoc-right");
        Div top = new Div(left, right);
        top.addClassName("aoc-top");

        Span payLabel = new Span("Payment:");
        payLabel.addClassName("muted");
        Div statuses = new Div(payLabel, Ui.statusPill(o.getStatus()));
        statuses.addClassName("aoc-line");
        if (o.getStatus() == OrderStatus.PAID) {   // delivery only means something once the order is paid
            Span deliveryLabel = new Span("\u00b7 Delivery:");
            deliveryLabel.addClassName("muted");
            statuses.add(deliveryLabel, Ui.deliveryPill(o));
        }
        Div card = new Div(top, statuses);
        if (o.getAssignedTo() != null) {
            Span courier = new Span("Courier: " + shortName(o.getAssignedTo()));
            courier.addClassName("muted");
            card.add(courier);
        }
        card.add(orderActions(o, true));
        card.addClassName("admin-order-card");
        return card;
    }

    /** Downloads the orders that match the current filters (not just the visible page) as a spreadsheet-ready CSV. */
    private Component exportOrdersButton(AtomicReference<List<CustomerOrder>> shown) {
        StreamResource csv = new StreamResource("orders.csv", () -> {
            StringBuilder sb = new StringBuilder("\uFEFFOrder,Customer,Email,Total (KES),Payment,Delivery,Delivery person,Placed\n");
            for (CustomerOrder o : shown.get()) {
                boolean paid = o.getStatus() == OrderStatus.PAID;
                sb.append(csvCell(o.getOrderNumber())).append(',').append(csvCell(o.getCustomerName())).append(',')
                  .append(csvCell(o.getCustomerEmail())).append(',').append(o.getTotal()).append(',')
                  .append(csvCell(readable(o.getStatus()))).append(',')
                  .append(csvCell(paid ? readable(o.getFulfilment()) : "")).append(',')
                  .append(csvCell(o.getAssignedTo() == null ? "" : o.getAssignedTo())).append(',')
                  .append(csvCell(DATE.format(o.getCreatedAt()))).append('\n');
            }
            return new ByteArrayInputStream(sb.toString().getBytes(StandardCharsets.UTF_8));
        });
        Button b = new Button("Export CSV", VaadinIcon.DOWNLOAD_ALT.create());
        Anchor a = new Anchor(csv, "");
        a.getElement().setAttribute("download", true);
        a.add(b);
        a.addClassName("admin-export");
        return a;
    }

    /** NOT_DISPATCHED becomes "Not dispatched". */
    private static String readable(Enum<?> e) {
        if (e == null) return "";
        String t = e.name().toLowerCase(Locale.ROOT).replace('_', ' ');
        return Character.toUpperCase(t.charAt(0)) + t.substring(1);
    }

    private Component orderActions(CustomerOrder o) { return orderActions(o, false); }

    /** The row of buttons for an order; on a phone card the first one reads "View details" with an arrow. */
    private Component orderActions(CustomerOrder o, boolean onCard) {
        Button details = onCard
                ? new Button("View details", VaadinIcon.ARROW_RIGHT.create(), e -> orderDetails(o.getOrderNumber()))
                : new Button("Details", e -> orderDetails(o.getOrderNumber()));
        if (onCard) details.setIconAfterText(true);
        details.addThemeVariants(ButtonVariant.LUMO_TERTIARY, ButtonVariant.LUMO_SMALL);
        details.addClassName("order-details-btn");
        HorizontalLayout row = new HorizontalLayout(details);
        row.addClassName("order-actions");
        row.setAlignItems(FlexComponent.Alignment.CENTER);
        row.setSpacing(false);

        if (o.getStatus() == OrderStatus.PENDING_PAYMENT) {
            Button cancel = new Button("Cancel order", e -> {
                try {
                    AdminAccount me = requireAdmin("Orders");
                    orderService.cancelPending(o.getOrderNumber(), me.getEmail());
                    refresh();
                    Notification.show("Order cancelled and its stock released");
                } catch (Exception ex) { fail(ex); }
            });
            cancel.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_ERROR);
            row.add(cancel);
        } else if (OrderFilter.TO_DISPATCH.matches(o)) {
            Button dispatch = new Button("Dispatch", VaadinIcon.TRUCK.create(), e -> dispatchDialog(o, this::refresh));
            dispatch.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_PRIMARY);
            row.add(dispatch);
        }
        return row;
    }

    private static String shortName(String email) {
        int at = email.indexOf('@');
        return at > 0 ? email.substring(0, at) : email;
    }

    private static DatePicker datePicker(String label, LocalDate value, LocalDate max, boolean clearable) {
        DatePicker p = new DatePicker(label);
        p.setLocale(Locale.UK);                 // dd/mm/yyyy
        p.setMax(max);
        p.setClearButtonVisible(clearable);
        p.setValue(value);
        return p;
    }

    private static Button quickButton(String text, Runnable action) {
        Button b = new Button(text, e -> action.run());
        b.addThemeVariants(ButtonVariant.LUMO_TERTIARY);
        return b;
    }

    private Grid<CustomerOrder> orderGrid(boolean actions) {
        Grid<CustomerOrder> g = styledGrid();
        g.addColumn(CustomerOrder::getOrderNumber).setHeader("Order").setAutoWidth(true);
        g.addColumn(CustomerOrder::getCustomerName).setHeader("Customer");
        if (actions) g.addColumn(CustomerOrder::getCustomerEmail).setHeader("Email");
        g.addColumn(o -> kes(o.getTotal())).setHeader("Total").setAutoWidth(true);
        g.addComponentColumn(o -> Ui.statusPill(o.getStatus())).setHeader("Status").setAutoWidth(true);
        g.addColumn(o -> DATE.format(o.getCreatedAt())).setHeader("Placed").setAutoWidth(true);
        g.addComponentColumn(o -> {
            Button details = new Button("Details", e -> orderDetails(o.getOrderNumber()));
            details.addThemeVariants(ButtonVariant.LUMO_TERTIARY, ButtonVariant.LUMO_SMALL);
            if (!actions) return details;
            if (o.getStatus() != OrderStatus.PENDING_PAYMENT) return details;
            Button cancel = new Button("Cancel order", e -> {
                try {
                    AdminAccount me = requireAdmin("Orders");
                    orderService.cancelPending(o.getOrderNumber(), me.getEmail());
                    refresh();
                    Notification.show("Order cancelled and its stock released");
                } catch (Exception ex) { fail(ex); }
            });
            cancel.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_ERROR);
            HorizontalLayout row = new HorizontalLayout(details, cancel);
            row.setAlignItems(FlexComponent.Alignment.CENTER);
            return row;
        }).setHeader(actions ? "Manage" : "").setAutoWidth(true);
        g.setItems(orders.findAllWithItems().stream()
                .sorted(Comparator.comparing(CustomerOrder::getCreatedAt).reversed()).toList());
        return g;
    }

    private void orderDetails(String orderNumber) {
        CustomerOrder o;
        AdminAccount me;
        try {
            o = orderService.details(orderNumber);
            me = auth.currentAdmin().orElseThrow(() -> new SecurityException("Your administrator access has ended."));
        } catch (Exception ex) { fail(ex); return; }

        Dialog d = new Dialog();
        d.setHeaderTitle("Order " + o.getOrderNumber());
        VerticalLayout v = new VerticalLayout(
                new Paragraph(o.getCustomerName() + " · " + o.getCustomerEmail()),
                new Paragraph(o.getContactPhone()),
                new Paragraph(o.getDeliveryAddress() + ", " + o.getDeliveryTown() + ", " + o.getDeliveryCounty()));
        if (o.getDeliveryNotes() != null) v.add(new Paragraph("Customer note: " + o.getDeliveryNotes()));
        for (OrderItem i : o.getItems())
            v.add(new Paragraph(i.getQuantity() + " × " + i.getProductName() + " — " + kes(i.getUnitPrice() * i.getQuantity())));
        v.add(new H3("Total: " + kes(o.getTotal())), new HorizontalLayout(Ui.statusPill(o.getStatus()), Ui.deliveryPill(o)));

        if (o.getStatus() == OrderStatus.PAID) {
            if (o.getAssignedTo() != null)
                v.add(new Paragraph("Delivery person: " + o.getAssignedTo()
                        + (o.getDispatchedAt() == null ? "" : " · sent out " + DATE.format(o.getDispatchedAt()))));
            if (o.getFulfilment() == FulfilmentStatus.DELIVERED || o.getFulfilment() == FulfilmentStatus.DELIVERY_FAILED) {
                v.add(new Paragraph(o.getFulfilment().label() + " " + (o.getDeliveryUpdatedAt() == null ? "" : DATE.format(o.getDeliveryUpdatedAt()))
                        + " · recorded by " + o.getDeliveryUpdatedBy()
                        + (o.getDeliveryNote() == null ? "" : " — " + o.getDeliveryNote())));
            }
            if (o.isRefunded()) {
                v.add(new Paragraph("Refunded " + kes(o.getRefundAmountValue()) + " on " + DATE.format(o.getRefundedAt())
                        + " by " + o.getRefundedBy() + " — " + o.getRefundReason()));
            }
        }
        if (o.getStatus() == OrderStatus.PAID && !o.isRefunded() && o.getFulfilment() != FulfilmentStatus.DELIVERED)
            v.add(WhatsApp.chips(o.getContactPhone(), WhatsApp.forOrderManager(o, shop)));   // click-to-chat: opens WhatsApp on this phone
        d.add(v);

        Runnable done = () -> { d.close(); refresh(); };
        d.getFooter().add(new Button("Close", e -> d.close()));
        boolean paid = o.getStatus() == OrderStatus.PAID && !o.isRefunded();
        FulfilmentStatus f = o.getFulfilment();
        if (paid && me.getRole().canManageOrders()) {
            if (f == FulfilmentStatus.OUT_FOR_DELIVERY) {
                Button delivered = new Button("Mark delivered", e -> DeliveryDialogs.delivered(o, () -> auth.currentAdmin().orElse(null), orderService, done));
                delivered.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
                Button failed = new Button("Delivery failed", e -> DeliveryDialogs.failed(o, () -> auth.currentAdmin().orElse(null), orderService, done));
                failed.addThemeVariants(ButtonVariant.LUMO_ERROR);
                Button reassign = new Button("Reassign", e -> dispatchDialog(o, done));
                d.getFooter().add(reassign, failed, delivered);
            } else if (f != FulfilmentStatus.DELIVERED) {
                Button dispatch = new Button(f == FulfilmentStatus.DELIVERY_FAILED ? "Send out again" : "Dispatch",
                        VaadinIcon.TRUCK.create(), e -> dispatchDialog(o, done));
                dispatch.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
                d.getFooter().add(dispatch);
            }
        }
        if (paid && me.getRole().canRefund() && f != FulfilmentStatus.OUT_FOR_DELIVERY) {
            Button refund = new Button("Refund…", e -> refundDialog(o, done));
            refund.addThemeVariants(ButtonVariant.LUMO_ERROR);
            d.getFooter().add(refund);
        }
        d.open();
    }

    private void dispatchDialog(CustomerOrder o, Runnable done) {
        Dialog d = new Dialog();
        d.setHeaderTitle("Dispatch " + o.getOrderNumber());
        List<AdminAccount> people = orderService.deliveryPeople();
        ComboBox<AdminAccount> who = new ComboBox<>("Delivery person");
        who.setItems(people);
        who.setItemLabelGenerator(a -> a.getEmail() + (a.getRole() == AdminRole.DELIVERY ? "" : " (" + a.getRole() + ")"));
        who.setWidthFull();
        if (o.getAssignedTo() != null)
            people.stream().filter(a -> a.getEmail().equalsIgnoreCase(o.getAssignedTo())).findFirst().ifPresent(who::setValue);
        Paragraph where = new Paragraph("Deliver to " + o.getCustomerName() + ", " + o.getDeliveryTown() + ", " + o.getDeliveryCounty()
                + ". They will see it under My deliveries.");
        where.addClassName("muted");
        d.add(who, where);
        if (people.isEmpty()) {
            Paragraph none = new Paragraph("There is nobody to assign yet. A super administrator can add a delivery person under Administrators (role: Delivery).");
            none.addClassName("muted");
            d.add(none);
        }
        Button confirm = new Button("Send out for delivery", VaadinIcon.TRUCK.create(), e -> {
            try {
                orderService.dispatch(requireAdmin("Orders"), o.getOrderNumber(), who.getValue() == null ? null : who.getValue().getEmail());
                d.close();
                Notification.show("Order sent out for delivery");
                done.run();
            } catch (Exception ex) { fail(ex); }
        });
        confirm.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        d.getFooter().add(new Button("Cancel", e -> d.close()), confirm);
        d.open();
    }

    private void refundDialog(CustomerOrder o, Runnable done) {
        Dialog d = new Dialog();
        d.setHeaderTitle("Refund " + o.getOrderNumber());
        NumberField amount = new NumberField("Amount to refund (KES)");
        amount.setValue((double) o.getTotal());
        amount.setMin(1);
        amount.setMax(o.getTotal());
        amount.setStep(1);
        amount.setWidthFull();
        TextField reason = new TextField("Reason");
        reason.setWidthFull();
        reason.setMaxLength(200);
        Checkbox restock = new Checkbox("The goods are back in the shop: return them to stock");
        restock.setValue(o.getFulfilment() != FulfilmentStatus.DELIVERED);
        Paragraph warn = new Paragraph("This only records the refund so your sales figures stay right. Return the money to the customer "
                + "in Pesapal or by M-Pesa first. It cannot be undone.");
        warn.addClassName("muted");
        d.add(new VerticalLayout(amount, reason, restock, warn));
        Button confirm = new Button("Record refund", e -> {
            try {
                if (amount.getValue() == null) throw new IllegalArgumentException("Enter the amount refunded.");
                orderService.refund(requireAdmin("Orders"), o.getOrderNumber(), Math.round(amount.getValue()), reason.getValue(), restock.getValue());
                d.close();
                Notification.show("Refund recorded");
                done.run();
            } catch (Exception ex) { fail(ex); }
        });
        confirm.addThemeVariants(ButtonVariant.LUMO_PRIMARY, ButtonVariant.LUMO_ERROR);
        d.getFooter().add(new Button("Cancel", e -> d.close()), confirm);
        d.open();
    }

    // ------------------------------------------------------------------ shop sales

    private void shopSalesPanel() {
        AdminAccount me = auth.currentAdmin().orElseThrow();
        LocalDate today = LocalDate.now(SalesReportService.SHOP_ZONE);
        if (salesFrom == null || salesTo == null) { salesFrom = today; salesTo = today; }

        // ---- which days
        DatePicker fromPicker = datePicker("From", salesFrom, today, false);
        DatePicker toPicker = datePicker("To", salesTo, today, false);
        fromPicker.addValueChangeListener(e -> {
            if (e.getValue() == null) return;
            salesFrom = e.getValue();
            if (salesTo.isBefore(salesFrom)) salesTo = salesFrom;
            refresh();
        });
        toPicker.addValueChangeListener(e -> {
            if (e.getValue() == null) return;
            salesTo = e.getValue();
            if (salesFrom.isAfter(salesTo)) salesFrom = salesTo;
            refresh();
        });
        Div dates = new Div(fromPicker, toPicker,
                quickButton("Today", () -> setSalesRange(today, today)),
                quickButton("Yesterday", () -> setSalesRange(today.minusDays(1), today.minusDays(1))),
                quickButton("Last 7 days", () -> setSalesRange(today.minusDays(6), today)));
        dates.addClassName("date-tools");

        // ---- what to expect
        var takings = reports.shopTakings(salesFrom, salesTo);
        var online = reports.onlineTakings(salesFrom, salesTo);

        Div cash = metric("Cash to expect", kes(takings.cash()),
                takings.of(PaymentMethod.CASH).count() + " cash sale(s) · should be in the till", VaadinIcon.CASH);
        cash.addClassName("takings-cash");
        Div mpesa = metric("M-Pesa", kes(takings.mpesa()),
                takings.of(PaymentMethod.MPESA).count() + " payment(s) · check against M-Pesa", VaadinIcon.MOBILE);
        Div cardTotal = metric("Card", kes(takings.card()),
                takings.of(PaymentMethod.CARD).count() + " payment(s) · check against the card terminal", VaadinIcon.CREDIT_CARD);
        Div total = metric("Total taken in shop", kes(takings.total()), takings.count() + " sale(s)", VaadinIcon.WALLET);
        Div takingsRow = new Div(cash, mpesa, cardTotal, total);
        takingsRow.addClassName("takings-row");

        String period = salesFrom.equals(salesTo) ? DAY.format(salesFrom) : DAY.format(salesFrom) + " to " + DAY.format(salesTo);
        StringBuilder noteText = new StringBuilder(period + ". Voided sales are not counted");
        if (takings.voidedCount() > 0) noteText.append(" (").append(takings.voidedCount()).append(" voided, ").append(kes(takings.voidedAmount())).append(")");
        noteText.append(". Cash is what the till took; it does not include any opening float you keep in the drawer.");
        Paragraph note = new Paragraph(noteText.toString());
        note.addClassName("muted-line");
        panel.add(dates, takingsRow, note);

        // ---- who should hand in what
        if (!takings.byCashier().isEmpty()) {
            Grid<SalesReportService.CashierTakings> cg = styledGrid();
            cg.addColumn(SalesReportService.CashierTakings::cashier).setHeader("Cashier").setFlexGrow(1);
            cg.addColumn(c -> kes(c.cash())).setHeader("Cash to hand in").setAutoWidth(true);
            cg.addColumn(c -> kes(c.mpesa())).setHeader("M-Pesa").setAutoWidth(true);
            cg.addColumn(c -> kes(c.card())).setHeader("Card").setAutoWidth(true);
            cg.addColumn(c -> kes(c.total())).setHeader("Total").setAutoWidth(true);
            cg.addColumn(SalesReportService.CashierTakings::count).setHeader("Sales").setAutoWidth(true);
            cg.setItems(takings.byCashier());
            panel.add(card(cardHead("By cashier", null), cg));
        }

        // ---- online money, shown apart so it is never mistaken for till cash
        panel.add(callout("Online orders in the same days (paid through Pesapal, not in the till): "
                + kes(online.paid()) + " from " + online.paidCount() + " order(s), refunds " + kes(online.refunded())
                + (online.refundedCount() == 0 ? "" : " on " + online.refundedCount() + " order(s)") + ", net " + kes(online.net()) + "."));

        // ---- the sales themselves
        List<PosSale> sales = posSales.findTop500ByCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtDesc(
                SalesReportService.startOfDay(salesFrom), SalesReportService.endOfDay(salesTo));
        AtomicReference<List<PosSale>> shown = new AtomicReference<>(List.of());
        if (me.getRole().canSell())
            headerActions.add(primary("New POS sale", VaadinIcon.PLUS, e -> UI.getCurrent().navigate(PosView.class)));
        headerActions.add(csvButton("Export report", "shop-sales.csv", () -> {
            StringBuilder sb = new StringBuilder("Receipt,Sold,Cashier,Paid by,Total (KES),Status\n");
            for (PosSale x : shown.get())
                sb.append(csvCell(x.getReceiptNumber())).append(',').append(csvCell(DATE.format(x.getCreatedAt()))).append(',')
                  .append(csvCell(x.getSoldBy())).append(',').append(csvCell(x.getPaymentMethod().label())).append(',')
                  .append(x.getTotal()).append(',').append(x.getStatus() == PosSale.Status.COMPLETED ? "Completed" : "Voided").append('\n');
            return sb.toString();
        }));

        Div chips = new Div();
        chips.addClassName("filter-chips");
        Div results = new Div();
        TextField search = searchField("Search receipt, cashier or customer");
        search.setValue(salesQuery);
        Runnable render = () -> renderSales(sales, chips, results, shown, me);
        search.addValueChangeListener(e -> { salesQuery = e.getValue() == null ? "" : e.getValue().trim(); salesPage = 0; render.run(); });
        Div tools = new Div(search);
        tools.addClassName("admin-tools");

        Div listCard = card(cardHead("Sales", null), chips, tools, results);
        String foot = "Make sales from Point of sale in the account menu."
                + (sales.size() >= 500 ? " Showing the newest 500 sales in these days; the totals above count all of them." : "");
        Paragraph footNote = new Paragraph(foot);
        footNote.addClassName("muted");
        listCard.add(footNote);
        panel.add(listCard);
        render.run();
    }

    private void renderSales(List<PosSale> sales, Div chips, Div results, AtomicReference<List<PosSale>> shown, AdminAccount me) {
        chips.removeAll();
        for (SalesFilter f : SalesFilter.values()) {
            long n = sales.stream().filter(f::matches).count();
            chips.add(filterChip(f.label, n, f == salesFilter, () -> {
                salesFilter = f;
                salesPage = 0;
                renderSales(sales, chips, results, shown, me);
            }));
        }
        String q = salesQuery.toLowerCase(Locale.ROOT);
        List<PosSale> filtered = sales.stream()
                .filter(salesFilter::matches)
                .filter(x -> q.isEmpty()
                        || String.valueOf(x.getReceiptNumber()).toLowerCase(Locale.ROOT).contains(q)
                        || String.valueOf(x.getSoldBy()).toLowerCase(Locale.ROOT).contains(q)
                        || String.valueOf(x.getCustomerName()).toLowerCase(Locale.ROOT).contains(q)
                        || String.valueOf(x.getCustomerPhone()).toLowerCase(Locale.ROOT).contains(q))
                .toList();
        shown.set(filtered);

        int pages = Math.max(1, (filtered.size() + PRODUCT_PAGE_SIZE - 1) / PRODUCT_PAGE_SIZE);
        salesPage = Math.min(salesPage, pages - 1);
        int from = salesPage * PRODUCT_PAGE_SIZE;
        int to = Math.min(filtered.size(), from + PRODUCT_PAGE_SIZE);

        results.removeAll();
        if (filtered.isEmpty()) {
            Paragraph none = new Paragraph("No sales match these filters.");
            none.addClassName("muted");
            results.add(none);
            return;
        }
        List<PosSale> page = filtered.subList(from, to);
        Grid<PosSale> g = styledGrid();
        g.addColumn(PosSale::getReceiptNumber).setHeader("Receipt").setAutoWidth(true);
        g.addColumn(x -> DATE.format(x.getCreatedAt())).setHeader("Sold").setAutoWidth(true);
        g.addColumn(x -> shortName(x.getSoldBy())).setHeader("Cashier");
        g.addColumn(x -> x.getPaymentMethod().label()).setHeader("Paid by");
        g.addColumn(x -> kes(x.getTotal())).setHeader("Total").setAutoWidth(true);
        g.addComponentColumn(x -> x.getStatus() == PosSale.Status.COMPLETED
                ? pill("Completed", "pill-green") : pill("Voided", "pill-grey")).setHeader("Status");
        g.addComponentColumn(x -> {
            Button details = new Button("Details", e -> saleDetails(x.getReceiptNumber(), me));
            details.addThemeVariants(ButtonVariant.LUMO_SMALL);
            return details;
        }).setHeader("").setAutoWidth(true);
        g.setItems(page);
        Div gridWrap = new Div(g);
        gridWrap.addClassName("admin-grid-wrap");

        Div cards = new Div();
        cards.addClassName("admin-card-list");
        for (PosSale x : page) {
            Span number = new Span(x.getReceiptNumber());
            number.addClassName("aoc-number");
            Div top = new Div(number, x.getStatus() == PosSale.Status.COMPLETED ? pill("Completed", "pill-green") : pill("Voided", "pill-grey"));
            top.addClassName("aoc-top");
            Span total = new Span(kes(x.getTotal()));
            total.addClassName("aoc-total");
            Div line = new Div(total, new Span(x.getPaymentMethod().label()));
            line.addClassName("aoc-line");
            Span meta = new Span(DATE.format(x.getCreatedAt()) + " \u00b7 " + shortName(x.getSoldBy()));
            meta.addClassName("muted");
            Button details = new Button("Details", e -> saleDetails(x.getReceiptNumber(), me));
            details.addThemeVariants(ButtonVariant.LUMO_SMALL);
            Div card = new Div(top, line, meta, details);
            card.addClassName("admin-order-card");
            cards.add(card);
        }
        results.add(gridWrap, cards, listFooter(from, to, filtered.size(), "sale", salesPage, pages,
                p -> { salesPage = p; renderSales(sales, chips, results, shown, me); }));
    }

    private void setSalesRange(LocalDate from, LocalDate to) {
        salesFrom = from;
        salesTo = to;
        refresh();
    }

    private void saleDetails(String receiptNumber, AdminAccount me) {
        PosSale s = pos.receipt(receiptNumber);
        Dialog d = new Dialog();
        d.setHeaderTitle("Receipt " + s.getReceiptNumber());
        VerticalLayout v = new VerticalLayout(
                new Paragraph(DATE.format(s.getCreatedAt()) + " · sold by " + s.getSoldBy()),
                new Paragraph("Paid by " + s.getPaymentMethod().label()
                        + (s.getPaymentReference() == null ? "" : " (" + s.getPaymentReference() + ")")));
        if (s.getCustomerName() != null || s.getCustomerPhone() != null)
            v.add(new Paragraph("Customer: " + (s.getCustomerName() == null ? "" : s.getCustomerName() + " ")
                    + (s.getCustomerPhone() == null ? "" : s.getCustomerPhone())));
        for (PosSaleItem i : s.getItems())
            v.add(new Paragraph(i.getQuantity() + " × " + i.getProductName() + " — " + kes(i.getLineTotal())));
        if (s.getDiscount() > 0) v.add(new Paragraph("Discount: −" + kes(s.getDiscount())));
        v.add(new H3("Total: " + kes(s.getTotal())));
        if (s.getStatus() == PosSale.Status.VOIDED) {
            v.add(pill("Voided", "pill-grey"), new Paragraph("Voided by " + s.getVoidedBy() + " — " + s.getVoidReason()));
        }
        d.add(v);
        Button close = new Button("Close", e -> d.close());
        d.getFooter().add(close);
        if (s.getStatus() == PosSale.Status.COMPLETED && me.getRole().canVoidSales()) {
            Button voidBtn = new Button("Void sale", e -> {
                TextField reason = new TextField("Reason for voiding");
                reason.setWidthFull();
                Dialog c = new Dialog();
                c.setHeaderTitle("Void " + s.getReceiptNumber() + "?");
                c.add(new Paragraph("The goods go back into stock and the sale stops counting as revenue. Refund the customer separately."), reason);
                Button confirm = new Button("Void sale", ev -> {
                    try {
                        pos.voidSale(requireAdmin("Shop sales"), s.getReceiptNumber(), reason.getValue());
                        c.close();
                        d.close();
                        refresh();
                        Notification.show("Sale voided and stock restored");
                    } catch (Exception ex) { fail(ex); }
                });
                confirm.addThemeVariants(ButtonVariant.LUMO_PRIMARY, ButtonVariant.LUMO_ERROR);
                c.getFooter().add(new Button("Keep sale", ev -> c.close()), confirm);
                c.open();
            });
            voidBtn.addThemeVariants(ButtonVariant.LUMO_ERROR);
            d.getFooter().add(voidBtn);
        }
        d.open();
    }

    // ------------------------------------------------------------------ administrators

    private void adminsPanel() {
        AdminAccount me = auth.currentAdmin().orElseThrow();
        boolean owner = me.getRole() == AdminRole.SUPER_ADMIN;
        panel.add(callout("Signed in as " + me.getEmail() + " \u00b7 " + me.getRole().name()));

        if (owner) {
            EmailField email = new EmailField("Google account email");
            email.setPlaceholder("e.g. name@company.com");
            ComboBox<AdminRole> role = new ComboBox<>("Role");
            role.setItems(AdminRole.ADMIN, AdminRole.PRODUCT_MANAGER, AdminRole.ORDER_MANAGER, AdminRole.CASHIER, AdminRole.DELIVERY);
            role.setValue(AdminRole.ADMIN);
            Button invite = primary("Add administrator", VaadinIcon.PLUS, e -> {
                try {
                    access.invite(requireAdmin("Administrators"), email.getValue(), role.getValue());
                    Notification.show("Administrator added");
                    refresh();
                } catch (Exception ex) {
                    fail(ex);
                }
            });
            Div form = new Div(email, role, invite);
            form.addClassName("invite-form");
            Paragraph sub = new Paragraph("Grant store management permissions to a team member.");
            sub.addClassName("muted");
            panel.add(card(cardHead("Add new administrator", null), sub, form));
        }

        List<AdminAccount> list = admins.findAllByOrderByEmailAsc();
        Grid<AdminAccount> g = styledGrid();
        g.addComponentColumn(a -> emailCell(a, me)).setHeader("Email").setFlexGrow(1);
        g.addComponentColumn(AdminView::roleTag).setHeader("Role").setAutoWidth(true);
        g.addComponentColumn(a -> a.isEnabled() ? pill("Enabled", "pill-green") : pill("Disabled", "pill-grey")).setHeader("Status");
        g.addColumn(a -> a.getLastLoginAt() == null ? "Never" : DATE.format(a.getLastLoginAt())).setHeader("Last login");
        if (owner) g.addComponentColumn(a -> adminActions(a, me)).setHeader("Actions").setAutoWidth(true);
        g.setItems(list);
        Div gridWrap = new Div(g);
        gridWrap.addClassName("admin-grid-wrap");

        Div cards = new Div();
        cards.addClassName("admin-card-list");
        for (AdminAccount a : list) {
            Div top = new Div(emailCell(a, me), a.isEnabled() ? pill("Enabled", "pill-green") : pill("Disabled", "pill-grey"));
            top.addClassName("aoc-top");
            Span login = new Span("Last login: " + (a.getLastLoginAt() == null ? "never" : DATE.format(a.getLastLoginAt())));
            login.addClassName("muted");
            Div card = new Div(top, roleTag(a), login);
            if (owner) card.add(adminActions(a, me));
            card.addClassName("admin-order-card");
            cards.add(card);
        }
        panel.add(card(gridWrap, cards));
    }

    private static Component emailCell(AdminAccount a, AdminAccount me) {
        Span e = new Span(a.getEmail());
        Div d = new Div(e);
        d.addClassName("email-cell");
        if (a.getId().equals(me.getId())) {
            Span you = new Span("You");
            you.addClassName("you-badge");
            d.add(you);
        }
        return d;
    }

    private static Span roleTag(AdminAccount a) {
        Span t = new Span(a.getRole().name());
        t.addClassName("role-tag");
        return t;
    }

    private Component adminActions(AdminAccount a, AdminAccount me) {
        boolean self = a.getId().equals(me.getId());
        Button role = new Button("Change role", VaadinIcon.EDIT.create(), e -> changeRoleDialog(a));
        Button toggle = new Button(a.isEnabled() ? "Disable" : "Enable", e -> {
            try {
                access.setEnabled(requireAdmin("Administrators"), a.getId(), !a.isEnabled());
                refresh();
            } catch (Exception ex) { fail(ex); }
        });
        Button delete = new Button("Delete", VaadinIcon.TRASH.create(), e -> deleteAdminDialog(a));
        for (Button b : List.of(role, toggle, delete)) {
            b.addThemeVariants(ButtonVariant.LUMO_SMALL);
            b.setEnabled(!self);   // you can't change, disable or delete yourself
        }
        delete.addThemeVariants(ButtonVariant.LUMO_TERTIARY, ButtonVariant.LUMO_ERROR);
        Div h = new Div(role, toggle, delete);
        h.addClassName("row-actions");
        return h;
    }

    private void changeRoleDialog(AdminAccount target) {
        Dialog d = new Dialog();
        d.setHeaderTitle("Change role: " + target.getEmail());
        ComboBox<AdminRole> role = new ComboBox<>("Role");
        role.setItems(AdminRole.values());
        role.setValue(target.getRole());
        role.setWidthFull();
        Paragraph help = new Paragraph("Super admin: everything, including managing administrators. Admin: catalogue, orders, shop sales and the till. "
                + "Product manager: products, categories and inventory. Order manager: orders (including sending them out for delivery) and shop sales. "
                + "Cashier: the till only. Delivery: only the orders assigned to them, to record delivered or failed. "
                + "The change applies on their next click.");
        help.addClassName("muted");
        d.add(role, help);
        Button save = new Button("Save role", e -> {
            try {
                access.changeRole(requireAdmin("Administrators"), target.getId(), role.getValue());
                d.close();
                refresh();
                Notification.show("Role updated");
            } catch (Exception ex) { fail(ex); }
        });
        save.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        d.getFooter().add(new Button("Cancel", e -> d.close()), save);
        d.open();
    }

    private void deleteAdminDialog(AdminAccount target) {
        Dialog d = new Dialog();
        d.setHeaderTitle("Delete " + target.getEmail() + "?");
        d.add(new Paragraph("This removes the account permanently and they lose access immediately. "
                + "Orders and sales they handled are kept. To keep the account but block access, use Disable instead."));
        Button confirm = new Button("Delete permanently", e -> {
            try {
                access.delete(requireAdmin("Administrators"), target.getId());
                d.close();
                refresh();
                Notification.show("Administrator deleted");
            } catch (Exception ex) { fail(ex); }
        });
        confirm.addThemeVariants(ButtonVariant.LUMO_PRIMARY, ButtonVariant.LUMO_ERROR);
        d.getFooter().add(new Button("Cancel", e -> d.close()), confirm);
        d.open();
    }
}