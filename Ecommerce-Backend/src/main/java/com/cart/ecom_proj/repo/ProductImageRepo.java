package com.cart.ecom_proj.repo;

import com.cart.ecom_proj.model.ProductImage;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProductImageRepo extends JpaRepository<ProductImage, Integer> {
}
