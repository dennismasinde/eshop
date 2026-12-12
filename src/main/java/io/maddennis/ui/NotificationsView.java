package io.maddennis.ui;

import com.vaadin.flow.component.AttachEvent;
import com.vaadin.flow.component.DetachEvent;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H1;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.tabs.Tab;
import com.vaadin.flow.component.tabs.Tabs;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.router.BeforeEnterObserver;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.shared.Registration;
import io.maddennis.auth.AuthService;
import io.maddennis.notify.AppNotification;
import io.maddennis.notify.NotificationService;

import java.util.List;

/** Everything sent to the signed-in person: payment, delivery and order updates, newest first. */
@Route(value = "notifications", layout = MainLayout.class)
@PageTitle("Notifications")
public class NotificationsView extends Div implements BeforeEnterObserver {

    private static final int PAGE_SIZE = 100;

    private final AuthService auth;
    private final NotificationService notifications;
    private final Div list = new Div();
    private String email;
    private boolean unreadOnly;
    private Registration registration;

    public NotificationsView(AuthService auth, NotificationService notifications) {
        this.auth = auth;
        this.notifications = notifications;
        addClassName("page");
    }

    @Override
    public void beforeEnter(BeforeEnterEvent event) {
        var user = auth.currentUser();
        if (user.isEmpty()) { event.rerouteTo(SignInView.class); return; }
        email = user.get().email();
        build();
    }

    private void build() {
        removeAll();
        Span eyebrow = new Span("UPDATES");
        eyebrow.addClassName("eyebrow");
        H1 title = new H1("Notifications");
        title.addClassName("page-title");
        Div heading = new Div(eyebrow, title);
        heading.addClassName("page-heading");

        Tabs tabs = new Tabs(new Tab("All"), new Tab("Unread"));
        tabs.addSelectedChangeListener(e -> { unreadOnly = tabs.getSelectedIndex() == 1; renderList(); });
        Button markAll = new Button("Mark all as read", e -> { notifications.markAllRead(email); renderList(); });
        markAll.addThemeVariants(ButtonVariant.LUMO_TERTIARY);
        Div toolbar = new Div(tabs, markAll);
        toolbar.addClassName("notif-toolbar");

        list.addClassName("notif-page-list");
        add(heading, toolbar, list);
        renderList();
    }

    private void renderList() {
        list.removeAll();
        List<AppNotification> items = notifications.list(email, unreadOnly, PAGE_SIZE);
        if (items.isEmpty()) {
            Div empty = new Div(new Span(unreadOnly ? "Nothing unread." : "No notifications yet. Updates about your orders will show up here."));
            empty.addClassName("notif-empty");
            list.add(empty);
            return;
        }
        for (AppNotification n : items) list.add(NotificationItem.render(n, this::open));
    }

    private void open(AppNotification n) {
        notifications.markRead(email, n.getId());
        NotificationItem.open(n.getLink());
        renderList();
    }

    @Override
    protected void onAttach(AttachEvent event) {
        if (email == null) return;
        UI ui = event.getUI();
        registration = notifications.addListener(email, () -> {
            try { ui.access(this::renderList); } catch (RuntimeException ignored) { /* UI already closed */ }
        });
    }

    @Override
    protected void onDetach(DetachEvent event) {
        if (registration != null) { registration.remove(); registration = null; }
    }
}
