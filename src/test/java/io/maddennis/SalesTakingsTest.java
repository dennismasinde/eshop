package io.maddennis;

import io.maddennis.order.OrderRepository;
import io.maddennis.sales.PaymentMethod;
import io.maddennis.sales.PosSale;
import io.maddennis.sales.PosSaleRepository;
import io.maddennis.sales.SalesReportService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** The cash / M-Pesa / card split the owner reads on the Shop sales page. */
class SalesTakingsTest {

    private OrderRepository orders;
    private PosSaleRepository sales;
    private SalesReportService reports;
    private final LocalDate day = LocalDate.of(2026, 11, 14);

    @BeforeEach
    void setUp() {
        orders = mock(OrderRepository.class);
        sales = mock(PosSaleRepository.class);
        reports = new SalesReportService(orders, sales);
    }

    @Test
    void splitsTakingsByPaymentMethodAndCashier() {
        when(sales.totalsByMethod(eq(PosSale.Status.COMPLETED), any(), any())).thenReturn(List.<Object[]>of(
                new Object[]{PaymentMethod.CASH, 3L, 12_000L},
                new Object[]{PaymentMethod.MPESA, 2L, 30_000L}));
        when(sales.totalsByMethod(eq(PosSale.Status.VOIDED), any(), any())).thenReturn(List.<Object[]>of(
                new Object[]{PaymentMethod.CASH, 1L, 2_500L}));
        when(sales.totalsByCashierAndMethod(eq(PosSale.Status.COMPLETED), any(), any())).thenReturn(List.<Object[]>of(
                new Object[]{"amina@shop.co.ke", PaymentMethod.CASH, 2L, 7_000L},
                new Object[]{"amina@shop.co.ke", PaymentMethod.MPESA, 2L, 30_000L},
                new Object[]{"joe@shop.co.ke", PaymentMethod.CASH, 1L, 5_000L}));

        var t = reports.shopTakings(day, day);

        assertEquals(12_000, t.cash());
        assertEquals(30_000, t.mpesa());
        assertEquals(0, t.card());                       // nothing paid by card: zero, not missing
        assertEquals(42_000, t.total());
        assertEquals(5, t.count());
        assertEquals(1, t.voidedCount());                // voided sales are reported but never counted
        assertEquals(2_500, t.voidedAmount());

        assertEquals(2, t.byCashier().size());
        var amina = t.byCashier().get(0);
        assertEquals("amina@shop.co.ke", amina.cashier());
        assertEquals(7_000, amina.cash());
        assertEquals(30_000, amina.mpesa());
        assertEquals(37_000, amina.total());
        assertEquals(4, amina.count());
        assertEquals(5_000, t.byCashier().get(1).cash());
    }

    @Test
    void emptyDayIsAllZeros() {
        var t = reports.shopTakings(day, day);
        assertEquals(0, t.total());
        assertEquals(0, t.cash());
        assertTrue(t.byCashier().isEmpty());
    }

    @Test
    void dayRangeIsInclusiveOfTheLastDayInNairobiTime() {
        assertEquals(SalesReportService.startOfDay(day.plusDays(1)), SalesReportService.endOfDay(day));
        assertEquals("2026-11-13T21:00:00Z", SalesReportService.startOfDay(day).toString());   // Nairobi is UTC+3
    }
}
