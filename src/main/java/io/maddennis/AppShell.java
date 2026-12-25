package io.maddennis;

import com.vaadin.flow.component.dependency.StyleSheet;
import com.vaadin.flow.component.page.AppShellConfigurator;
import com.vaadin.flow.component.page.Inline;
import com.vaadin.flow.component.page.Meta;
import com.vaadin.flow.component.page.Push;
import com.vaadin.flow.component.page.Viewport;
import com.vaadin.flow.server.AppShellSettings;
import com.vaadin.flow.theme.aura.Aura;

@StyleSheet(Aura.STYLESHEET)
@StyleSheet("styles.css") // Your custom styles
@Push
@Viewport("width=device-width, initial-scale=1, viewport-fit=cover")
@Meta(name = "mobile-web-app-capable", content = "yes")
@Meta(name = "apple-mobile-web-app-capable", content = "yes")
@Meta(name = "apple-mobile-web-app-status-bar-style", content = "default")
public class AppShell implements AppShellConfigurator {

    /** Makes the shop installable: web app manifest, icons and a small service worker (see sw.js). */
    @Override
    public void configurePage(AppShellSettings settings) {
        settings.addLink("manifest", "/tenant/manifest.webmanifest");   // written from the tenant's name and colour (ManifestController)
        settings.addLink("icon", "icons/favicon-32.png");
        settings.addLink("apple-touch-icon", "icons/apple-touch-icon.png");
        settings.addInlineWithContents(
                "if ('serviceWorker' in navigator) { window.addEventListener('load', function () {"
                        + " navigator.serviceWorker.register('/sw.js').catch(function () {}); }); }",
                Inline.Wrapping.JAVASCRIPT);
        // Phone alerts: the helper the "Turn on phone alerts" button uses (see PushToggle).
        settings.addInlineWithContents("""
if (!window.shopPush) {
  window.shopPush = (function () {
    function toKey(key) {
      var pad = '='.repeat((4 - key.length % 4) % 4);
      var raw = atob((key + pad).replace(/-/g, '+').replace(/_/g, '/'));
      var out = new Uint8Array(raw.length);
      for (var i = 0; i < raw.length; i++) out[i] = raw.charCodeAt(i);
      return out;
    }
    function supported() { return 'serviceWorker' in navigator && 'PushManager' in window && 'Notification' in window; }
    function isIos() { return /iphone|ipad|ipod/i.test(navigator.userAgent) || (navigator.platform === 'MacIntel' && navigator.maxTouchPoints > 1); }
    function standalone() { return window.navigator.standalone === true || window.matchMedia('(display-mode: standalone)').matches; }
    async function state() {
      if (!supported()) return (isIos() && !standalone()) ? 'ios-install' : 'unsupported';
      return Notification.permission === 'denied' ? 'denied' : 'ready';
    }
    async function current() { var reg = await navigator.serviceWorker.ready; return reg.pushManager.getSubscription(); }
    async function enable(key) {
      var perm = await Notification.requestPermission();      // first thing: it must come straight from the tap
      if (perm !== 'granted') return null;
      var reg = await navigator.serviceWorker.ready;
      var sub = await reg.pushManager.getSubscription();
      if (!sub) sub = await reg.pushManager.subscribe({ userVisibleOnly: true, applicationServerKey: toKey(key) });
      var j = sub.toJSON();
      return { endpoint: j.endpoint, p256dh: j.keys.p256dh, auth: j.keys.auth };
    }
    return { supported: supported, state: state, current: current, enable: enable };
  })();
}
""", Inline.Wrapping.JAVASCRIPT);
    }
}
