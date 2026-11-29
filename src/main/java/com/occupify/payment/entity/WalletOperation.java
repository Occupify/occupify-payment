package com.occupify.payment.entity;

import com.occupify.payment.enums.WalletOperationStatus;
import com.occupify.payment.enums.WalletOperationType;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.*;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

@Entity
@Table(name = "wallet_operations")
@EntityListeners(AuditingEntityListener.class)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class WalletOperation {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "wallet_id", nullable = false, updatable = false)
    private Wallet wallet;

    @Enumerated(EnumType.STRING)
    @Column(name = "operation_type", nullable = false, length = 20, updatable = false)
    private WalletOperationType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private WalletOperationStatus status = WalletOperationStatus.PENDING;

    @Column(nullable = false, precision = 19, scale = 4, updatable = false)
    private BigDecimal amount;

    @Column(name = "reference_code", nullable = false, unique = true, length = 64, updatable = false)
    private String referenceCode;

    @Column(name = "sepay_transaction_id", unique = true, length = 100)
    private String sepayTransactionId;

    @Column(name = "bank_account_xid", nullable = false, length = 64, updatable = false)
    private String bankAccountXid;

    @Column(name = "bank_code", length = 30, updatable = false)
    private String bankCode;

    @Column(name = "bank_account_number", length = 40, updatable = false)
    private String bankAccountNumber;

    @Column(name = "bank_account_name", length = 150, updatable = false)
    private String bankAccountName;

    @Column(name = "failure_reason", length = 500)
    private String failureReason;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @LastModifiedDate
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
