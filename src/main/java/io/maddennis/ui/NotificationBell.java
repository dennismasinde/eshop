package io.maddennis.ui;

import com.vaadin.flow.component.AttachEvent;
import com.vaadin.flow.component.DetachEvent;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.NativeButton;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.popover.Popover;
import com.vaadin.flow.component.popover.PopoverPosition;
import com.vaadin.flow.shared.Registration;
import io.maddennis.notify.AppNotification;
import io.maddennis.notify.NotificationService;
import io.maddennis.notify.WebPushService;

import java.util.List;

/**
 * The bell in the header: an unread badge, a dropdown with the latest notifications, and live updates
 * (server push) so a new one appears, with a short toast, without reloading the page.
 */
final class NotificationBell extends Div {

    private static final int PANEL_SIZE = 8;

    private final NotificationService notifications;
    private final String email;
    private final Span count = new Span();
    private final Div list = new Div();
    private final Popover popover = new Popover();
    private Registration registration;
    private long lastSeenId;

    NotificationBell(NotificationService notifications, WebPushService push, String email) {
        this.notifications = notifications;
        this.email = email;
        addClassName("bell-wrap");

        NativeButton bell = new NativeButton();
        bell.add(VaadinIcon.BELL.create());
        bell.addClassName("bell-btn");
        bell.getElement().setAttribute("aria-label", "Notifications");
        count.addClassName("bell-count");
        count.setVisible(false);
        add(bell, count);

        Span heading = new Span("Notifications");
        heading.addClassName("notif-heading");
        Button markAll = new Button("Mark all read", e -> {
            notifications.markAllRead(email);
            renderList();
            refreshCount();
        });
        markAll.addThemeVariants(ButtonVariant.LUMO_TERTIARY, ButtonVariant.LUMO_SMALL);
        Div head = new Div(heading, markAll);
        head.addClassName("notif-head");

        list.addClassName("notif-list");

        Button all = new Button("See all notifications", e -> {
            popover.close();
            UI.getCurrent().navigate(NotificationsView.class);
        });
        all.addThemeVariants(ButtonVariant.LUMO_TERTIARY, ButtonVariant.LUMO_SMALL);
        Div foot = new Div(all, new PushToggle(push, email));
        foot.addClassName("notif-foot");

        Div panel = new Div(head, list, foot);
        panel.addClassName("notif-panel");

        popover.setTarget(bell);
        popover.setOpenOnClick(true);
        popover.setPosition(PopoverPosition.BOTTOM_END);
        popover.add(panel);
        popover.addOpenedChangeListener(e -> { if (e.isOpened()) renderList(); });
    }

    private void renderList() {
        list.removeAll();
        List<AppNotification> items = notifications.list(email, false, PANEL_SIZE);
        if (items.isEmpty()) {
            Div empty = new Div(new Span("You're all caught up."));
            empty.addClassName("notif-empty");
            list.add(empty);
            return;
        }
        for (AppNotification n : items) list.add(NotificationItem.render(n, this::open));
    }

    private void open(AppNotification n) {
        notifications.markRead(email, n.getId());
        popover.close();
        refreshCount();
        NotificationItem.open(n.getLink());
    }

    private void refreshCount() {
        long n = notifications.unreadCount(email);
        count.setText(n > 99 ? "99+" : String.valueOf(n));
        count.setVisible(n > 0);
    }

    @Override
    protected void onAttach(AttachEvent event) {
        UI ui = event.getUI();
        List<AppNotification> newest = notifications.list(email, false, 1);
        lastSeenId = newest.isEmpty() ? 0 : newest.get(0).getId();
        refreshCount();
        registration = notifications.addListener(email, () -> {
            try { ui.access(this::onNewNotification); } catch (RuntimeException ignored) { /* UI already closed */ }
        });
    }

    @Override
    protected void onDetach(DetachEvent event) {
        if (registration != null) { registration.remove(); registration = null; }
    }

    /** Runs inside ui.access: refresh the badge and open dropdown, and toast the newest message once. */
    private void onNewNotification() {
        refreshCount();
        if (popover.isOpened()) renderList();
        List<AppNotification> newest = notifications.list(email, false, 1);
        if (newest.isEmpty()) return;
        AppNotification n = newest.get(0);
        if (n.getId() > lastSeenId) {
            lastSeenId = n.getId();
            Notification.show(n.getTitle(), 5000, Notification.Position.BOTTOM_END);
        }
    }
}
