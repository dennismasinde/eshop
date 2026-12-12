package io.maddennis;

import io.maddennis.auth.AuthService;
import io.maddennis.cart.CartLine;
import io.maddennis.cart.CartService;
import io.maddennis.order.DeliveryFeeService;
import io.maddennis.order.KenyaCounties;
import io.maddennis.order.PhoneNumbers;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

/** Plain unit tests: no Spring context, no database, no network. */
class ShopLogicTest {

    @Test
    void normalizesKenyanPhoneFormats() {
        assertEquals("254712345678", PhoneNumbers.normalizeKenyan("0712345678"));
        assertEquals("254712345678", PhoneNumbers.normalizeKenyan(" 0712-345 678 "));
        assertEquals("254712345678", PhoneNumbers.normalizeKenyan("+254712345678"));
        assertEquals("254112345678", PhoneNumbers.normalizeKenyan("0112345678"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"071234567", "07123456789", "07123abcde", "+255712345678", "0812345678", "  ", ""})
    void rejectsInvalidPhones(String phone) {
        assertThrows(IllegalArgumentException.class, () -> PhoneNumbers.normalizeKenyan(phone));
        assertFalse(PhoneNumbers.isValidKenyan(phone));
    }

    @Test
    void kenyaHas47UniqueCounties() {
        assertEquals(47, KenyaCounties.ALL.size());
        assertEquals(47, KenyaCounties.ALL.stream().distinct().count());
    }

    @Test
    void deliveryFeeIsCheaperInNairobi() {
        DeliveryFeeService fees = new DeliveryFeeService(300, 600);
        assertEquals(300, fees.feeFor("Nairobi"));
        assertEquals(300, fees.feeFor(" nairobi "));
        assertEquals(600, fees.feeFor("Mombasa"));
        assertEquals(600, fees.feeFor(null));
    }

    @Test
    void shopConfigFormatsMoney() {
        assertEquals("KES 24,999", new ShopConfig("Eshop", "KES").money(24999));
    }

    @Test
    void cartRespectsStockAndLineLimits() {
        CartService cart = new CartService(new AuthService(null), null);
        cart.add(1, 2, 25);
        cart.add(1, 1, 25);
        assertEquals(3, cart.itemCount());

        cart.add(1, 50, 25);                       // capped at MAX_PER_LINE
        assertEquals(CartService.MAX_PER_LINE, cart.itemCount());

        cart.add(2, 5, 3);                         // capped at stock
        assertEquals(3, quantityOf(cart, 2));

        cart.add(3, 1, 0);                         // out of stock: not added
        assertEquals(0, quantityOf(cart, 3));

        cart.setQuantity(2, 0, 3);                 // zero removes the line
        assertEquals(0, quantityOf(cart, 2));
    }

    @Test
    void cartNotifiesListenersUntilRemoved() {
        CartService cart = new CartService(new AuthService(null), null);
        int[] last = {-1};
        var registration = cart.addCountListener(n -> last[0] = n);
        cart.add(1, 2, 10);
        assertEquals(2, last[0]);
        registration.remove();
        cart.add(1, 1, 10);
        assertEquals(2, last[0]);                  // unchanged: listener was removed
    }

    private static int quantityOf(CartService cart, long productId) {
        return cart.lines().stream().filter(l -> l.productId() == productId)
                .mapToInt(CartLine::quantity).findFirst().orElse(0);
    }
}
