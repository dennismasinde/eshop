package io.maddennis.library;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ViewedProductRepository extends JpaRepository<ViewedProduct, Long> {
    List<ViewedProduct> findByCustomerSubOrderByViewedAtDesc(String customerSub);
    Optional<ViewedProduct> findByCustomerSubAndProductId(String customerSub, long productId);
    void deleteByCustomerSub(String customerSub);
}
