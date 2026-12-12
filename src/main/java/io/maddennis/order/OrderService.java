package io.maddennis.order;

import io.maddennis.auth.AdminAccount;
import io.maddennis.auth.AdminAccountRepository;
import io.maddennis.auth.AdminRole;
import io.maddennis.auth.ShopUser;
import io.maddennis.ShopConfig;
import io.maddennis.inventory.InventoryService;
import io.maddennis.inventory.MovementType;
import io.maddennis.notify.OrderNotifier;
import io.maddennis.cart.CartLine;
import io.maddennis.cart.PricedCart;
import io.maddennis.cart.PricingService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;

@Service
public class OrderService {

    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"; // no 0/O/1/I
    private static final SecureRandom RANDOM = new SecureRandom();

    private final OrderRepository orders;
    private final PricingService pricing;
    private final DeliveryFeeService fees;
    private final ShopConfig shop;
    private final InventoryService inventory;
    private final AdminAccountRepository admins;
    private final OrderNotifier notifier;

    private static final Logger log = LoggerFactory.getLogger(OrderService.class);
    private static final int MAX_NOTE = 255;

    public OrderService(OrderRepository orders, PricingService pricing, DeliveryFeeService fees, ShopConfig shop,
                        InventoryService inventory, AdminAccountRepository admins, OrderNotifier notifier) {
        this.orders = orders;
        this.pricing = pricing;
        this.fees = fees;
        this.shop = shop;
        this.inventory = inventory;
        this.admins = admins;
        this.notifier = notifier;
    }

    /**
     * Creates a PENDING_PAYMENT order. Everything is recomputed here from the database
     * (prices, stock, delivery fee) - nothing from the browser is trusted.
     */
    @Transactional
    public CustomerOrder placeOrder(ShopUser user, List<CartLine> cart, DeliveryDetails d) {
        PricedCart priced = pricing.price(cart);
        if (priced.isEmpty()) throw new IllegalStateException("Your cart is empty.");
        if (priced.hasIssues()) throw new IllegalStateException(priced.issues().get(0));
        if (!KenyaCounties.ALL.contains(d.county())) throw new IllegalArgumentException("Choose a valid county.");
        String phone = PhoneNumbers.normalizeKenyan(d.phone());
        if (isBlank(d.town()) || isBlank(d.address())) throw new IllegalArgumentException("Enter your delivery town and address.");

        long fee = fees.feeFor(d.county());
        CustomerOrder order = new CustomerOrder(newOrderNumber(), user.googleSub(), user.email(),
                isBlank(d.fullName()) ? user.displayName() : d.fullName().trim(),
                new DeliveryDetails(d.fullName(), phone, d.county(), d.town().trim(), d.address().trim(), emptyToNull(d.notes())),
                phone, priced.subtotal(), fee, shop.currency());
        for (PricedCart.PricedLine l : priced.lines()) {
            order.addItem(l.product().getId(), l.product().getName(), l.product().getPrice(), l.quantity());
        }
        // Reserve the stock now, so a shop sale or another shopper can't take it while this order awaits payment.
        // Any failure rolls the whole transaction back, including reservations already made.
        for (PricedCart.PricedLine l : priced.lines()) {
            if (!inventory.tryRemove(l.product().getId(), l.quantity(), MovementType.ONLINE_RESERVED,
                    order.getOrderNumber(), user.email())) {
                throw new IllegalStateException(l.product().getName() + " has just sold out. Please review your cart.");
            }
        }
        return orders.save(order);
    }

    /** Cancels an order that is still awaiting payment and returns its reserved stock. */
    @Transactional
    public void cancelPending(String orderNumber, String actor) {
        CustomerOrder o = orders.lockByOrderNumber(orderNumber)
                .orElseThrow(() -> new IllegalArgumentException("Order not found."));
        if (o.getStatus() != OrderStatus.PENDING_PAYMENT)
            throw new IllegalStateException("Only orders awaiting payment can be cancelled.");
        o.updateStatus(OrderStatus.CANCELLED);
        for (OrderItem i : o.getItems()) {
            inventory.add(i.getProductId(), i.getQuantity(), MovementType.ONLINE_RELEASED, o.getOrderNumber(), actor, null);
        }
        notifier.orderCancelled(o, actor);
    }

    @Transactional(readOnly = true)
    public Optional<CustomerOrder> findForUser(String orderNumber, ShopUser user) {
        return orders.findWithItemsByOrderNumber(orderNumber).filter(o -> o.getCustomerSub().equals(user.googleSub()));
    }

    @Transactional(readOnly = true)
    public List<CustomerOrder> listForUser(ShopUser user) {
        return orders.findByCustomerSubOrderByCreatedAtDesc(user.googleSub());
    }


    // ------------------------------------------------------------------ admin: listing

    /** Orders placed in [from, to), newest first (up to 500). Items are not loaded. */
    @Transactional(readOnly = true)
    public List<CustomerOrder> listPlacedBetween(Instant from, Instant to) {
        return orders.findTop500ByCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtDesc(from, to);
    }

    @Transactional(readOnly = true)
    public CustomerOrder details(String orderNumber) {
        return orders.findWithItemsByOrderNumber(orderNumber)
                .orElseThrow(() -> new IllegalArgumentException("Order not found."));
    }

    /** People an order can be handed to: enabled accounts that may deliver. */
    @Transactional(readOnly = true)
    public List<AdminAccount> deliveryPeople() {
        return admins.findAllByOrderByEmailAsc().stream()
                .filter(a -> a.isEnabled() && a.getRole().canDeliver()).toList();
    }

    /** Orders still to be delivered by this person, oldest dispatch first. */
    @Transactional(readOnly = true)
    public List<CustomerOrder> activeDeliveries(String email) {
        return orders.findByAssignedToIgnoreCaseAndFulfilmentOrderByDispatchedAtAsc(
                AdminAccount.normalize(email), FulfilmentStatus.OUT_FOR_DELIVERY);
    }

    /** Their latest finished deliveries (delivered or failed). */
    @Transactional(readOnly = true)
    public List<CustomerOrder> recentDeliveries(String email) {
        return orders.findTop30ByAssignedToIgnoreCaseAndFulfilmentInOrderByDeliveryUpdatedAtDesc(
                AdminAccount.normalize(email), EnumSet.of(FulfilmentStatus.DELIVERED, FulfilmentStatus.DELIVERY_FAILED));
    }

    // ------------------------------------------------------------------ admin: delivery

    /**
     * Hands a PAID order to a delivery person. Also used to send a failed delivery out again or to
     * reassign one that is already out. Only order managers and owners may do this.
     */
    @Transactional
    public CustomerOrder dispatch(AdminAccount actor, String orderNumber, String deliveryPersonEmail) {
        requireEnabled(actor);
        if (!actor.getRole().canManageOrders()) throw new SecurityException("You are not allowed to dispatch orders.");
        CustomerOrder o = lock(orderNumber);
        requireDeliverable(o);
        if (o.getFulfilment() == FulfilmentStatus.DELIVERED) throw new IllegalStateException("This order has already been delivered.");
        String email = AdminAccount.normalize(deliveryPersonEmail);
        AdminAccount person = admins.findByEmailIgnoreCase(email).filter(AdminAccount::isEnabled)
                .orElseThrow(() -> new IllegalArgumentException("Choose a delivery person."));
        if (!person.getRole().canDeliver()) throw new IllegalArgumentException(person.getEmail() + " does not have the delivery role.");
        FulfilmentStatus before = o.getFulfilment();
        String previous = o.getAssignedTo();
        o.dispatchTo(person.getEmail());
        notifier.dispatched(o, person.getEmail(), before, previous, actor.getEmail());
        log.info("ORDER DISPATCHED: {} to {} by {}", o.getOrderNumber(), person.getEmail(), actor.getEmail());
        return o;
    }

    /** Records a successful delivery. A delivery person can only do this for orders assigned to them. */
    @Transactional
    public CustomerOrder markDelivered(AdminAccount actor, String orderNumber, String note) {
        CustomerOrder o = lock(orderNumber);
        requireMayRecordDelivery(actor, o);
        o.recordDelivered(actor.getEmail(), clean(note));
        notifier.delivered(o, actor.getEmail());
        log.info("ORDER DELIVERED: {} by {}", o.getOrderNumber(), actor.getEmail());
        return o;
    }

    /** Records a failed delivery attempt; a reason is required so the shop knows what to do next. */
    @Transactional
    public CustomerOrder markDeliveryFailed(AdminAccount actor, String orderNumber, String reason) {
        if (reason == null || reason.isBlank()) throw new IllegalArgumentException("Say why the delivery failed.");
        CustomerOrder o = lock(orderNumber);
        requireMayRecordDelivery(actor, o);
        o.recordDeliveryFailed(actor.getEmail(), clean(reason));
        notifier.deliveryFailed(o, actor.getEmail(), o.getDeliveryNote());
        log.info("ORDER DELIVERY FAILED: {} by {} ({})", o.getOrderNumber(), actor.getEmail(), o.getDeliveryNote());
        return o;
    }

    // ------------------------------------------------------------------ admin: refunds

    /**
     * Records that a PAID order was refunded. This does not move any money: refund the customer in Pesapal
     * (or by M-Pesa) first, then record it here so the sales figures stay right. Optionally puts the goods
     * back into stock. Limited to owners.
     */
    @Transactional
    public CustomerOrder refund(AdminAccount actor, String orderNumber, long amount, String reason, boolean returnToStock) {
        requireEnabled(actor);
        if (!actor.getRole().canRefund()) throw new SecurityException("Only an administrator can record a refund.");
        if (reason == null || reason.isBlank()) throw new IllegalArgumentException("Give a reason for the refund.");
        CustomerOrder o = lock(orderNumber);
        if (o.getStatus() != OrderStatus.PAID) throw new IllegalStateException("Only paid orders can be refunded.");
        if (o.isRefunded()) throw new IllegalStateException("This order has already been refunded.");
        if (o.getFulfilment() == FulfilmentStatus.OUT_FOR_DELIVERY)
            throw new IllegalStateException("This order is out for delivery. Record the delivery outcome first.");
        if (amount <= 0 || amount > o.getTotal())
            throw new IllegalArgumentException("The refund must be between 1 and " + shop.money(o.getTotal()) + ".");
        o.recordRefund(amount, clean(reason), actor.getEmail());
        notifier.refunded(o, amount);
        if (returnToStock) {
            for (OrderItem i : o.getItems()) {
                inventory.add(i.getProductId(), i.getQuantity(), MovementType.REFUND_RESTOCK, o.getOrderNumber(),
                        actor.getEmail(), "Refund");
            }
        }
        log.info("ORDER REFUNDED: {} amount={} restocked={} by {}", o.getOrderNumber(), amount, returnToStock, actor.getEmail());
        return o;
    }

    // ------------------------------------------------------------------ rules

    private CustomerOrder lock(String orderNumber) {
        return orders.lockByOrderNumber(orderNumber).orElseThrow(() -> new IllegalArgumentException("Order not found."));
    }

    private static void requireEnabled(AdminAccount actor) {
        if (actor == null || !actor.isEnabled()) throw new SecurityException("Your administrator access has ended.");
    }

    private static void requireDeliverable(CustomerOrder o) {
        if (o.getStatus() != OrderStatus.PAID) throw new IllegalStateException("Only paid orders can be delivered.");
        if (o.isRefunded()) throw new IllegalStateException("This order has been refunded.");
    }

    /** A delivery person may only act on their own orders; owners and order managers may act on any. */
    private static void requireMayRecordDelivery(AdminAccount actor, CustomerOrder o) {
        requireEnabled(actor);
        AdminRole r = actor.getRole();
        if (!(r.canDeliver() || r.canManageOrders())) throw new SecurityException("You are not allowed to record deliveries.");
        if (r == AdminRole.DELIVERY && !actor.getEmail().equalsIgnoreCase(o.getAssignedTo()))
            throw new SecurityException("This order is not assigned to you.");
        requireDeliverable(o);
        if (o.getFulfilment() != FulfilmentStatus.OUT_FOR_DELIVERY)
            throw new IllegalStateException("This order is not out for delivery.");
    }

    private static String clean(String s) {
        if (s == null || s.isBlank()) return null;
        String t = s.trim();
        return t.length() > MAX_NOTE ? t.substring(0, MAX_NOTE) : t;
    }

    private static String newOrderNumber() {
        StringBuilder sb = new StringBuilder("ES-");
        for (int i = 0; i < 8; i++) sb.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        return sb.toString();
    }

    private static boolean isBlank(String s) { return s == null || s.isBlank(); }
    private static String emptyToNull(String s) { return isBlank(s) ? null : s.trim(); }
}
