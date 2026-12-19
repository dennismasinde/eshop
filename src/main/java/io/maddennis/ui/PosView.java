package io.maddennis.ui;

import com.vaadin.flow.component.Component;
import io.maddennis.auth.ShopUser;
import com.vaadin.flow.component.html.Image;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.grid.GridVariant;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H1;
import com.vaadin.flow.component.html.H3;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.textfield.IntegerField;
import com.vaadin.flow.component.textfield.NumberField;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.data.value.ValueChangeMode;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.router.BeforeEnterObserver;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import io.maddennis.ShopConfig;
import io.maddennis.auth.AdminAccount;
import io.maddennis.auth.AuthService;
import io.maddennis.catalog.Product;
import io.maddennis.catalog.ProductRepository;
import io.maddennis.sales.PaymentMethod;
import io.maddennis.sales.PosSale;
import io.maddennis.sales.PosSaleItem;
import io.maddennis.sales.PosService;
import org.springframework.data.domain.Sort;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Point of sale for the shop counter: find products, build a basket, take payment
 * (cash, M-Pesa or card) and print a receipt. Stock is shared with the website.
 */
@Route(value = "pos", layout = MainLayout.class)
@PageTitle("Point of sale")
public class PosView extends Div implements BeforeEnterObserver {

    private static final DateTimeFormatter DATE =
            DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm").withZone(ZoneId.of("Africa/Nairobi"));

    private record Row(Product product, int qty) {}

    private final AuthService auth;
    private final ProductRepository products;
    private final PosService pos;
    private final ShopConfig shop;

    private final Map<Long, Integer> basket = new LinkedHashMap<>();
    private final Map<Long, Product> known = new HashMap<>();

    private final TextField search = new TextField();
    private final Grid<Product> results = new Grid<>();
    private final Grid<Row> basketGrid = new Grid<>();
    private final NumberField discount = new NumberField("Discount (KES)");
    private final ComboBox<PaymentMethod> method = new ComboBox<>("Payment method");
    private final TextField reference = new TextField();
    private final TextField customerName = new TextField("Customer name (optional)");
    private final TextField customerPhone = new TextField("Customer phone (optional)");
    private final Span subtotalText = new Span();
    private final Span totalText = new Span();
    private final Button complete = new Button("Complete sale", VaadinIcon.CHECK.create());

    private String posCategory;                          // category label; null = all
    private final Div categoryChips = new Div();
    private final Div resultCards = new Div();           // phones: one row per product
    private final Div basketCards = new Div();           // phones: one card per basket line
    private final Paragraph emptyBasket = new Paragraph("Basket is empty. Add products to start a sale.");
    private final Button emptyButton = new Button("Empty basket");
    private final Span itemCount = new Span();
    private final Span discountText = new Span();
    private final Span barText = new Span();
    private final Span productsTabCount = new Span();
    private final Span basketTabCount = new Span();
    private final Div productsTab = new Div();
    private final Div basketTab = new Div();
    private final Div cartBar = new Div();               // phones: items, total and "View basket"
    private final Div grid = new Div();                  // the two panes; phones show one at a time

    public PosView(AuthService auth, ProductRepository products, PosService pos, ShopConfig shop) {
        this.auth = auth;
        this.products = products;
        this.pos = pos;
        this.shop = shop;
        addClassNames("page", "pos-shell");

        // ---- left: product finder
        search.setPlaceholder("Search products or brands");
        search.setPrefixComponent(VaadinIcon.SEARCH.create());
        search.setClearButtonVisible(true);
        search.setValueChangeMode(ValueChangeMode.LAZY);
        search.setWidthFull();
        search.addValueChangeListener(e -> refreshResults());

        results.addThemeVariants(GridVariant.LUMO_NO_BORDER);
        results.setHeight("420px");
        results.addComponentColumn(PosView::thumb).setHeader("").setAutoWidth(true).setFlexGrow(0);
        results.addColumn(p -> p.getName() + (p.getBrand() == null || p.getBrand().isBlank() ? "" : " · " + p.getBrand()))
                .setHeader("Product").setFlexGrow(1);
        results.addColumn(p -> shop.money(p.getPrice())).setHeader("Price").setAutoWidth(true);
        results.addComponentColumn(PosView::stockLabel).setHeader("In stock").setAutoWidth(true);
        results.addComponentColumn(p -> {
            Button add = new Button("Add", VaadinIcon.PLUS.create(), e -> addToBasket(p));
            add.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_PRIMARY);
            add.setEnabled(p.getStock() > 0);
            return add;
        }).setHeader("").setAutoWidth(true).setFlexGrow(0);

        categoryChips.addClassName("filter-chips");
        Div resultGrid = new Div(results);
        resultGrid.addClassName("admin-grid-wrap");
        resultCards.addClassName("admin-card-list");
        Div left = new Div(new H3("Products"), search, categoryChips, resultGrid, resultCards);
        left.addClassNames("admin-card", "pos-products");

        // ---- right: basket and payment
        basketGrid.addThemeVariants(GridVariant.LUMO_NO_BORDER);
        basketGrid.setAllRowsVisible(true);
        basketGrid.addColumn(r -> r.product().getName()).setHeader("Item").setFlexGrow(1);
        basketGrid.addComponentColumn(this::qtyField).setHeader("Qty").setAutoWidth(true);
        basketGrid.addColumn(r -> shop.money(r.product().getPrice() * r.qty())).setHeader("Total").setAutoWidth(true);
        basketGrid.addComponentColumn(r -> {
            Button remove = new Button(VaadinIcon.TRASH.create(), e -> { basket.remove(r.product().getId()); refreshBasket(); });
            remove.addThemeVariants(ButtonVariant.LUMO_TERTIARY, ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_ERROR);
            remove.getElement().setAttribute("aria-label", "Remove " + r.product().getName());
            return remove;
        }).setHeader("").setAutoWidth(true).setFlexGrow(0);
        Div basketGridWrap = new Div(basketGrid);
        basketGridWrap.addClassName("admin-grid-wrap");
        basketCards.addClassName("admin-card-list");
        emptyBasket.addClassNames("muted", "pos-empty");
        emptyButton.addThemeVariants(ButtonVariant.LUMO_TERTIARY, ButtonVariant.LUMO_SMALL);
        emptyButton.addClickListener(e -> { basket.clear(); refreshBasket(); });
        itemCount.addClassName("count-pill");
        Div basketHead = new Div(new H3("Basket"), itemCount, emptyButton);
        basketHead.addClassName("pos-card-head");

        discount.setMin(0);
        discount.setStep(50);
        discount.setStepButtonsVisible(true);
        discount.setValue(0.0);
        discount.addValueChangeListener(e -> updateTotals());

        method.setItems(PaymentMethod.values());
        method.setItemLabelGenerator(PaymentMethod::label);
        method.setAllowCustomValue(false);
        method.setValue(PaymentMethod.CASH);
        method.addValueChangeListener(e -> updatePaymentFields());
        reference.setWidthFull();
        customerPhone.setPlaceholder("0712 345 678");

        subtotalText.addClassName("muted");
        discountText.addClassName("muted");
        totalText.addClassName("pos-total");
        Div totalLine = new Div(new Span("Total"), totalText);
        totalLine.addClassName("pos-total-line");
        Div totals = new Div(subtotalText, discountText, totalLine);
        totals.addClassName("pos-totals");

        complete.addThemeVariants(ButtonVariant.LUMO_PRIMARY, ButtonVariant.LUMO_LARGE);
        complete.setWidthFull();
        complete.addClickListener(e -> completeSale());

        Div right = new Div(basketHead, emptyBasket, basketGridWrap, basketCards, discount, method, reference, customerName,
                customerPhone, totals, complete);
        right.addClassNames("admin-card", "pos-basket");
        right.getStyle().set("display", "flex").set("flex-direction", "column").set("gap", "0.75rem");

        // ---- heading, with who is selling
        Div headingBlock = PageHeading.of("POINT OF SALE", "Point of sale", "Ring up walk-in sales at the till.");
        Span till = new Span("Selling as " + auth.currentUser().map(ShopUser::displayName).orElse("you"));
        till.addClassName("status-chip");
        Div head = new Div(headingBlock, till);
        head.addClassName("pos-head");

        // ---- phones: Products / Basket switch and the bar with the running total
        productsTab.add(new Span("Products"), productsTabCount);
        basketTab.add(new Span("Basket"), basketTabCount);
        for (Div t : List.of(productsTab, basketTab)) {
            t.addClassName("pos-tab");
            t.getElement().setAttribute("role", "tab");
            t.getElement().setAttribute("tabindex", "0");
        }
        productsTab.addClickListener(e -> setShowBasket(false));
        basketTab.addClickListener(e -> setShowBasket(true));
        Div tabs = new Div(productsTab, basketTab);
        tabs.addClassName("pos-tabs");

        barText.addClassName("pos-bar-text");
        Button viewBasket = new Button("View basket", VaadinIcon.ARROW_RIGHT.create(), e -> setShowBasket(true));
        viewBasket.setIconAfterText(true);
        viewBasket.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        cartBar.add(barText, viewBasket);
        cartBar.addClassName("pos-cartbar");

        grid.addClassName("pos-grid");
        grid.add(left, right);
        add(head, tabs, grid, cartBar);

        updatePaymentFields();
        refreshResults();
        refreshBasket();
        setShowBasket(false);
    }

    @Override
    public void beforeEnter(BeforeEnterEvent e) {
        if (auth.currentUser().isEmpty()) { e.rerouteTo(SignInView.class); return; }
        boolean allowed = auth.currentAdmin().map(a -> a.getRole().canSell()).orElse(false);
        if (!allowed) e.forwardTo(ShopView.class);
    }

    // ------------------------------------------------------------------ products and basket

    private void refreshResults() {
        String q = search.getValue() == null ? "" : search.getValue().trim().toLowerCase(Locale.ROOT);
        List<Product> all = products.findAll(Sort.by("name"));
        all.forEach(p -> known.put(p.getId(), p));

        categoryChips.removeAll();
        categoryChips.add(chip("All", posCategory == null, () -> { posCategory = null; refreshResults(); }));
        all.stream().map(p -> p.getCategory().label()).distinct().sorted()
                .forEach(c -> categoryChips.add(chip(c, c.equals(posCategory), () -> { posCategory = c; refreshResults(); })));

        List<Product> matching = all.stream()
                .filter(p -> posCategory == null || posCategory.equals(p.getCategory().label()))
                .filter(p -> q.isEmpty()
                        || p.getName().toLowerCase(Locale.ROOT).contains(q)
                        || (p.getBrand() != null && p.getBrand().toLowerCase(Locale.ROOT).contains(q)))
                .toList();
        List<Product> hits = matching.stream().limit(60).toList();
        results.setItems(hits);
        resultCards.removeAll();
        hits.forEach(p -> resultCards.add(productRow(p)));
        productsTabCount.setText("(" + matching.size() + ")");
    }

    private static Div chip(String label, boolean active, Runnable onClick) {
        Div c = new Div(new Span(label));
        c.addClassName("filter-chip");
        c.setClassName("active", active);
        c.getElement().setAttribute("role", "button");
        c.getElement().setAttribute("tabindex", "0");
        c.getElement().setAttribute("aria-pressed", String.valueOf(active));
        c.addClickListener(e -> onClick.run());
        return c;
    }

    private static Image thumb(Product p) {
        Image img = new Image(p.imageSrc(), p.getName());
        img.addClassName("admin-thumb");
        return img;
    }

    private static Span stockLabel(Product p) {
        Span s;
        if (p.getStock() <= 0) { s = new Span("Out of stock"); s.addClassNames("pos-stock", "out"); }
        else if (p.getStock() <= 5) { s = new Span(p.getStock() + " left"); s.addClassNames("pos-stock", "low"); }
        else { s = new Span(p.getStock() + " in stock"); s.addClassNames("pos-stock", "ok"); }
        return s;
    }

    /** Phone layout of one product: photo, name and brand, price and stock, and Add. */
    private Component productRow(Product p) {
        Span name = new Span(p.getName());
        name.addClassName("apc-name");
        Div title = new Div(name);
        if (p.getBrand() != null && !p.getBrand().isBlank()) {
            Span brand = new Span(" \u00b7 " + p.getBrand());
            brand.addClassName("muted");
            title.add(brand);
        }
        Span price = new Span(shop.money(p.getPrice()));
        price.addClassName("apc-price");
        Div line = new Div(price, stockLabel(p));
        line.addClassName("apc-line");
        Div body = new Div(title, line);
        body.addClassName("apc-body");
        Button add = new Button("Add", VaadinIcon.PLUS.create(), e -> addToBasket(p));
        add.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_PRIMARY);
        add.setEnabled(p.getStock() > 0);
        Div row = new Div(thumb(p), body, add);
        row.addClassNames("admin-product-card", "pos-row");
        return row;
    }

    private void setShowBasket(boolean show) {
        grid.setClassName("show-basket", show);
        productsTab.setClassName("active", !show);
        basketTab.setClassName("active", show);
        cartBar.setVisible(!show);
    }

    private void addToBasket(Product p) {
        Product fresh = products.findById(p.getId()).orElse(null);
        if (fresh == null || fresh.getStock() <= 0) {
            Notification.show("That item is out of stock.", 3000, Notification.Position.MIDDLE);
            refreshResults();
            return;
        }
        int next = basket.getOrDefault(fresh.getId(), 0) + 1;
        if (next > fresh.getStock()) {
            Notification.show("Only " + fresh.getStock() + " of " + fresh.getName() + " in stock.", 3000, Notification.Position.MIDDLE);
            return;
        }
        known.put(fresh.getId(), fresh);
        basket.put(fresh.getId(), next);
        refreshBasket();
    }

    private IntegerField qtyField(Row r) {
        IntegerField qty = new IntegerField();
        qty.setWidth("110px");
        qty.setMin(1);
        qty.setMax(Math.max(1, r.product().getStock()));
        qty.setStepButtonsVisible(true);
        qty.setValue(r.qty());
        qty.addValueChangeListener(e -> {
            if (!e.isFromClient()) return;
            Integer v = e.getValue();
            if (v == null || v < 1) basket.remove(r.product().getId());
            else basket.put(r.product().getId(), Math.min(v, Math.max(1, r.product().getStock())));
            refreshBasket();
        });
        return qty;
    }

    private void refreshBasket() {
        List<Row> rows = basket.entrySet().stream().map(en -> new Row(known.get(en.getKey()), en.getValue())).toList();
        basketGrid.setItems(rows);
        basketCards.removeAll();
        rows.forEach(r -> basketCards.add(basketLine(r)));
        emptyBasket.setVisible(rows.isEmpty());
        emptyButton.setVisible(!rows.isEmpty());
        updateTotals();
    }

    /** Phone layout of one basket line: photo, name, price each, a - qty + stepper, the line total and remove. */
    private Component basketLine(Row r) {
        Product p = r.product();
        Span name = new Span(p.getName());
        name.addClassName("apc-name");
        Button remove = new Button(VaadinIcon.TRASH.create(), e -> { basket.remove(p.getId()); refreshBasket(); });
        remove.addThemeVariants(ButtonVariant.LUMO_TERTIARY, ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_ERROR);
        remove.getElement().setAttribute("aria-label", "Remove " + p.getName());
        Div top = new Div(name, remove);
        top.addClassName("apc-top");
        Span each = new Span(shop.money(p.getPrice()) + " each");
        each.addClassName("muted");

        Button minus = new Button(VaadinIcon.MINUS.create(), e -> changeQty(r, -1));
        Button plus = new Button(VaadinIcon.PLUS.create(), e -> changeQty(r, 1));
        for (Button b : List.of(minus, plus)) b.addThemeVariants(ButtonVariant.LUMO_SMALL);
        minus.getElement().setAttribute("aria-label", "One fewer " + p.getName());
        plus.getElement().setAttribute("aria-label", "One more " + p.getName());
        Span qty = new Span(String.valueOf(r.qty()));
        qty.addClassName("pos-qty");
        Div stepper = new Div(minus, qty, plus);
        stepper.addClassName("pos-stepper");
        Span total = new Span(shop.money(p.getPrice() * r.qty()));
        total.addClassName("apc-price");
        Div foot = new Div(stepper, total);
        foot.addClassName("pos-line-foot");

        Div body = new Div(top, each, foot);
        body.addClassName("apc-body");
        Div card = new Div(thumb(p), body);
        card.addClassName("admin-product-card");
        return card;
    }

    private void changeQty(Row r, int delta) {
        int next = r.qty() + delta;
        long id = r.product().getId();
        int max = Math.max(1, r.product().getStock());
        if (next < 1) basket.remove(id);
        else if (next > max) {
            Notification.show("Only " + max + " of " + r.product().getName() + " in stock.", 3000, Notification.Position.MIDDLE);
            return;
        } else basket.put(id, next);
        refreshBasket();
    }

    private long subtotal() {
        return basket.entrySet().stream().mapToLong(en -> known.get(en.getKey()).getPrice() * en.getValue()).sum();
    }

    private long discountValue() {
        return discount.getValue() == null ? 0 : Math.round(discount.getValue());
    }

    private void updateTotals() {
        long sub = subtotal();
        long disc = discountValue();
        long total = Math.max(0, sub - disc);
        int items = basket.values().stream().mapToInt(Integer::intValue).sum();
        String itemsText = items + (items == 1 ? " item" : " items");
        subtotalText.setText("Subtotal " + shop.money(sub));
        discountText.setText("Discount \u2212" + shop.money(Math.min(disc, sub)));
        discountText.setVisible(disc > 0);
        totalText.setText(shop.money(total));
        complete.setEnabled(!basket.isEmpty());
        itemCount.setText(itemsText);
        basketTabCount.setText("(" + items + ")");
        barText.setText(itemsText + " \u00b7 Total " + shop.money(total));
    }

    private void updatePaymentFields() {
        PaymentMethod m = method.getValue();
        reference.setVisible(m == PaymentMethod.MPESA || m == PaymentMethod.CARD);
        reference.setLabel(m == PaymentMethod.MPESA ? "M-Pesa confirmation code" : "Card slip / approval number (optional)");
    }

    // ------------------------------------------------------------------ completing the sale

    private void completeSale() {
        Optional<AdminAccount> me = auth.currentAdmin();   // looked up fresh: access may have been withdrawn
        if (me.isEmpty()) {
            Notification.show("Your access has ended. Please sign in again.", 4000, Notification.Position.MIDDLE);
            return;
        }
        List<PosService.Line> lines = basket.entrySet().stream()
                .map(en -> new PosService.Line(en.getKey(), en.getValue())).toList();
        try {
            PosSale sale = pos.sell(me.get(), new PosService.Request(lines, discountValue(), method.getValue(),
                    reference.getValue(), customerName.getValue(), customerPhone.getValue()));
            resetSale();
            showReceipt(sale);
        } catch (IllegalArgumentException | IllegalStateException | SecurityException ex) {
            Notification.show(ex.getMessage(), 5000, Notification.Position.MIDDLE);
            refreshResults();   // stock may have changed under us
        } catch (RuntimeException ex) {
            Notification.show("Could not complete the sale. No stock was taken; please try again.", 5000, Notification.Position.MIDDLE);
        }
    }

    private void resetSale() {
        basket.clear();
        discount.setValue(0.0);
        reference.clear();
        customerName.clear();
        customerPhone.clear();
        method.setValue(PaymentMethod.CASH);
        refreshBasket();
        refreshResults();
        setShowBasket(false);   // phones: back to the products for the next customer
    }

    private void showReceipt(PosSale sale) {
        Div receipt = new Div();
        receipt.addClassName("receipt");
        receipt.add(new H3(shop.name()),
                new Paragraph("Receipt " + sale.getReceiptNumber()),
                new Paragraph(DATE.format(sale.getCreatedAt()) + " · " + sale.getSoldBy()));
        for (PosSaleItem i : sale.getItems()) {
            Div row = new Div(new Span(i.getQuantity() + " × " + i.getProductName()), new Span(shop.money(i.getLineTotal())));
            row.addClassName("receipt-row");
            receipt.add(row);
        }
        if (sale.getDiscount() > 0) {
            Div row = new Div(new Span("Discount"), new Span("−" + shop.money(sale.getDiscount())));
            row.addClassName("receipt-row");
            receipt.add(row);
        }
        Div total = new Div(new Span("TOTAL"), new Span(shop.money(sale.getTotal())));
        total.addClassNames("receipt-row", "receipt-total");
        receipt.add(total, new Paragraph("Paid by " + sale.getPaymentMethod().label()
                        + (sale.getPaymentReference() == null ? "" : " (" + sale.getPaymentReference() + ")")),
                new Paragraph("Thank you for shopping with us."));

        Dialog d = new Dialog();
        d.setHeaderTitle("Sale complete");
        d.add(receipt);
        Button print = new Button("Print receipt", VaadinIcon.PRINT.create(), e -> printReceipt(receipt));
        Button next = new Button("New sale", e -> d.close());
        next.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        d.getFooter().add(print, next);
        d.open();
    }

    /**
     * Prints only the receipt, from a hidden iframe. Printing the page itself fails because the receipt lives inside
     * the dialog overlay, which the page-level print CSS cannot reliably reveal (blank page with only header/footer).
     */
    private void printReceipt(Div receipt) {
        UI.getCurrent().getPage().executeJs("""
                const src = $0;
                const f = document.createElement('iframe');
                f.style.cssText = 'position:fixed;right:0;bottom:0;width:0;height:0;border:0;visibility:hidden';
                document.body.appendChild(f);
                const d = f.contentWindow.document;
                d.open();
                d.write('<!doctype html><html><head><meta charset="utf-8"><title>Receipt</title><style>'
                  + '@page{margin:4mm}'
                  + 'body{font-family:monospace;font-size:12px;width:72mm;margin:0;color:#000;font-variant-numeric:tabular-nums}'
                  + 'h3{margin:0 0 4px;text-align:center;font-size:14px}'
                  + 'p{margin:2px 0}'
                  + '.receipt-row{display:flex;justify-content:space-between;gap:8px;padding:2px 0}'
                  + '.receipt-total{border-top:1px dashed #000;margin-top:6px;padding-top:6px;font-weight:700}'
                  + '</style></head><body>' + src.outerHTML + '</body></html>');
                d.close();
                const go = () => {
                  f.contentWindow.focus();
                  f.contentWindow.print();
                  setTimeout(() => f.remove(), 1500);
                };
                setTimeout(go, 150);
                """, receipt.getElement());
    }
}