package io.maddennis.notify;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

public interface PushSubscriptionRepository extends JpaRepository<PushSubscription, Long> {

    List<PushSubscription> findByRecipientEmail(String recipientEmail);

    Optional<PushSubscription> findByEndpoint(String endpoint);

    boolean existsByEndpointAndRecipientEmail(String endpoint, String recipientEmail);

    long countByRecipientEmail(String recipientEmail);

    /** A push service said the device is gone (404 or 410). */
    @Transactional
    @Modifying(clearAutomatically = true)
    @Query("delete from PushSubscription s where s.endpoint = :endpoint")
    int removeByEndpoint(@Param("endpoint") String endpoint);

    /** Only the owner's own device. */
    @Transactional
    @Modifying(clearAutomatically = true)
    @Query("delete from PushSubscription s where s.endpoint = :endpoint and s.recipientEmail = :email")
    int removeByEndpointAndEmail(@Param("endpoint") String endpoint, @Param("email") String email);
}
