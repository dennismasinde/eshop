package io.maddennis.ui;

import com.vaadin.flow.component.html.Anchor;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.VaadinIcon;
import io.maddennis.ShopConfig;
import io.maddennis.order.CustomerOrder;
import io.maddennis.order.PhoneNumbers;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Click-to-chat links (https://wa.me/...): tapping one opens WhatsApp on the staff member's own phone with a
 * ready-written message to the customer. Nothing is sent from here: the person reads it, edits it if they like
 * and taps send. No WhatsApp Business API, no Meta approval, no per-message cost.
 */
public final class WhatsApp {
    private WhatsApp() {}

    /** A chip in the UI and the text that WhatsApp opens with. */
    public record Quick(String label, String text) {}

    /** https://wa.me/254712345678?text=... for a Kenyan number in any common format. */
    public static String url(String phone, String text) {
        String number;
        try {
            number = PhoneNumbers.normalizeKenyan(phone);
        } catch (IllegalArgumentException e) {
            number = phone == null ? "" : phone.replaceAll("\\D", "");   // already stored in another shape: use the digits
        }
        // URLEncoder writes spaces as "+", which WhatsApp would show literally; %20 is what it expects.
        return "https://wa.me/" + number + "?text=" + URLEncoder.encode(text, StandardCharsets.UTF_8).replace("+", "%20");
    }

    /** A row of chips: "WhatsApp:  [On my way]  [At your door]  [Can't reach you]". Empty when there is no phone number. */
    public static Div chips(String phone, List<Quick> quick) {
        Div row = new Div();
        row.addClassName("whatsapp-row");
        if (phone == null || phone.isBlank()) return row;
        Span label = new Span(VaadinIcon.CHAT.create(), new Span("WhatsApp"));
        label.addClassName("whatsapp-label");
        row.add(label);
        for (Quick q : quick) {
            Anchor a = new Anchor(url(phone, q.text()), q.label());
            a.setTarget("_blank");
            a.getElement().setAttribute("rel", "noopener");
            a.addClassName("whatsapp-link");
            row.add(a);
        }
        return row;
    }

    /** For the delivery person, on a delivery handed to them. */
    public static List<Quick> forDelivery(CustomerOrder o, ShopConfig shop) {
        String hi = "Hello " + firstName(o) + ", ";
        String no = o.getOrderNumber();
        return List.of(
                new Quick("On my way", hi + "your delivery person from " + shop.name() + " is on the way with your order " + no
                        + ". Please keep your phone close."),
                new Quick("At your door", hi + "I'm outside with your order " + no
                        + ". Please share your location or tell me where to meet you."),
                new Quick("Can't reach you", hi + "I tried to deliver your order " + no + " but couldn't reach you. When can I come back?"));
    }

    /** For the order manager, on a paid order that is still to be delivered. */
    public static List<Quick> forOrderManager(CustomerOrder o, ShopConfig shop) {
        String hi = "Hello " + firstName(o) + ", ";
        String no = o.getOrderNumber();
        String where = o.getDeliveryAddress() + ", " + o.getDeliveryTown();
        return List.of(
                new Quick("Confirm address and time", hi + "this is " + shop.name() + " about your order " + no
                        + ". Please confirm your delivery address (" + where + ") and a good time for delivery."),
                new Quick("Order dispatched", hi + "your order " + no + " from " + shop.name()
                        + " has been sent out for delivery. Our delivery person will contact you shortly."),
                new Quick("Delay", hi + "sorry, your order " + no + " from " + shop.name()
                        + " is delayed. We'll update you as soon as it is on its way."));
    }

    private static String firstName(CustomerOrder o) {
        String n = o.getCustomerName() == null ? "" : o.getCustomerName().trim();
        int space = n.indexOf(' ');
        String first = space > 0 ? n.substring(0, space) : n;
        return first.isEmpty() ? "there" : first;
    }
}
