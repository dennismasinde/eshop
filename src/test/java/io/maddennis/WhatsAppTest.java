package io.maddennis;

import io.maddennis.ui.WhatsApp;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Plain unit tests for the click-to-chat link builder. */
class WhatsAppTest {

    @Test
    void normalisesTheNumberAndEncodesTheMessage() {
        String url = WhatsApp.url("0712 345 678", "Hello Wanjiru, order ET-1042 & more?");
        assertEquals("https://wa.me/254712345678?text=Hello%20Wanjiru%2C%20order%20ET-1042%20%26%20more%3F", url);
    }

    @Test
    void acceptsInternationalFormats() {
        assertTrue(WhatsApp.url("+254712345678", "Hi").startsWith("https://wa.me/254712345678?"));
        assertTrue(WhatsApp.url("254712345678", "Hi").startsWith("https://wa.me/254712345678?"));
    }

    @Test
    void fallsBackToDigitsForOtherNumbers() {
        assertTrue(WhatsApp.url("+44 7700 900123", "Hi").startsWith("https://wa.me/447700900123?"));
    }

    @Test
    void neverUsesPlusForSpaces() {
        assertFalse(WhatsApp.url("0712345678", "a b c").contains("+"));
    }
}
