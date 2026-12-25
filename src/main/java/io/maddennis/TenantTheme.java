package io.maddennis;

import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Everything that makes one tenant's shop look and read like theirs, set from the environment:
 * <ul>
 *   <li>{@code SHOP_COLOR_PRIMARY}: buttons, links, the active menu item (default {@value #DEFAULT_PRIMARY})</li>
 *   <li>{@code SHOP_COLOR_SECONDARY}: the dark surface behind the hero and the admin menu (default {@value #DEFAULT_SECONDARY})</li>
 *   <li>{@code SHOP_COLOR_ACCENT}: the highlight colour, such as the highlighted words in the hero (default {@value #DEFAULT_ACCENT})</li>
 *   <li>{@code SHOP_HERO_EYEBROW}, {@code SHOP_HERO_TITLE}, {@code SHOP_HERO_ACCENT}, {@code SHOP_HERO_SUBTITLE}: the hero text</li>
 *   <li>{@code SHOP_TAGLINE}: the small caption under the shop name in the header</li>
 * </ul>
 * Colours are hex codes ({@code #0b806b}, {@code 0b806b} or {@code #0b8}). A value that is not a hex code is ignored,
 * with a warning in the log, and the default is used. The shades that go with each colour (hover, soft tint, readable
 * text on top of it) are worked out here, so a tenant only ever has to choose three colours.
 */
@Component
public class TenantTheme {

    public static final String DEFAULT_PRIMARY = "#0b806b";
    public static final String DEFAULT_SECONDARY = "#0f2a23";
    public static final String DEFAULT_ACCENT = "#9be564";

    private static final Logger log = LoggerFactory.getLogger(TenantTheme.class);
    private static final int WHITE = 0xffffff;
    private static final int BLACK = 0x000000;
    private static final int DARK_TEXT = 0x10181a;

    private final int primary;
    private final int secondary;
    private final int accent;
    private final boolean customSecondary;
    private final String heroEyebrow;
    private final String heroTitle;
    private final String heroAccent;
    private final String heroSubtitle;
    private final String tagline;

    public TenantTheme(@Value("${shop.color.primary:}") String primary,
                       @Value("${shop.color.secondary:}") String secondary,
                       @Value("${shop.color.accent:}") String accent,
                       @Value("${shop.hero.eyebrow:}") String heroEyebrow,
                       @Value("${shop.hero.title:}") String heroTitle,
                       @Value("${shop.hero.accent:}") String heroAccent,
                       @Value("${shop.hero.subtitle:}") String heroSubtitle,
                       @Value("${shop.tagline:}") String tagline) {
        this.primary = parse(primary, DEFAULT_PRIMARY, "SHOP_COLOR_PRIMARY");
        this.secondary = parse(secondary, DEFAULT_SECONDARY, "SHOP_COLOR_SECONDARY");
        this.accent = parse(accent, DEFAULT_ACCENT, "SHOP_COLOR_ACCENT");
        this.customSecondary = this.secondary != parse(DEFAULT_SECONDARY, DEFAULT_SECONDARY, "");
        this.heroEyebrow = text(heroEyebrow, "NEW ARRIVALS");
        this.heroTitle = text(heroTitle, "Great tech,");
        this.heroAccent = text(heroAccent, "fair prices.");
        this.heroSubtitle = text(heroSubtitle, "Phones, laptops, audio and gaming gear from brands you can trust.");
        this.tagline = text(tagline, "ELECTRONICS, DELIVERED");

        if (contrast(WHITE, this.secondary) < 4.5)
            log.warn("SHOP_COLOR_SECONDARY {} is too light for the white text that sits on it (contrast {}:1). Use a darker colour.",
                    hex(this.secondary), String.format(Locale.ROOT, "%.1f", contrast(WHITE, this.secondary)));
        if (contrast(this.accent, this.secondary) < 3)
            log.warn("SHOP_COLOR_ACCENT {} is hard to read on SHOP_COLOR_SECONDARY {} (contrast {}:1). Pick a lighter accent or a darker secondary.",
                    hex(this.accent), hex(this.secondary), String.format(Locale.ROOT, "%.1f", contrast(this.accent, this.secondary)));
        log.info("Theme: primary={} secondary={} accent={}", hex(this.primary), hex(this.secondary), hex(this.accent));
    }

    // ------------------------------------------------------------------ what the pages read

    public String primary() { return hex(primary); }
    public String secondary() { return hex(secondary); }
    public String accent() { return hex(accent); }
    /** The colour of the browser bar and the installed app's title bar. */
    public String themeColor() { return hex(primary); }
    public String heroEyebrow() { return heroEyebrow; }
    public String heroTitle() { return heroTitle; }
    public String heroAccent() { return heroAccent; }
    public String heroSubtitle() { return heroSubtitle; }
    public String tagline() { return tagline; }

    /** The CSS that puts the tenant's colours (and every shade that goes with them) on the page. */
    public String css() {
        StringBuilder b = new StringBuilder(":root:root{");
        v(b, "--shop-accent", hex(primary));
        v(b, "--shop-accent-strong", hex(mix(primary, BLACK, .25)));
        v(b, "--shop-soft", hex(mix(primary, WHITE, .92)));
        v(b, "--shop-lime", hex(accent));
        v(b, "--shop-dark", hex(secondary));
        v(b, "--shop-dark-lift", hex(mix(secondary, primary, .2)));
        v(b, "--on-accent", hex(readableOn(primary)));
        v(b, "--on-lime", hex(readableOn(accent)));
        v(b, "--shop-accent-rgb", rgb(primary));
        v(b, "--shop-accent-light-rgb", rgb(lighten(primary)));
        v(b, "--shop-lime-rgb", rgb(accent));
        v(b, "--shop-dark-rgb", rgb(secondary));
        v(b, "--aura-accent-color-light", hex(primary));   // focus rings, checkboxes and selections in Vaadin's own controls
        if (customSecondary) {                              // otherwise the admin menu keeps its default navy
            int side = mix(secondary, BLACK, .15);
            v(b, "--shop-sidebar", hex(side));
            v(b, "--shop-sidebar-raise", hex(mix(side, WHITE, .08)));
            v(b, "--shop-sidebar-raise2", hex(mix(side, WHITE, .14)));
            v(b, "--shop-sidebar-rgb", rgb(side));
        }
        return b.append('}').toString();
    }

    // ------------------------------------------------------------------ colour maths

    private static void v(StringBuilder b, String name, String value) { b.append(name).append(':').append(value).append(';'); }

    /** Accepts #rrggbb, rrggbb, #rgb and rgb. Anything else (or nothing) gives the fallback. */
    static int parse(String raw, String fallbackHex, String envName) {
        String fb = fallbackHex.startsWith("#") ? fallbackHex.substring(1) : fallbackHex;
        if (raw == null || raw.isBlank()) return Integer.parseInt(fb, 16);
        String s = raw.trim();
        if (s.startsWith("#")) s = s.substring(1);
        if (s.matches("[0-9a-fA-F]{3}")) s = "" + s.charAt(0) + s.charAt(0) + s.charAt(1) + s.charAt(1) + s.charAt(2) + s.charAt(2);
        if (!s.matches("[0-9a-fA-F]{6}")) {
            log.warn("{}='{}' is not a hex colour (like #0b806b); using {} instead.", envName, raw, fallbackHex);
            return Integer.parseInt(fb, 16);
        }
        return Integer.parseInt(s, 16);
    }

    private static String text(String raw, String fallback) { return raw == null || raw.isBlank() ? fallback : raw.trim(); }

    static String hex(int c) { return String.format(Locale.ROOT, "#%06x", c & 0xffffff); }

    static String rgb(int c) { return ((c >> 16) & 255) + "," + ((c >> 8) & 255) + "," + (c & 255); }

    /** t = 0 gives a, t = 1 gives b. */
    static int mix(int a, int b, double t) {
        int r = (int) Math.round(((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
        int g = (int) Math.round(((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
        int bl = (int) Math.round((a & 255) * (1 - t) + (b & 255) * t);
        return (r << 16) | (g << 8) | bl;
    }

    /** WCAG relative luminance. */
    static double luminance(int c) {
        double[] ch = {(c >> 16) & 255, (c >> 8) & 255, c & 255};
        for (int i = 0; i < 3; i++) {
            double x = ch[i] / 255.0;
            ch[i] = x <= 0.03928 ? x / 12.92 : Math.pow((x + 0.055) / 1.055, 2.4);
        }
        return 0.2126 * ch[0] + 0.7152 * ch[1] + 0.0722 * ch[2];
    }

    static double contrast(int a, int b) {
        double la = luminance(a), lb = luminance(b);
        return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
    }

    /** White or near-black, whichever reads better on this background. */
    static int readableOn(int background) {
        return contrast(WHITE, background) >= contrast(DARK_TEXT, background) ? WHITE : DARK_TEXT;
    }

    /** The same hue, lighter and a little softer: used for the glow in the hero. */
    static int lighten(int c) {
        double r = ((c >> 16) & 255) / 255.0, g = ((c >> 8) & 255) / 255.0, b = (c & 255) / 255.0;
        double max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b));
        double l = (max + min) / 2, h = 0, s = 0;
        double d = max - min;
        if (d > 0) {
            s = d / (1 - Math.abs(2 * l - 1));
            if (max == r) h = ((g - b) / d) % 6;
            else if (max == g) h = (b - r) / d + 2;
            else h = (r - g) / d + 4;
            h *= 60;
            if (h < 0) h += 360;
        }
        double ns = Math.min(1, s * 0.65), nl = 0.52;
        double cc = (1 - Math.abs(2 * nl - 1)) * ns;
        double x = cc * (1 - Math.abs((h / 60) % 2 - 1));
        double m = nl - cc / 2;
        double rr, gg, bb;
        if (h < 60) { rr = cc; gg = x; bb = 0; }
        else if (h < 120) { rr = x; gg = cc; bb = 0; }
        else if (h < 180) { rr = 0; gg = cc; bb = x; }
        else if (h < 240) { rr = 0; gg = x; bb = cc; }
        else if (h < 300) { rr = x; gg = 0; bb = cc; }
        else { rr = cc; gg = 0; bb = x; }
        return ((int) Math.round((rr + m) * 255) << 16) | ((int) Math.round((gg + m) * 255) << 8) | (int) Math.round((bb + m) * 255);
    }
}
