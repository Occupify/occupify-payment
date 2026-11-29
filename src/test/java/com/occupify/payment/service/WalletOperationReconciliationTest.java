package com.occupify.payment.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.occupify.payment.entity.WalletOperation;
import com.occupify.payment.enums.WalletOperationStatus;
import com.occupify.payment.enums.WalletOperationType;
import com.occupify.payment.repository.WalletOperationRepository;
import com.occupify.payment.scheduler.WalletOperationReconciliationJob;
import com.occupify.payment.service.impl.WalletOperationWriter;
import com.occupify.payment.service.sepay.SePayBankHubClient;
import com.occupify.payment.service.sepay.SePayTransactionResult;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class WalletOperationReconciliationTest {
    @Mock WalletOperationRepository operations;
    @Mock SePayBankHubClient sePay;
    @Mock WalletOperationWriter writer;
    private WalletOperationReconciliationJob job;

    @BeforeEach void setUp() {
        job = new WalletOperationReconciliationJob(operations, sePay, writer);
        ReflectionTestUtils.setField(job, "delay", Duration.ZERO);
    }

    @Test
    void matchesOldPendingOperationThroughSameIpnWriter() {
        WalletOperation operation = pendingDeposit();
        when(operations.findTop200ByStatusAndCreatedAtBeforeOrderByCreatedAtAsc(eq(WalletOperationStatus.PENDING), any(Instant.class)))
                .thenReturn(List.of(operation));
        when(sePay.findByReference(operation.getReferenceCode())).thenReturn(Optional.of(new SePayTransactionResult(
                "provider-1", null, WalletOperationType.DEPOSIT, new BigDecimal("100000"), "sandbox-xid", operation.getReferenceCode())));

        assertThat(job.reconcilePendingOperations()).isEqualTo(1);
        ArgumentCaptor<com.occupify.payment.dto.request.SePayIpnRequest> captor =
                ArgumentCaptor.forClass(com.occupify.payment.dto.request.SePayIpnRequest.class);
        verify(writer).processIpn(captor.capture());
        assertThat(captor.getValue().getTransactionId()).isEqualTo("provider-1");
        assertThat(captor.getValue().getTransferType()).isEqualTo("credit");
        assertThat(captor.getValue().getContent()).contains(operation.getReferenceCode());
    }

    @Test
    void doesNotFinalizeWhenProviderHasNoMatchingTransaction() {
        WalletOperation operation = pendingDeposit();
        when(operations.findTop200ByStatusAndCreatedAtBeforeOrderByCreatedAtAsc(eq(WalletOperationStatus.PENDING), any(Instant.class)))
                .thenReturn(List.of(operation));
        when(sePay.findByReference(operation.getReferenceCode())).thenReturn(Optional.empty());

        assertThat(job.reconcilePendingOperations()).isZero();
        verify(writer, never()).processIpn(any());
    }

    private static WalletOperation pendingDeposit() {
        return WalletOperation.builder().id(UUID.randomUUID()).userId(UUID.randomUUID()).type(WalletOperationType.DEPOSIT)
                .status(WalletOperationStatus.PENDING).amount(new BigDecimal("100000")).referenceCode("WOP-RECON-123")
                .bankAccountXid("sandbox-xid").createdAt(Instant.now().minusSeconds(300)).build();
    }
}
