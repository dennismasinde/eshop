package io.maddennis.ui;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.router.QueryParameters;
import io.maddennis.notify.AppNotification;
import io.maddennis.notify.NotificationType;

import java.time.Duration;
import java.time.Instant;
import java.util.function.Consumer;

/** One notification as a clickable row; shared by the bell's dropdown and the Notifications page. */
final class NotificationItem {

    private NotificationItem() {}

    static Div render(AppNotification n, Consumer<AppNotification> onClick) {
        Div icon = new Div(iconFor(n.getType()).create());
        icon.addClassName("notif-icon");

        Span title = new Span(n.getTitle());
        title.addClassName("notif-title");
        Span body = new Span(n.getBody());
        body.addClassName("notif-body");
        Span time = new Span(ago(n.getCreatedAt()));
        time.addClassName("notif-time");
        time.getElement().setAttribute("title", Ui.DATE_TIME.format(n.getCreatedAt()));
        Div text = new Div(title, body, time);
        text.addClassName("notif-text");

        Div item = new Div(icon, text);
        item.addClassNames("notif-item", n.getType().tone().name().toLowerCase());
        if (!n.isRead()) item.addClassName("unread");
        item.getElement().setAttribute("role", "button");
        item.getElement().setAttribute("tabindex", "0");
        item.addClickListener(e -> onClick.accept(n));
        item.getElement().addEventListener("keydown", e -> onClick.accept(n)).setFilter("event.key === 'Enter'");
        return item;
    }

    /** Opens the in-app location a notification points to (a path, optionally with ?query). */
    static void open(String link) {
        if (link == null || link.isBlank()) return;
        UI ui = UI.getCurrent();
        if (ui == null) return;
        int q = link.indexOf('?');
        if (q < 0) ui.navigate(link);
        else ui.navigate(link.substring(0, q), QueryParameters.fromString(link.substring(q + 1)));
    }

    static VaadinIcon iconFor(NotificationType type) {
        return switch (type) {
            case PAYMENT_RECEIVED, ORDER_DELIVERED -> VaadinIcon.CHECK_CIRCLE;
            case PAYMENT_FAILED, ORDER_CANCELLED -> VaadinIcon.CLOSE_CIRCLE;
            case PAYMENT_REVIEW, DELIVERY_FAILED, DELIVERY_UNASSIGNED -> VaadinIcon.WARNING;
            case ORDER_DISPATCHED, DELIVERY_ASSIGNED -> VaadinIcon.TRUCK;
            case ORDER_REFUNDED -> VaadinIcon.CASH;
            case NEW_ORDER -> VaadinIcon.CART;
            case PAYMENT_ATTENTION -> VaadinIcon.EXCLAMATION_CIRCLE;
        };
    }

    /** "just now", "5 min ago", "3 h ago", or the date for anything older than a day. */
    static String ago(Instant when) {
        Duration d = Duration.between(when, Instant.now());
        long min = d.toMinutes();
        if (min < 1) return "just now";
        if (min < 60) return min + " min ago";
        long h = d.toHours();
        if (h < 24) return h + " h ago";
        return Ui.DATE_TIME.format(when);
    }
}
