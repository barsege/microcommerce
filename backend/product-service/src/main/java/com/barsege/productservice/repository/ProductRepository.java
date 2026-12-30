package com.barsege.productservice.repository;

import com.barsege.productservice.entity.Product;
import com.barsege.productservice.dto.response.ProductPrice;
import java.util.List;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;
import java.util.Optional;

public interface ProductRepository extends JpaRepository<Product, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Product> findForUpdateById(Long id);

    Page<Product> findByActiveTrue(Pageable pageable);

    List<ProductPrice> findByIdInAndActiveTrue(Set<Long> ids);
}
