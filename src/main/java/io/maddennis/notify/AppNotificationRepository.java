package io.maddennis.notify;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface AppNotificationRepository extends JpaRepository<AppNotification, Long> {

    List<AppNotification> findByRecipientEmailOrderByCreatedAtDescIdDesc(String recipientEmail, Pageable page);

    List<AppNotification> findByRecipientEmailAndReadAtIsNullOrderByCreatedAtDescIdDesc(String recipientEmail, Pageable page);

    long countByRecipientEmailAndReadAtIsNull(String recipientEmail);

    /** Only the owner's own row, and only if it is still unread. */
    @Modifying(clearAutomatically = true)
    @Query("update AppNotification n set n.readAt = :now where n.id = :id and n.recipientEmail = :email and n.readAt is null")
    int markRead(@Param("id") Long id, @Param("email") String email, @Param("now") Instant now);

    @Modifying(clearAutomatically = true)
    @Query("update AppNotification n set n.readAt = :now where n.recipientEmail = :email and n.readAt is null")
    int markAllRead(@Param("email") String email, @Param("now") Instant now);

    @Modifying(clearAutomatically = true)
    @Query("delete from AppNotification n where n.createdAt < :before")
    int deleteOlderThan(@Param("before") Instant before);
}
