package io.maddennis;

import io.maddennis.auth.AdminAccount;
import io.maddennis.auth.AdminRole;
import io.maddennis.catalog.Category;
import io.maddennis.catalog.Product;
import io.maddennis.catalog.ProductRepository;
import io.maddennis.inventory.InventoryService;
import io.maddennis.inventory.MovementType;
import io.maddennis.sales.PaymentMethod;
import io.maddennis.sales.PosSale;
import io.maddennis.sales.PosSaleRepository;
import io.maddennis.sales.PosService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** Plain unit tests with mocked repositories: no Spring context, no database. */
class PosServiceTest {

    private ProductRepository products;
    private PosSaleRepository sales;
    private InventoryService inventory;
    private PosService pos;
    private Product phone;
    private final AdminAccount cashier = new AdminAccount("till@shop.co.ke", AdminRole.CASHIER);

    @BeforeEach
    void setUp() {
        products = mock(ProductRepository.class);
        sales = mock(PosSaleRepository.class);
        inventory = mock(InventoryService.class);
        pos = new PosService(products, sales, inventory, new ShopConfig("Eshop", "KES"));

        phone = new Product("Phone X", "Acme", new Category("PHONES", "Phones", 1), "d", "s", 10_000, 5);
        ReflectionTestUtils.setField(phone, "id", 1L);
        when(products.findAllById(any())).thenReturn(List.of(phone));
        when(sales.save(any(PosSale.class))).thenAnswer(inv -> inv.getArgument(0));
        when(inventory.tryRemove(anyLong(), anyInt(), any(), anyString(), anyString())).thenReturn(true);
    }

    private static PosService.Request cash(long discount, int qty) {
        return new PosService.Request(List.of(new PosService.Line(1L, qty)), discount, PaymentMethod.CASH, null, null, null);
    }

    @Test
    void sellsAtDatabasePriceAndTakesStock() {
        PosSale sale = pos.sell(cashier, cash(500, 2));
        assertEquals(20_000, sale.getSubtotal());
        assertEquals(500, sale.getDiscount());
        assertEquals(19_500, sale.getTotal());
        assertTrue(sale.getReceiptNumber().startsWith("SH-"));
        verify(inventory).tryRemove(eq(1L), eq(2), eq(MovementType.SHOP_SALE), eq(sale.getReceiptNumber()), eq("till@shop.co.ke"));
    }

    @Test
    void mergesDuplicateLines() {
        var req = new PosService.Request(List.of(new PosService.Line(1L, 1), new PosService.Line(1L, 2)),
                0, PaymentMethod.CASH, null, null, null);
        PosSale sale = pos.sell(cashier, req);
        assertEquals(30_000, sale.getTotal());
        assertEquals(1, sale.getItems().size());
        verify(inventory, times(1)).tryRemove(eq(1L), eq(3), any(), anyString(), anyString());
    }

    @Test
    void rejectsDiscountAboveSubtotalAndNegativeDiscount() {
        assertThrows(IllegalArgumentException.class, () -> pos.sell(cashier, cash(10_001, 1)));
        assertThrows(IllegalArgumentException.class, () -> pos.sell(cashier, cash(-1, 1)));
        verifyNoInteractions(inventory);
    }

    @Test
    void failsWholeSaleWhenStockIsShort() {
        when(inventory.tryRemove(anyLong(), anyInt(), any(), anyString(), anyString())).thenReturn(false);
        assertThrows(IllegalStateException.class, () -> pos.sell(cashier, cash(0, 9)));
        verify(sales, never()).save(any());
    }

    @Test
    void mpesaNeedsConfirmationCode() {
        var noCode = new PosService.Request(List.of(new PosService.Line(1L, 1)), 0, PaymentMethod.MPESA, " ", null, null);
        assertThrows(IllegalArgumentException.class, () -> pos.sell(cashier, noCode));
        var withCode = new PosService.Request(List.of(new PosService.Line(1L, 1)), 0, PaymentMethod.MPESA, "ra12xyz", null, "0712 345 678");
        PosSale sale = pos.sell(cashier, withCode);
        assertEquals("RA12XYZ", sale.getPaymentReference());
        assertEquals("254712345678", sale.getCustomerPhone());
    }

    @Test
    void onlySellerRolesMaySell() {
        assertThrows(SecurityException.class, () -> pos.sell(new AdminAccount("pm@shop.co.ke", AdminRole.PRODUCT_MANAGER), cash(0, 1)));
        assertThrows(SecurityException.class, () -> pos.sell(new AdminAccount("om@shop.co.ke", AdminRole.ORDER_MANAGER), cash(0, 1)));
        AdminAccount disabled = new AdminAccount("old@shop.co.ke", AdminRole.CASHIER);
        disabled.setEnabled(false);
        assertThrows(SecurityException.class, () -> pos.sell(disabled, cash(0, 1)));
        assertThrows(SecurityException.class, () -> pos.sell(null, cash(0, 1)));
    }

    @Test
    void voidingRestocksOnceAndIsRestrictedToAdmins() {
        PosSale sale = pos.sell(cashier, cash(0, 2));
        when(sales.lockByReceiptNumber(sale.getReceiptNumber())).thenReturn(Optional.of(sale));

        assertThrows(SecurityException.class, () -> pos.voidSale(cashier, sale.getReceiptNumber(), "mistake"));
        AdminAccount admin = new AdminAccount("boss@shop.co.ke", AdminRole.ADMIN);
        assertThrows(IllegalArgumentException.class, () -> pos.voidSale(admin, sale.getReceiptNumber(), " "));

        pos.voidSale(admin, sale.getReceiptNumber(), "wrong item");
        assertEquals(PosSale.Status.VOIDED, sale.getStatus());
        verify(inventory).add(eq(1L), eq(2), eq(MovementType.SHOP_VOID), eq(sale.getReceiptNumber()), eq("boss@shop.co.ke"), eq("wrong item"));
        assertThrows(IllegalStateException.class, () -> pos.voidSale(admin, sale.getReceiptNumber(), "again"));
    }
}
