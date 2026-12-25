package com.cart.ecom_proj.repo;

import com.cart.ecom_proj.model.Category;
import com.cart.ecom_proj.model.Product;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ProductRepo extends JpaRepository<Product, Integer> {

    @Query("SELECT p FROM Product p WHERE " +
            "LOWER(p.name) LIKE LOWER(CONCAT('%', :keyword, '%')) ESCAPE '\\' OR " +
            "LOWER(p.model) LIKE LOWER(CONCAT('%', :keyword, '%')) ESCAPE '\\' OR " +
            "LOWER(p.description) LIKE LOWER(CONCAT('%', :keyword, '%')) ESCAPE '\\' OR " +
            "LOWER(p.brand) LIKE LOWER(CONCAT('%', :keyword, '%')) ESCAPE '\\' OR " +
            "LOWER(p.category) LIKE LOWER(CONCAT('%', :keyword, '%')) ESCAPE '\\'")
    List<Product> searchProducts(@Param("keyword") String keyword);

    @Query("SELECT p FROM Product p WHERE " +
            "LOWER(p.name) LIKE LOWER(CONCAT('%', :keyword, '%')) ESCAPE '\\' OR " +
            "LOWER(p.model) LIKE LOWER(CONCAT('%', :keyword, '%')) ESCAPE '\\' OR " +
            "LOWER(p.description) LIKE LOWER(CONCAT('%', :keyword, '%')) ESCAPE '\\' OR " +
            "LOWER(p.brand) LIKE LOWER(CONCAT('%', :keyword, '%')) ESCAPE '\\' OR " +
            "LOWER(p.category) LIKE LOWER(CONCAT('%', :keyword, '%')) ESCAPE '\\'")
    Page<Product> searchProducts(@Param("keyword") String keyword, Pageable pageable);

    Page<Product> findByCategoryIgnoreCase(String category, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Product p WHERE p.id = :id")
    Optional<Product> findByIdForUpdate(@Param("id") Integer id);

    long countByStockQuantityLessThanEqual(int threshold);

    long countByCategoryIgnoreCase(String category);

    long countByCategoryEntity_Id(Long categoryId);

    @Query("SELECT DISTINCT p.category FROM Product p WHERE p.category IS NOT NULL ORDER BY p.category")
    List<String> findDistinctCategories();

    List<Product> findByStockQuantityLessThanEqualOrderByStockQuantityAsc(int threshold);

    @Modifying
    @Query("UPDATE Product p SET p.category = :newName WHERE LOWER(p.category) = LOWER(:oldName)")
    int renameCategory(@Param("oldName") String oldName, @Param("newName") String newName);

    @Modifying
    @Query("UPDATE Product p SET p.category = :newName WHERE p.categoryEntity.id = :categoryId")
    int renameCategoryByEntityId(@Param("categoryId") Long categoryId, @Param("newName") String newName);

    @Modifying
    @Query("UPDATE Product p SET p.categoryEntity = :category WHERE LOWER(p.category) = LOWER(:name) AND p.categoryEntity IS NULL")
    int linkProductsToCategory(@Param("category") Category category, @Param("name") String name);
}
