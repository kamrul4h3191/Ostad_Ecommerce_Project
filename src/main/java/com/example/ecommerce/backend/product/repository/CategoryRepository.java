package com.example.ecommerce.backend.product.repository;

import com.example.ecommerce.backend.product.entity.Category;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface CategoryRepository extends JpaRepository<Category, Long> {
    boolean existsByCode(String code);

    Page<Category> findByCode(String code, Pageable pageable);
    Page<Category> findByName(String name, Pageable pageable);

    Page<Category> findByCodeAndIsActiveTrue(String code, Pageable pageable);
    Page<Category> findByNameAndIsActiveTrue(String name, Pageable pageable);
}
