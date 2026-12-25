package io.maddennis;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** The web app manifest, written from the tenant's name and colour so an installed shop carries its own brand. */
@RestController
public class ManifestController {

    private final ShopConfig shop;
    private final TenantTheme theme;

    public ManifestController(ShopConfig shop, TenantTheme theme) {
        this.shop = shop;
        this.theme = theme;
    }

    @GetMapping(value = "/tenant/manifest.webmanifest", produces = "application/manifest+json")
    public Map<String, Object> manifest() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", shop.name());
        m.put("short_name", shop.name());
        m.put("description", shop.name());
        m.put("id", "/");
        m.put("start_url", "/?source=pwa");
        m.put("scope", "/");
        m.put("display", "standalone");
        m.put("orientation", "portrait-primary");
        m.put("background_color", "#ffffff");
        m.put("theme_color", theme.themeColor());
        m.put("icons", List.of(
                icon("/icons/icon-192.png", "192x192", "any"),
                icon("/icons/icon-512.png", "512x512", "any"),
                icon("/icons/icon-maskable-512.png", "512x512", "maskable")));
        return m;
    }

    private static Map<String, Object> icon(String src, String sizes, String purpose) {
        Map<String, Object> i = new LinkedHashMap<>();
        i.put("src", src);
        i.put("sizes", sizes);
        i.put("type", "image/png");
        i.put("purpose", purpose);
        return i;
    }
}
