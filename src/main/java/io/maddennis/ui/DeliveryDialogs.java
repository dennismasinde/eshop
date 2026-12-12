package io.maddennis.ui;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.textfield.TextField;
import io.maddennis.auth.AdminAccount;
import io.maddennis.order.CustomerOrder;
import io.maddennis.order.OrderService;

import java.util.List;
import java.util.function.Supplier;

/**
 * The two "record the outcome" dialogs, shared by the delivery person's page and the order manager's
 * order details. The actor is looked up when the button is pressed, so access that has ended meanwhile is caught.
 */
final class DeliveryDialogs {

    private static final List<String> FAILURE_REASONS = List.of(
            "Customer unreachable by phone",
            "Customer not available at the address",
            "Wrong or incomplete address",
            "Customer refused the goods",
            "Other");

    private DeliveryDialogs() {}

    static void delivered(CustomerOrder o, Supplier<AdminAccount> actor, OrderService orders, Runnable done) {
        Dialog d = new Dialog();
        d.setHeaderTitle("Delivered: " + o.getOrderNumber());
        TextField note = new TextField("Received by (optional)");
        note.setWidthFull();
        note.setMaxLength(200);
        d.add(new Paragraph("Confirm that " + o.getCustomerName() + " has received the order."), note);
        Button confirm = new Button("Mark as delivered", e -> {
            try {
                orders.markDelivered(actor.get(), o.getOrderNumber(), note.getValue());
                d.close();
                Notification.show("Marked as delivered");
                done.run();
            } catch (Exception ex) { fail(ex); }
        });
        confirm.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        d.getFooter().add(new Button("Cancel", e -> d.close()), confirm);
        d.open();
    }

    static void failed(CustomerOrder o, Supplier<AdminAccount> actor, OrderService orders, Runnable done) {
        Dialog d = new Dialog();
        d.setHeaderTitle("Delivery failed: " + o.getOrderNumber());
        ComboBox<String> reason = new ComboBox<>("What went wrong?");
        reason.setItems(FAILURE_REASONS);
        reason.setWidthFull();
        TextField detail = new TextField("Details");
        detail.setWidthFull();
        detail.setMaxLength(150);
        detail.setHelperText("Required when the reason is Other.");
        Paragraph help = new Paragraph("The shop will see this and can send the order out again or refund it.");
        help.addClassName("muted");
        d.add(reason, detail, help);
        Button confirm = new Button("Mark as failed", e -> {
            try {
                String why = reason.getValue();
                String extra = detail.getValue() == null ? "" : detail.getValue().trim();
                if (why == null) throw new IllegalArgumentException("Choose what went wrong.");
                if ("Other".equals(why) && extra.isEmpty()) throw new IllegalArgumentException("Describe what went wrong.");
                orders.markDeliveryFailed(actor.get(), o.getOrderNumber(), extra.isEmpty() ? why : why + " - " + extra);
                d.close();
                Notification.show("Delivery recorded as failed");
                done.run();
            } catch (Exception ex) { fail(ex); }
        });
        confirm.addThemeVariants(ButtonVariant.LUMO_PRIMARY, ButtonVariant.LUMO_ERROR);
        d.getFooter().add(new Button("Cancel", e -> d.close()), confirm);
        d.open();
    }

    static void fail(Exception ex) {
        Notification.show(ex.getMessage() == null ? "Something went wrong." : ex.getMessage(), 4000, Notification.Position.MIDDLE);
    }
}
