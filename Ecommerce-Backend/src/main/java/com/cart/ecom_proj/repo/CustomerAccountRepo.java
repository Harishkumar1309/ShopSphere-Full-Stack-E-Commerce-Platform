package com.cart.ecom_proj.repo;

import com.cart.ecom_proj.dto.ApiDtos.CustomerView;
import com.cart.ecom_proj.model.AccountRole;
import com.cart.ecom_proj.model.CustomerAccount;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface CustomerAccountRepo extends JpaRepository<CustomerAccount, Long> {
    Optional<CustomerAccount> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);

    long countByRole(AccountRole role);

    List<CustomerAccount> findByRoleOrderByCreatedAtDesc(AccountRole role);

    @Query(
            value = """
                    SELECT new com.cart.ecom_proj.dto.ApiDtos$CustomerView(
                        a.id, a.fullName, a.email, a.phone, a.enabled, a.createdAt, COUNT(o.id)
                    )
                    FROM CustomerAccount a
                    LEFT JOIN CustomerOrder o ON o.account.id = a.id
                    WHERE a.role = :role
                    GROUP BY a.id, a.fullName, a.email, a.phone, a.enabled, a.createdAt
                    ORDER BY a.createdAt DESC, a.id DESC
                    """,
            countQuery = "SELECT COUNT(a.id) FROM CustomerAccount a WHERE a.role = :role"
    )
    Page<CustomerView> findCustomerSummariesByRole(@Param("role") AccountRole role, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM CustomerAccount a WHERE a.id = :id")
    Optional<CustomerAccount> findByIdForUpdate(@Param("id") Long id);
}
