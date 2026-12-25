package io.maddennis;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class TenantThemeTest {

    private static TenantTheme theme(String primary, String secondary, String accent) {
        return new TenantTheme(primary, secondary, accent, "", "", "", "", "");
    }

    @Test
    void emptySettingsGiveTheDefaultShopLook() {
        TenantTheme t = theme("", "", "");
        assertEquals("#0b806b", t.primary());
        assertEquals("#0f2a23", t.secondary());
        assertEquals("#9be564", t.accent());
        assertEquals("NEW ARRIVALS", t.heroEyebrow());
        assertEquals("Great tech,", t.heroTitle());
        assertEquals("fair prices.", t.heroAccent());
        assertFalse(t.css().contains("--shop-sidebar"), "the admin menu keeps its default navy until a secondary colour is chosen");
    }

    @Test
    void acceptsHexWithOrWithoutHashAndShortForm() {
        assertEquals("#cc0000", theme("#CC0000", "", "").primary());
        assertEquals("#cc0000", theme("cc0000", "", "").primary());
        assertEquals("#ff8800", theme("#f80", "", "").primary());
        assertEquals("#cc0000", theme("  #cc0000  ", "", "").primary());
    }

    @Test
    void aValueThatIsNotAHexColourFallsBackToTheDefault() {
        assertEquals("#0b806b", theme("red", "", "").primary());
        assertEquals("#0b806b", theme("#12345", "", "").primary());
        assertEquals("#0f2a23", theme("", "not-a-colour", "").secondary());
    }

    @Test
    void textOnTheColourIsWhiteOnDarkAndDarkOnLight() {
        assertEquals(0xffffff, TenantTheme.readableOn(0x0b806b));
        assertEquals(0xffffff, TenantTheme.readableOn(0x1d4fb8));
        assertNotEquals(0xffffff, TenantTheme.readableOn(0xffd400), "yellow needs dark text");
        assertNotEquals(0xffffff, TenantTheme.readableOn(0x9be564), "the default lime needs dark text");
    }

    @Test
    void cssCarriesTheColoursAndTheirShades() {
        String css = theme("#cc0000", "#1a0a0a", "#ffd400").css();
        assertTrue(css.startsWith(":root:root{") && css.endsWith("}"));
        assertTrue(css.contains("--shop-accent:#cc0000;"));
        assertTrue(css.contains("--shop-dark:#1a0a0a;"));
        assertTrue(css.contains("--shop-lime:#ffd400;"));
        assertTrue(css.contains("--shop-accent-rgb:204,0,0;"));
        assertTrue(css.contains("--aura-accent-color-light:#cc0000;"));
        assertTrue(css.contains("--shop-sidebar:"), "a chosen secondary colour also colours the admin menu");
    }

    @Test
    void blankHeroTextFallsBackAndCustomTextIsKept() {
        TenantTheme t = new TenantTheme("", "", "", " ", "Dress well,", "every day.", "Clothes made in Nairobi.", "APPAREL, DELIVERED");
        assertEquals("NEW ARRIVALS", t.heroEyebrow());
        assertEquals("Dress well,", t.heroTitle());
        assertEquals("every day.", t.heroAccent());
        assertEquals("Clothes made in Nairobi.", t.heroSubtitle());
        assertEquals("APPAREL, DELIVERED", t.tagline());
    }

    @Test
    void mixingAndLighteningStayInRange() {
        assertEquals(0x000000, TenantTheme.mix(0x000000, 0xffffff, 0));
        assertEquals(0xffffff, TenantTheme.mix(0x000000, 0xffffff, 1));
        int light = TenantTheme.lighten(0x0b806b);
        assertTrue(TenantTheme.luminance(light) > TenantTheme.luminance(0x0b806b));
    }
}
