package com.occupify.payment.scheduler;

import com.occupify.payment.dto.request.SePayIpnRequest;
import com.occupify.payment.entity.WalletOperation;
import com.occupify.payment.enums.WalletOperationStatus;
import com.occupify.payment.service.impl.WalletOperationWriter;
import com.occupify.payment.service.sepay.SePayBankHubClient;
import com.occupify.payment.service.sepay.SePayTransactionResult;
import com.occupify.payment.repository.WalletOperationRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class WalletOperationReconciliationJob {
    private final WalletOperationRepository operations;
    private final SePayBankHubClient sePay;
    private final WalletOperationWriter writer;
    @Value("${app.wallet.reconciliation-delay:PT10S}") private Duration delay;
    public WalletOperationReconciliationJob(WalletOperationRepository operations, SePayBankHubClient sePay, WalletOperationWriter writer) {
        this.operations = operations; this.sePay = sePay; this.writer = writer;
    }

    @Scheduled(fixedDelayString = "${app.wallet.reconciliation-fixed-delay:PT10S}")
    public int reconcilePendingOperations() {
        int resolved = 0;
        for (WalletOperation operation : operations.findTop200ByStatusAndCreatedAtBeforeOrderByCreatedAtAsc(
                WalletOperationStatus.PENDING, Instant.now().minus(delay))) {
            try {
                Optional<SePayTransactionResult> result = operation.getSepayTransactionId() == null
                        ? sePay.findByReference(operation.getReferenceCode()) : sePay.findTransaction(operation.getSepayTransactionId());
                if (result.isEmpty()) continue;
                SePayTransactionResult txn = result.get();
                if (txn.type() == null || txn.transactionId() == null || txn.amount() == null || txn.bankAccountXid() == null) continue;
                SePayIpnRequest ipn = new SePayIpnRequest();
                ipn.setTransactionId(txn.transactionId()); ipn.setReferenceCode(operation.getReferenceCode());
                ipn.setBankAccountXid(txn.bankAccountXid()); ipn.setAmount(txn.amount());
                ipn.setTransferType(txn.type() == com.occupify.payment.enums.WalletOperationType.DEPOSIT ? "credit" : "debit");
                ipn.setContent(txn.content() == null ? operation.getReferenceCode() : txn.content());
                writer.processIpn(ipn); resolved++;
            } catch (Exception ex) {
                log.warn("Wallet operation reconciliation deferred for operation {}", operation.getId());
            }
        }
        return resolved;
    }
}
