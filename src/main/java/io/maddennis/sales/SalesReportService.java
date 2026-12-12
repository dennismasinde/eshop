package io.maddennis.sales;

import io.maddennis.order.CustomerOrder;
import io.maddennis.order.OrderItem;
import io.maddennis.order.OrderRepository;
import io.maddennis.order.OrderStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;

/**
 * Sales figures across both channels. Counts PAID online orders and COMPLETED (not voided)
 * shop sales. Revenue is the amount actually taken: online includes the delivery fee and is
 * net of recorded refunds, shop is after any discount. The summary aggregates in memory
 * (fine for a single shop); the per-day till breakdown uses SQL group-by queries.
 */
@Service
public class SalesReportService {

    public static final ZoneId SHOP_ZONE = ZoneId.of("Africa/Nairobi");

    public record TopProduct(String name, long units, long itemSales) {}

    public record Summary(long onlineRevenue, long onlineCount, long shopRevenue, long shopCount,
                          Map<PaymentMethod, Long> shopRevenueByMethod, List<TopProduct> topProducts) {
        public long totalRevenue() { return onlineRevenue + shopRevenue; }
        public long totalCount() { return onlineCount + shopCount; }
    }

    /** Takings for one payment method: how many sales and how much. */
    public record MethodTotal(long count, long amount) {
        static final MethodTotal NONE = new MethodTotal(0, 0);
    }

    /** One cashier's completed sales split by how the customer paid. */
    public record CashierTakings(String cashier, long cash, long mpesa, long card, long count) {
        public long total() { return cash + mpesa + card; }
    }

    /**
     * What the till took over a period, by payment method: cash is what should be in the drawer,
     * M-Pesa and card are what should show up on the till's phone and card terminal. Voided sales
     * are left out of every figure and reported separately.
     */
    public record ShopTakings(Map<PaymentMethod, MethodTotal> byMethod, List<CashierTakings> byCashier,
                              long voidedCount, long voidedAmount) {
        public MethodTotal of(PaymentMethod m) { return byMethod.getOrDefault(m, MethodTotal.NONE); }
        public long cash() { return of(PaymentMethod.CASH).amount(); }
        public long mpesa() { return of(PaymentMethod.MPESA).amount(); }
        public long card() { return of(PaymentMethod.CARD).amount(); }
        public long total() { return cash() + mpesa() + card(); }
        public long count() { return byMethod.values().stream().mapToLong(MethodTotal::count).sum(); }
    }

    /** Online (Pesapal) money for a period: paid in, refunded out. Never part of the till. */
    public record OnlineTakings(long paid, long paidCount, long refunded, long refundedCount) {
        public long net() { return paid - refunded; }
    }

    private final OrderRepository orders;
    private final PosSaleRepository sales;

    public SalesReportService(OrderRepository orders, PosSaleRepository sales) {
        this.orders = orders;
        this.sales = sales;
    }

    public static Instant startOfToday() { return LocalDate.now(SHOP_ZONE).atStartOfDay(SHOP_ZONE).toInstant(); }
    public static Instant daysAgo(int days) { return LocalDate.now(SHOP_ZONE).minusDays(days - 1L).atStartOfDay(SHOP_ZONE).toInstant(); }

    /** Start of the given calendar day in the shop's time zone. */
    public static Instant startOfDay(LocalDate day) { return day.atStartOfDay(SHOP_ZONE).toInstant(); }
    /** Exclusive end of the range that finishes on {@code lastDay}. */
    public static Instant endOfDay(LocalDate lastDay) { return lastDay.plusDays(1).atStartOfDay(SHOP_ZONE).toInstant(); }

    /** Till takings from the start of {@code firstDay} to the end of {@code lastDay}, by payment method and cashier. */
    @Transactional(readOnly = true)
    public ShopTakings shopTakings(LocalDate firstDay, LocalDate lastDay) {
        Instant from = startOfDay(firstDay), to = endOfDay(lastDay);
        Map<PaymentMethod, MethodTotal> byMethod = new EnumMap<>(PaymentMethod.class);
        for (Object[] r : sales.totalsByMethod(PosSale.Status.COMPLETED, from, to))
            byMethod.put((PaymentMethod) r[0], new MethodTotal(((Number) r[1]).longValue(), ((Number) r[2]).longValue()));

        Map<String, long[]> perCashier = new LinkedHashMap<>();       // cashier -> {cash, mpesa, card, count}
        for (Object[] r : sales.totalsByCashierAndMethod(PosSale.Status.COMPLETED, from, to)) {
            long[] a = perCashier.computeIfAbsent((String) r[0], k -> new long[4]);
            long amount = ((Number) r[3]).longValue();
            switch ((PaymentMethod) r[1]) {
                case CASH -> a[0] += amount;
                case MPESA -> a[1] += amount;
                case CARD -> a[2] += amount;
            }
            a[3] += ((Number) r[2]).longValue();
        }
        List<CashierTakings> cashiers = perCashier.entrySet().stream()
                .map(e -> new CashierTakings(e.getKey(), e.getValue()[0], e.getValue()[1], e.getValue()[2], e.getValue()[3]))
                .toList();

        long voidedCount = 0, voidedAmount = 0;
        for (Object[] r : sales.totalsByMethod(PosSale.Status.VOIDED, from, to)) {
            voidedCount += ((Number) r[1]).longValue();
            voidedAmount += ((Number) r[2]).longValue();
        }
        return new ShopTakings(byMethod, cashiers, voidedCount, voidedAmount);
    }

    /** Online orders paid, and refunds recorded, between the two days (inclusive). */
    @Transactional(readOnly = true)
    public OnlineTakings onlineTakings(LocalDate firstDay, LocalDate lastDay) {
        Instant from = startOfDay(firstDay), to = endOfDay(lastDay);
        List<CustomerOrder> paid = orders.findByStatusAndPaidAtGreaterThanEqualAndPaidAtLessThan(OrderStatus.PAID, from, to);
        List<CustomerOrder> refunded = orders.findByRefundedAtGreaterThanEqualAndRefundedAtLessThan(from, to);
        return new OnlineTakings(paid.stream().mapToLong(CustomerOrder::getTotal).sum(), paid.size(),
                refunded.stream().mapToLong(CustomerOrder::getRefundAmountValue).sum(), refunded.size());
    }

    @Transactional(readOnly = true)
    public Summary summary(Instant since, int topN) {
        List<CustomerOrder> paidOnline = orders.findByStatusAndPaidAtGreaterThanEqual(OrderStatus.PAID, since);
        List<CustomerOrder> online = paidOnline.stream().filter(o -> !o.isFullyRefunded()).toList();   // fully refunded orders no longer count as sales
        List<PosSale> shop = sales.findByStatusAndCreatedAtGreaterThanEqual(PosSale.Status.COMPLETED, since);

        long refundedSince = orders.findByRefundedAtGreaterThanEqualAndRefundedAtLessThan(since, Instant.now().plusSeconds(60)).stream()
                .mapToLong(CustomerOrder::getRefundAmountValue).sum();
        long onlineRevenue = paidOnline.stream().mapToLong(CustomerOrder::getTotal).sum() - refundedSince;
        long shopRevenue = shop.stream().mapToLong(PosSale::getTotal).sum();

        Map<PaymentMethod, Long> byMethod = new EnumMap<>(PaymentMethod.class);
        for (PosSale s : shop) byMethod.merge(s.getPaymentMethod(), s.getTotal(), Long::sum);

        Map<Long, long[]> perProduct = new HashMap<>();   // id -> {units, itemSales}
        Map<Long, String> names = new HashMap<>();
        for (CustomerOrder o : online) for (OrderItem i : o.getItems()) {
            long[] a = perProduct.computeIfAbsent(i.getProductId(), k -> new long[2]);
            a[0] += i.getQuantity(); a[1] += i.getLineTotal(); names.put(i.getProductId(), i.getProductName());
        }
        for (PosSale s : shop) for (PosSaleItem i : s.getItems()) {
            long[] a = perProduct.computeIfAbsent(i.getProductId(), k -> new long[2]);
            a[0] += i.getQuantity(); a[1] += i.getLineTotal(); names.put(i.getProductId(), i.getProductName());
        }
        List<TopProduct> top = perProduct.entrySet().stream()
                .map(e -> new TopProduct(names.get(e.getKey()), e.getValue()[0], e.getValue()[1]))
                .sorted(Comparator.comparingLong(TopProduct::itemSales).reversed())
                .limit(topN).toList();

        return new Summary(onlineRevenue, online.size(), shopRevenue, shop.size(), byMethod, top);
    }
}
