package com.ultimate.ecommerce.repo;

import com.ultimate.ecommerce.domain.Product;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProductRepository extends JpaRepository<Product, String> {

    @Query("""
            select p from Product p
            where p.active = true
              and (:categoryId is null or p.categoryId = :categoryId)
              and (:q is null
                   or lower(p.name) like lower(concat('%', cast(:q as string), '%'))
                   or lower(p.description) like lower(concat('%', cast(:q as string), '%')))
            """)
    Page<Product> search(@Param("categoryId") Long categoryId, @Param("q") String q, Pageable pageable);
}
