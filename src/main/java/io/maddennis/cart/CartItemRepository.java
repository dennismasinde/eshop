package io.maddennis.cart;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CartItemRepository extends JpaRepository<CartItem, Long> {

    List<CartItem> findByCustomerSubOrderByIdAsc(String customerSub);

    Optional<CartItem> findByCustomerSubAndProductId(String customerSub, long productId);

    void deleteByCustomerSub(String customerSub);

    void deleteByCustomerSubAndProductId(String customerSub, long productId);
}
