package com.occupify.payment.repository;

import com.occupify.payment.entity.WalletOperation;
import com.occupify.payment.enums.WalletOperationStatus;
import com.occupify.payment.enums.WalletOperationType;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface WalletOperationRepository
        extends JpaRepository<WalletOperation, UUID>, JpaSpecificationExecutor<WalletOperation> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from WalletOperation o where o.id = :id")
    Optional<WalletOperation> findByIdForUpdate(@Param("id") UUID id);

    Optional<WalletOperation> findByReferenceCode(String referenceCode);
    Optional<WalletOperation> findBySepayTransactionId(String sepayTransactionId);
    Optional<WalletOperation> findByIdAndUserId(UUID id, UUID userId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = "UPDATE wallet_operations SET sepay_transaction_id = :transactionId, updated_at = CURRENT_TIMESTAMP " +
            "WHERE id = :operationId AND status = 'PENDING' " +
            "AND (sepay_transaction_id IS NULL OR sepay_transaction_id = :transactionId)", nativeQuery = true)
    int attachSepayTransactionIdIfPending(@Param("operationId") UUID operationId,
                                         @Param("transactionId") String transactionId);

    @Modifying(flushAutomatically = true)
    @Query(value = "UPDATE wallet_operations SET status = 'SUCCESS', sepay_transaction_id = :transactionId, " +
            "failure_reason = NULL, updated_at = CURRENT_TIMESTAMP " +
            "WHERE id = :operationId AND status = 'PENDING' " +
            "AND (sepay_transaction_id IS NULL OR sepay_transaction_id = :transactionId)", nativeQuery = true)
    int settleIfPending(@Param("operationId") UUID operationId, @Param("transactionId") String transactionId);

    Page<WalletOperation> findByUserIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(
            UUID userId, Instant from, Instant to, Pageable pageable);

    @Query("select o from WalletOperation o where o.userId = :userId and o.createdAt >= :from and o.createdAt < :to")
    Page<WalletOperation> findHistory(@Param("userId") UUID userId, @Param("from") Instant from,
                                      @Param("to") Instant to, Pageable pageable);

    @Query("select coalesce(sum(o.amount), 0) from WalletOperation o where o.userId = :userId and o.type = :type " +
            "and o.status = com.occupify.payment.enums.WalletOperationStatus.SUCCESS")
    java.math.BigDecimal sumSuccessfulAll(@Param("userId") UUID userId, @Param("type") WalletOperationType type);

    @Query("select coalesce(sum(o.amount), 0) from WalletOperation o where o.userId = :userId and o.type = :type " +
            "and o.status = com.occupify.payment.enums.WalletOperationStatus.SUCCESS " +
            "and o.createdAt >= :from")
    java.math.BigDecimal sumSuccessfulFrom(@Param("userId") UUID userId, @Param("type") WalletOperationType type,
                                           @Param("from") Instant from);

    @Query("select coalesce(sum(o.amount), 0) from WalletOperation o where o.userId = :userId and o.type = :type " +
            "and o.status = com.occupify.payment.enums.WalletOperationStatus.SUCCESS " +
            "and o.createdAt < :to")
    java.math.BigDecimal sumSuccessfulTo(@Param("userId") UUID userId, @Param("type") WalletOperationType type,
                                         @Param("to") Instant to);

    @Query("select coalesce(sum(o.amount), 0) from WalletOperation o where o.userId = :userId and o.type = :type " +
            "and o.status = com.occupify.payment.enums.WalletOperationStatus.SUCCESS " +
            "and o.createdAt >= :from and o.createdAt < :to")
    java.math.BigDecimal sumSuccessfulBetween(@Param("userId") UUID userId, @Param("type") WalletOperationType type,
                                              @Param("from") Instant from, @Param("to") Instant to);

    List<WalletOperation> findTop200ByStatusAndCreatedAtBeforeOrderByCreatedAtAsc(
            WalletOperationStatus status, Instant before);

    List<WalletOperation> findByUserIdAndStatusAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(
            UUID userId, WalletOperationStatus status, Instant from, Instant to);
}
