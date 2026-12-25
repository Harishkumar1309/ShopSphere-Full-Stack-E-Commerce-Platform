package com.cart.ecom_proj.repo;

import com.cart.ecom_proj.model.CustomerOrder;
import com.cart.ecom_proj.model.OrderStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface CustomerOrderRepo extends JpaRepository<CustomerOrder, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM CustomerOrder o WHERE o.id = :id")
    Optional<CustomerOrder> findByIdForUpdate(@Param("id") Long id);

    @Query("SELECT o.id FROM CustomerOrder o ORDER BY o.createdAt DESC, o.id DESC")
    Page<Long> findOrderIdsOrderedByCreatedAtDesc(Pageable pageable);

    @Query("SELECT o.id FROM CustomerOrder o WHERE o.account.id = :accountId ORDER BY o.createdAt DESC, o.id DESC")
    Page<Long> findOrderIdsByAccountIdOrderedByCreatedAtDesc(@Param("accountId") Long accountId, Pageable pageable);

    @EntityGraph(attributePaths = {"items", "account"})
    List<CustomerOrder> findByIdIn(Collection<Long> ids);

    @EntityGraph(attributePaths = {"items", "account"})
    List<CustomerOrder> findAllByOrderByCreatedAtDesc();

    @EntityGraph(attributePaths = {"items"})
    List<CustomerOrder> findByAccount_IdOrderByCreatedAtDesc(Long accountId);

    @EntityGraph(attributePaths = {"items", "account"})
    Optional<CustomerOrder> findByIdAndAccount_Id(Long id, Long accountId);

    long countByStatus(OrderStatus status);

    long countByAccount_Id(Long accountId);

    @Query("SELECT COALESCE(SUM(o.total), 0) FROM CustomerOrder o WHERE o.status <> :excludedStatus")
    BigDecimal sumRevenueExcludingStatus(@Param("excludedStatus") OrderStatus excludedStatus);
}
