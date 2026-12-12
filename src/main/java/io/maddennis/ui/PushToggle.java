package io.maddennis.ui;

import com.vaadin.flow.component.AttachEvent;
import com.vaadin.flow.component.ClientCallable;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import io.maddennis.notify.WebPushService;

/**
 * "Turn on phone alerts" / "Turn off phone alerts" in the bell's dropdown.
 *
 * The browser's permission question must be asked straight from the tap, so the click handler is attached on the
 * client (see window.shopPush in AppShell) and only reports the result to the server afterwards. The button hides
 * itself where phone alerts cannot work, and explains what to do on an iPhone that has not installed the app.
 */
final class PushToggle extends Button {

    private static final String WIRE = """
            const el = this, key = $0;
            if (!el.__pushWired) {
              el.__pushWired = true;
              el.__pushRefresh = async () => {
                const st = await window.shopPush.state();
                if (st === 'unsupported') { el.style.display = 'none'; return; }
                el.style.display = '';
                if (st === 'ios-install') { el.textContent = 'For phone alerts, add this app to your Home Screen'; el.disabled = true; el.__pushOn = false; return; }
                if (st === 'denied') { el.textContent = 'Phone alerts are blocked in your browser settings'; el.disabled = true; el.__pushOn = false; return; }
                el.disabled = false;
                let on = false;
                try {
                  const sub = await window.shopPush.current();
                  if (sub) on = await el.$server.isSubscribed(sub.endpoint);
                } catch (e) { console.warn('[push]', e); }
                el.__pushOn = on;
                el.textContent = on ? 'Turn off phone alerts' : 'Turn on phone alerts';
              };
              el.addEventListener('click', async () => {
                try {
                  if (el.__pushOn) {
                    const sub = await window.shopPush.current();
                    if (sub) { const ep = sub.endpoint; await sub.unsubscribe(); await el.$server.unsubscribed(ep); }
                  } else {
                    const s = await window.shopPush.enable(key);
                    if (s) await el.$server.subscribed(s.endpoint, s.p256dh, s.auth);
                  }
                } catch (e) { console.warn('[push]', e); }
                el.__pushRefresh();
              });
            }
            el.__pushRefresh();
            """;

    private final WebPushService push;
    private final String email;

    PushToggle(WebPushService push, String email) {
        super("Turn on phone alerts");
        this.push = push;
        this.email = email;
        addClassName("push-toggle");
        addThemeVariants(ButtonVariant.LUMO_TERTIARY, ButtonVariant.LUMO_SMALL);
        getElement().getStyle().set("display", "none");        // shown by the script once it knows alerts can work here
    }

    @Override
    protected void onAttach(AttachEvent event) {
        super.onAttach(event);
        if (push.enabled()) getElement().executeJs(WIRE, push.publicKey());
    }

    @ClientCallable
    public boolean isSubscribed(String endpoint) {
        return push.isSubscribed(email, endpoint);
    }

    @ClientCallable
    public void subscribed(String endpoint, String p256dh, String auth) {
        push.subscribe(email, endpoint, p256dh, auth);
    }

    @ClientCallable
    public void unsubscribed(String endpoint) {
        push.unsubscribe(email, endpoint);
    }
}
