package io.maddennis;

import io.maddennis.payment.PesapalNames;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PesapalNamesTest {

    private static void assertValid(PesapalNames.Parts p) {
        for (String s : new String[]{p.first(), p.middle(), p.last()}) {
            assertTrue(!s.isEmpty() && s.matches("[A-Za-z0-9._:-]+"), "invalid for Pesapal: '" + s + "'");
        }
    }

    @Test
    void twoNamesGetPlaceholderMiddle() {
        var p = PesapalNames.split("Dennis Masinde");
        assertEquals(new PesapalNames.Parts("Dennis", "-", "Masinde"), p);
    }

    @Test
    void threeOrMoreNamesFillMiddle() {
        assertEquals(new PesapalNames.Parts("Dennis", "Wanjala", "Masinde"), PesapalNames.split("Dennis Wanjala Masinde"));
        assertEquals(new PesapalNames.Parts("Mary", "Anne-Grace", "Otieno"), PesapalNames.split("Mary Anne Grace Otieno"));
    }

    @Test
    void singleOrMissingNamesStillValid() {
        assertEquals(new PesapalNames.Parts("Dennis", "-", "-"), PesapalNames.split("  Dennis "));
        assertEquals(new PesapalNames.Parts("Customer", "-", "-"), PesapalNames.split("   "));
        assertEquals(new PesapalNames.Parts("Customer", "-", "-"), PesapalNames.split(null));
    }

    @Test
    void stripsApostrophesAccentsAndSymbols() {
        var p = PesapalNames.split("Brian O'Connor-Wanjiků (Jr)");
        assertEquals("Brian", p.first());
        assertEquals("Jr", p.last());
        assertValid(p);
        assertValid(PesapalNames.split("Zoë  Müller"));
        assertValid(PesapalNames.split("@@@ ###"));
    }
}
