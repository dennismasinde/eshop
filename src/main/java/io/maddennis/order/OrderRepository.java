package io.maddennis.order;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface OrderRepository extends JpaRepository<CustomerOrder, Long> {

    @EntityGraph(attributePaths = "items")
    Optional<CustomerOrder> findWithItemsByOrderNumber(String orderNumber);

    List<CustomerOrder> findByCustomerSubOrderByCreatedAtDesc(String customerSub);

    @EntityGraph(attributePaths = "items")
    @Query("select o from CustomerOrder o")
    List<CustomerOrder> findAllWithItems();

    @EntityGraph(attributePaths = "items")
    List<CustomerOrder> findByStatusAndPaidAtGreaterThanEqual(OrderStatus status, Instant since);

    /** Orders placed in [from, to), newest first. Items are not loaded: use findWithItemsByOrderNumber for details. */
    List<CustomerOrder> findTop500ByCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtDesc(Instant from, Instant to);

    /** What a delivery person still has to deliver (with items, so they know what to hand over). */
    @EntityGraph(attributePaths = "items")
    List<CustomerOrder> findByAssignedToIgnoreCaseAndFulfilmentOrderByDispatchedAtAsc(String assignedTo, FulfilmentStatus fulfilment);

    /** A delivery person's recent finished deliveries. */
    List<CustomerOrder> findTop30ByAssignedToIgnoreCaseAndFulfilmentInOrderByDeliveryUpdatedAtDesc(
            String assignedTo, Collection<FulfilmentStatus> fulfilment);

    /** Refunds recorded in [from, to): money that went back out in that period. */
    List<CustomerOrder> findByRefundedAtGreaterThanEqualAndRefundedAtLessThan(Instant from, Instant to);

    /** PAID orders whose payment arrived in [from, to), for the daily takings figures. */
    List<CustomerOrder> findByStatusAndPaidAtGreaterThanEqualAndPaidAtLessThan(OrderStatus status, Instant from, Instant to);

    @Query("select o.orderNumber from CustomerOrder o where o.status = :status and o.createdAt < :before")
    List<String> findOrderNumbersByStatusAndCreatedAtBefore(@Param("status") OrderStatus status, @Param("before") Instant before);

    /** Row lock so cancelling/expiring an order and settling its payment cannot interleave. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from CustomerOrder o where o.orderNumber = :n")
    Optional<CustomerOrder> lockByOrderNumber(@Param("n") String orderNumber);

    /** Same lock, found through a payment reference, without loading anything first. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from CustomerOrder o where o.id = (select p.order.id from Payment p where p.txRef = :txRef)")
    Optional<CustomerOrder> lockByPaymentTxRef(@Param("txRef") String txRef);
}
