package io.maddennis.sales;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface PosSaleRepository extends JpaRepository<PosSale, Long> {

    @EntityGraph(attributePaths = "items")
    Optional<PosSale> findWithItemsByReceiptNumber(String receiptNumber);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from PosSale s where s.receiptNumber = :n")
    Optional<PosSale> lockByReceiptNumber(@Param("n") String receiptNumber);

    /** Newest first; items are loaded lazily (use findWithItemsByReceiptNumber for details). */
    List<PosSale> findTop200ByOrderByCreatedAtDesc();

    /** Sales rung up in [from, to), newest first (items load lazily). */
    List<PosSale> findTop500ByCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtDesc(Instant from, Instant to);

    /** Rows of {paymentMethod, count, amount} for sales with the given status in [from, to). */
    @Query("select s.paymentMethod, count(s), coalesce(sum(s.total), 0) from PosSale s "
            + "where s.status = :status and s.createdAt >= :fromTs and s.createdAt < :toTs group by s.paymentMethod")
    List<Object[]> totalsByMethod(@Param("status") PosSale.Status status, @Param("fromTs") Instant from, @Param("toTs") Instant to);

    /** Rows of {cashier, paymentMethod, count, amount} for sales with the given status in [from, to). */
    @Query("select s.soldBy, s.paymentMethod, count(s), coalesce(sum(s.total), 0) from PosSale s "
            + "where s.status = :status and s.createdAt >= :fromTs and s.createdAt < :toTs "
            + "group by s.soldBy, s.paymentMethod order by s.soldBy")
    List<Object[]> totalsByCashierAndMethod(@Param("status") PosSale.Status status, @Param("fromTs") Instant from, @Param("toTs") Instant to);

    @EntityGraph(attributePaths = "items")
    List<PosSale> findByStatusAndCreatedAtGreaterThanEqual(PosSale.Status status, Instant since);
}
