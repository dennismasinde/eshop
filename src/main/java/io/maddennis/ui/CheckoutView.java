package io.maddennis.ui;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.html.*;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.textfield.TextArea;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.data.binder.Binder;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.router.BeforeEnterObserver;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import io.maddennis.ShopConfig;
import io.maddennis.auth.AuthService;
import io.maddennis.auth.ShopUser;
import io.maddennis.cart.CartService;
import io.maddennis.cart.PricedCart;
import io.maddennis.cart.PricingService;
import io.maddennis.order.*;
import io.maddennis.payment.PaymentService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Checkout: delivery address + contact phone, live total (subtotal + delivery fee),
 * then creates the order and sends the shopper to Pesapal's hosted payment page.
 */
@Route(value = "checkout", layout = MainLayout.class)
@PageTitle("Checkout")
public class CheckoutView extends Div implements BeforeEnterObserver {

    private static final Logger log = LoggerFactory.getLogger(CheckoutView.class);

    /** Mutable holder for the Binder. */
    static class Form {
        String fullName, phone, county, town, address, notes;
        String getFullName() { return fullName; } void setFullName(String v) { fullName = v; }
        String getPhone() { return phone; }       void setPhone(String v) { phone = v; }
        String getCounty() { return county; }     void setCounty(String v) { county = v; }
        String getTown() { return town; }         void setTown(String v) { town = v; }
        String getAddress() { return address; }   void setAddress(String v) { address = v; }
        String getNotes() { return notes; }       void setNotes(String v) { notes = v; }
    }

    private final AuthService auth;
    private final CartService cart;
    private final PricingService pricing;
    private final OrderService orders;
    private final PaymentService payments;
    private final DeliveryFeeService fees;
    private final ShopConfig shop;

    private final Binder<Form> binder = new Binder<>();
    private final Span deliveryValue = new Span();
    private final Span totalValue = new Span();
    private Button payButton;
    private ShopUser user;
    private long subtotal;

    public CheckoutView(AuthService auth, CartService cart, PricingService pricing, OrderService orders,
                        PaymentService payments, DeliveryFeeService fees, ShopConfig shop) {
        this.auth = auth;
        this.cart = cart;
        this.pricing = pricing;
        this.orders = orders;
        this.payments = payments;
        this.fees = fees;
        this.shop = shop;
        addClassName("page");
    }

    @Override
    public void beforeEnter(BeforeEnterEvent event) {
        var current = auth.currentUser();
        if (current.isEmpty()) { event.rerouteTo(SignInView.class); return; }
        PricedCart priced = pricing.price(cart.lines());
        if (priced.isEmpty() || priced.hasIssues()) { event.forwardTo(CartView.class); return; }
        this.user = current.get();
        this.subtotal = priced.subtotal();
        build(priced);
    }

    private void build(PricedCart priced) {
        removeAll();
        Div titleBlock = new Div(new Span("ALMOST THERE"), new H1("Checkout"));
        titleBlock.addClassName("page-heading");
        titleBlock.getComponentAt(0).getElement().getClassList().add("eyebrow");
        titleBlock.getComponentAt(1).getElement().getClassList().add("page-title");

        TextField name = new TextField("Full name");
        TextField phone = new TextField("Contact phone number");
        phone.setPlaceholder("0712 345 678");
        phone.setHelperText("We call this number to arrange delivery, and Pesapal uses it for M-Pesa.");
        ComboBox<String> county = new ComboBox<>("County");
        county.setItems(KenyaCounties.ALL);
        county.setAllowCustomValue(false);
        TextField town = new TextField("Town / area");
        TextField address = new TextField("Street, building and house / office number");
        TextArea notes = new TextArea("Delivery notes (optional)");
        notes.setMaxLength(500);
        notes.setPlaceholder("Landmarks, gate code, preferred time…");

        binder.forField(name).asRequired("Enter your name").bind(Form::getFullName, Form::setFullName);
        binder.forField(phone).asRequired("Enter a phone number")
                .withValidator(PhoneNumbers::isValidKenyan, "Enter a valid Kenyan number, e.g. 0712 345 678")
                .bind(Form::getPhone, Form::setPhone);
        binder.forField(county).asRequired("Choose your county").bind(Form::getCounty, Form::setCounty);
        binder.forField(town).asRequired("Enter your town or area").bind(Form::getTown, Form::setTown);
        binder.forField(address).asRequired("Enter your delivery address").bind(Form::getAddress, Form::setAddress);
        binder.forField(notes).bind(Form::getNotes, Form::setNotes);
        Form initial = new Form();
        initial.fullName = user.displayName();
        binder.readBean(initial); // buffered mode: values are written out only when the shopper pays

        county.addValueChangeListener(e -> updateTotals(e.getValue()));

        Div formCard = new Div(new H3("Delivery details"), name, phone, county, town, address, notes);
        formCard.addClassName("form-card");

        Div summary = new Div(new H3("Order summary"));
        summary.addClassName("summary-card");
        for (PricedCart.PricedLine l : priced.lines()) {
            summary.add(CartView.summaryRow(l.quantity() + " × " + l.product().getName(), shop.money(l.lineTotal()), false));
        }
        summary.add(new Hr());
        summary.add(CartView.summaryRow("Subtotal", shop.money(subtotal), false));
        Div deliveryRow = new Div(new Span("Delivery fee"), deliveryValue);
        deliveryRow.addClassName("summary-row");
        Div totalRow = new Div(new Span("Total"), totalValue);
        totalRow.addClassNames("summary-row", "summary-total");
        summary.add(deliveryRow, totalRow);

        payButton = new Button("Pay with Pesapal", VaadinIcon.LOCK.create());
        payButton.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        payButton.setWidthFull();
        payButton.addClickListener(e -> submit());
        Paragraph secure = new Paragraph("You'll be taken to Pesapal's secure page to pay with M-Pesa or card, then brought back here.");
        secure.addClassName("muted");
        summary.add(payButton, secure);

        Div layout = new Div(formCard, summary);
        layout.addClassName("two-col");
        add(titleBlock, layout);
        updateTotals(null);
    }

    private void updateTotals(String county) {
        if (county == null) {
            deliveryValue.setText("Choose a county");
            totalValue.setText(shop.money(subtotal));
        } else {
            long fee = fees.feeFor(county);
            deliveryValue.setText(shop.money(fee));
            totalValue.setText(shop.money(subtotal + fee));
        }
    }

    private void submit() {
        Form form = new Form();
        if (!binder.writeBeanIfValid(form)) {
            Notification.show("Please fix the highlighted fields.", 3000, Notification.Position.MIDDLE);
            return;
        }
        payButton.setEnabled(false);
        CustomerOrder order = null;
        try {
            order = orders.placeOrder(user, cart.lines(),
                    new DeliveryDetails(form.fullName, form.phone, form.county, form.town, form.address, form.notes));
            String checkoutUrl = payments.startPayment(order.getOrderNumber(), user);
            UI.getCurrent().getPage().setLocation(checkoutUrl); // same tab; Pesapal sends the shopper back to /order/...
        } catch (IllegalArgumentException | IllegalStateException ex) {
            if (order == null) {
                error(ex.getMessage());
            } else {
                log.warn("Payment start failed for order {}: {}", order.getOrderNumber(), ex.getMessage());
                paymentUnavailable(order);
            }
        } catch (RuntimeException ex) {
            log.warn("Checkout failed: {}", ex.toString());
            if (order == null) error("Something went wrong placing your order. Please try again.");
            else paymentUnavailable(order);
        } finally {
            payButton.setEnabled(true);
        }
    }

    /** The order exists but Pesapal couldn't be reached: send the shopper to the order page, which has a retry button. */
    private void paymentUnavailable(CustomerOrder order) {
        error("We couldn't start the payment. Your order is saved, you can retry on the next page.");
        UI.getCurrent().navigate(OrderConfirmationView.class, order.getOrderNumber());
    }

    private void error(String message) {
        Notification n = Notification.show(message, 6000, Notification.Position.MIDDLE);
        n.addThemeVariants(NotificationVariant.LUMO_ERROR);
    }
}
