package io.maddennis.ui;

import com.vaadin.flow.component.AttachEvent;
import com.vaadin.flow.component.DetachEvent;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.html.*;
import com.vaadin.flow.component.icon.Icon;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.progressbar.ProgressBar;
import com.vaadin.flow.router.BeforeEvent;
import com.vaadin.flow.router.HasUrlParameter;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.shared.Registration;
import io.maddennis.ShopConfig;
import io.maddennis.auth.AuthService;
import io.maddennis.auth.ShopUser;
import io.maddennis.cart.CartService;
import io.maddennis.order.CustomerOrder;
import io.maddennis.order.OrderItem;
import io.maddennis.order.OrderService;
import io.maddennis.order.OrderStatus;
import io.maddennis.payment.PaymentService;
import io.maddennis.payment.PaymentService.AttemptState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Optional;

/**
 * The "confirm payment" step. Pesapal's callback lands here; the page asks the server
 * to verify with Pesapal (never trusting the URL) and polls while the payment is in flight.
 */
@Route(value = "order", layout = MainLayout.class)
@PageTitle("Your order")
public class OrderConfirmationView extends Div implements HasUrlParameter<String> {

    private static final Logger log = LoggerFactory.getLogger(OrderConfirmationView.class);
    private static final int POLL_MS = 4000;
    private static final int MAX_POLLS = 30; // ~2 minutes

    private final AuthService auth;
    private final OrderService orders;
    private final PaymentService payments;
    private final CartService cart;
    private final ShopConfig shop;

    private ShopUser user;
    private String orderNumber;
    private boolean fromPesapal;
    private boolean inProgress;
    private int polls;
    private UI pollUi;
    private Registration pollRegistration;

    public OrderConfirmationView(AuthService auth, OrderService orders, PaymentService payments,
                                 CartService cart, ShopConfig shop) {
        this.auth = auth;
        this.orders = orders;
        this.payments = payments;
        this.cart = cart;
        this.shop = shop;
        addClassName("page");
    }

    @Override
    public void setParameter(BeforeEvent event, String orderNumber) {
        var current = auth.currentUser();
        if (current.isEmpty()) { event.rerouteTo(SignInView.class); return; }
        this.user = current.get();
        this.orderNumber = orderNumber;
        this.fromPesapal = event.getLocation().getQueryParameters().getParameters().containsKey("from");
        load(true);
    }

    private void load(boolean verifyWithPesapal) {
        Optional<CustomerOrder> found = orders.findForUser(orderNumber, user);
        if (found.isPresent() && found.get().getStatus() == OrderStatus.PENDING_PAYMENT && verifyWithPesapal) {
            try {
                payments.refreshOrder(orderNumber);
            } catch (RuntimeException ex) {
                log.warn("Could not verify payment with Pesapal for {}: {}", orderNumber, ex.getMessage());
            }
            found = orders.findForUser(orderNumber, user);
        }
        render(found.orElse(null));
    }

    private void render(CustomerOrder order) {
        removeAll();
        inProgress = false;
        if (order == null) {
            Div d = new Div(new H2("Order not found"), new Paragraph("We couldn't find that order on your account."));
            d.addClassName("empty-state");
            add(d);
            stopPolling();
            return;
        }

        if (order.getStatus() == OrderStatus.PAID) {
            if (fromPesapal) cart.clear(); // they just paid for what was in the cart
            add(banner(VaadinIcon.CHECK_CIRCLE, "success", "Payment confirmed",
                    "Thank you! Order " + order.getOrderNumber() + " is confirmed and we'll contact you to arrange delivery."));
            String code = payments.confirmationCode(order.getOrderNumber());
            if (code != null && !code.isBlank()) {
                Paragraph p = new Paragraph("Payment reference: " + code);
                p.addClassName("muted");
                add(p);
            }
            stopPolling();
        } else if (order.getStatus() == OrderStatus.CANCELLED) {
            add(banner(VaadinIcon.CLOSE_CIRCLE, "error", "Order cancelled", "This order was cancelled."));
            stopPolling();
        } else {
            AttemptState state = payments.attemptState(order.getOrderNumber());
            if (state == AttemptState.IN_PROGRESS && polls < MAX_POLLS) {
                inProgress = true;
                Div b = banner(VaadinIcon.CLOCK, "pending", "Confirming your payment…",
                        "If you've approved the M-Pesa prompt, this usually takes a few seconds. You can safely leave this page, we'll keep the order.");
                ProgressBar bar = new ProgressBar();
                bar.setIndeterminate(true);
                b.add(bar);
                add(b);
                if (isAttached()) startPolling(UI.getCurrent());
            } else {
                stopPolling();
                String msg = state == AttemptState.IN_PROGRESS
                        ? "We're still waiting for Pesapal to confirm your payment. Check back in a few minutes from My orders."
                        : state == AttemptState.NONE
                            ? "This order is waiting for payment."
                            : "Your payment wasn't completed. You haven't been charged for this attempt.";
                add(banner(VaadinIcon.WARNING, "warning", "Payment not completed", msg));
                Button pay = new Button("Pay " + shop.money(order.getTotal()) + " now", VaadinIcon.LOCK.create());
                pay.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
                pay.addClickListener(e -> retry(pay));
                Button check = new Button("Check payment status", e -> { polls = 0; load(true); });
                add(new Div(pay, check));
            }
        }
        add(summary(order));
        Button more = new Button("Continue shopping", e -> UI.getCurrent().navigate(ShopView.class));
        Button all = new Button("My orders", e -> UI.getCurrent().navigate(OrdersView.class));
        Div actions = new Div(more, all);
        actions.addClassName("actions-row");
        add(actions);
    }

    private void retry(Button button) {
        button.setEnabled(false);
        try {
            UI.getCurrent().getPage().setLocation(payments.startPayment(orderNumber, user));
        } catch (RuntimeException ex) {
            log.warn("Retry payment failed for {}: {}", orderNumber, ex.getMessage());
            Notification n = Notification.show("We couldn't start the payment. Please try again shortly.", 5000, Notification.Position.MIDDLE);
            n.addThemeVariants(NotificationVariant.LUMO_ERROR);
            button.setEnabled(true);
        }
    }

    private Div banner(VaadinIcon icon, String kind, String title, String text) {
        Icon i = icon.create();
        Div b = new Div(i, new H2(title), new Paragraph(text));
        b.addClassNames("status-banner", kind);
        return b;
    }

    private Div summary(CustomerOrder o) {
        Div card = new Div(new H3("Order " + o.getOrderNumber()));
        card.addClassName("summary-card");
        Span placed = new Span("Placed " + Ui.DATE_TIME.format(o.getCreatedAt()));
        placed.addClassName("muted");
        card.add(placed, Ui.statusPill(o.getStatus()));
        if (o.getStatus() == OrderStatus.PAID) card.add(Ui.deliveryPill(o));
        for (OrderItem i : o.getItems()) {
            card.add(CartView.summaryRow(i.getQuantity() + " × " + i.getProductName(), shop.money(i.getLineTotal()), false));
        }
        card.add(new Hr(),
                CartView.summaryRow("Subtotal", shop.money(o.getSubtotal()), false),
                CartView.summaryRow("Delivery", shop.money(o.getDeliveryFee()), false),
                CartView.summaryRow("Total", shop.money(o.getTotal()), true),
                new H3("Delivery to"),
                new Paragraph(o.getDeliveryAddress() + ", " + o.getDeliveryTown() + ", " + o.getDeliveryCounty()),
                new Paragraph("Contact: +" + o.getContactPhone()));
        if (o.getDeliveryNotes() != null) card.add(new Paragraph("Notes: " + o.getDeliveryNotes()));
        return card;
    }

    private void startPolling(UI ui) {
        if (pollRegistration != null) return;
        pollUi = ui;
        ui.setPollInterval(POLL_MS);
        pollRegistration = ui.addPollListener(e -> {
            polls++;
            load(true);
        });
    }

    private void stopPolling() {
        if (pollRegistration != null) { pollRegistration.remove(); pollRegistration = null; }
        if (pollUi != null) { pollUi.setPollInterval(-1); pollUi = null; }
    }

    @Override
    protected void onAttach(AttachEvent event) {
        if (inProgress) startPolling(event.getUI());
    }

    @Override
    protected void onDetach(DetachEvent event) {
        stopPolling();
    }
}
