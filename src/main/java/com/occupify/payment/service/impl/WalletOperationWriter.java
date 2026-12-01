package com.occupify.payment.service.impl;

import com.occupify.payment.dto.request.SePayIpnRequest;
import com.occupify.payment.entity.Transaction;
import com.occupify.payment.entity.Wallet;
import com.occupify.payment.entity.WalletOperation;
import com.occupify.payment.enums.PaymentMethod;
import com.occupify.payment.enums.TransactionStatus;
import com.occupify.payment.enums.TransactionType;
import com.occupify.payment.enums.WalletOperationStatus;
import com.occupify.payment.enums.WalletOperationType;
import com.occupify.payment.exception.BaseAppException;
import com.occupify.payment.exception.error.PaymentErrorCode;
import com.occupify.payment.repository.TransactionRepository;
import com.occupify.payment.repository.WalletOperationRepository;
import com.occupify.payment.repository.WalletRepository;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Slf4j
public class WalletOperationWriter {
    private static final Pattern REFERENCE_PATTERN = Pattern.compile("(?i)WOP-[A-Z0-9-]+");
    private final WalletOperationRepository operations;
    private final WalletRepository wallets;
    private final TransactionRepository transactions;
    @Value("${app.sepay.bankhub.ipn-api-key:}") private String ipnKey;

    public WalletOperationWriter(WalletOperationRepository operations, WalletRepository wallets, TransactionRepository transactions) {
        this.operations = operations; this.wallets = wallets; this.transactions = transactions;
    }

    public boolean authenticate(String header) {
        if (ipnKey == null || ipnKey.isBlank()) {
            log.error("SePay IPN authentication rejected: reason=server_api_key_not_configured property=app.sepay.bankhub.ipn-api-key");
            return false;
        }
        if (header == null || header.isBlank()) {
            log.warn("SePay IPN authentication rejected: reason=authorization_header_missing");
            return false;
        }
        if (!header.startsWith("Apikey ")) {
            log.warn("SePay IPN authentication rejected: reason=authorization_scheme_invalid");
            return false;
        }

        byte[] configuredKey = ipnKey.getBytes(StandardCharsets.UTF_8);
        byte[] receivedKey = header.substring(7).getBytes(StandardCharsets.UTF_8);
        boolean matches = MessageDigest.isEqual(configuredKey, receivedKey);
        if (!matches) {
            log.warn("SePay IPN authentication rejected: reason=api_key_mismatch configuredKeyLength={} receivedKeyLength={}",
                    configuredKey.length, receivedKey.length);
        }
        return matches;
    }

    @Transactional
    public boolean processIpn(SePayIpnRequest ipn) {
        if (ipn == null) throw invalidIpn("request_body_missing", null);
        if (blank(ipn.getTransactionId())) throw invalidIpn("transaction_id_missing", null);
        if (ipn.getAmount() == null || ipn.getAmount().signum() <= 0) throw invalidIpn("amount_missing_or_non_positive", null);
        if (blank(ipn.getBankAccountXid())) throw invalidIpn("bank_account_xid_missing", null);
        String reference = findReference(ipn);
        WalletOperation candidate = operations.findByReferenceCode(reference)
                .orElseThrow(() -> invalidIpn("operation_reference_not_found", null));
        WalletOperation operation = operations.findByIdForUpdate(candidate.getId())
                .orElseThrow(() -> invalidIpn("operation_disappeared_before_lock", candidate.getId()));
        WalletOperationType expected = "credit".equalsIgnoreCase(ipn.getTransferType()) ? WalletOperationType.DEPOSIT :
                "debit".equalsIgnoreCase(ipn.getTransferType()) ? WalletOperationType.WITHDRAWAL : null;
        if (expected == null) throw invalidIpn("transfer_type_unsupported", operation.getId());
        if (operation.getType() != expected) throw invalidIpn("operation_type_mismatch", operation.getId());
        if (operation.getAmount().compareTo(ipn.getAmount()) != 0) throw invalidIpn("amount_mismatch", operation.getId());
        if (!operation.getBankAccountXid().equals(ipn.getBankAccountXid())) throw invalidIpn("bank_account_xid_mismatch", operation.getId());
        if (operation.getSepayTransactionId() != null && !operation.getSepayTransactionId().equals(ipn.getTransactionId()))
            throw invalidIpn("provider_transaction_id_mismatch", operation.getId());
        Optional<WalletOperation> transactionOwner = operations.findBySepayTransactionId(ipn.getTransactionId());
        if (transactionOwner.isPresent() && !transactionOwner.get().getId().equals(operation.getId()))
            throw invalidIpn("provider_transaction_already_owned_by_another_operation", operation.getId());
        if (transactionOwner.isPresent() && transactionOwner.get().getStatus() == WalletOperationStatus.FAILED)
            throw invalidIpn("provider_transaction_owner_already_failed", operation.getId());
        if (operation.getStatus() == WalletOperationStatus.SUCCESS) {
            if (!ipn.getTransactionId().equals(operation.getSepayTransactionId()))
                throw invalidIpn("successful_operation_transaction_id_mismatch", operation.getId());
            log.info("Duplicate SePay IPN ignored idempotently: operationId={}, type={}", operation.getId(), operation.getType());
            return true;
        }

        List<Transaction> existingLedgerEntries = transactions.findByWalletOperation_Id(operation.getId());
        if (!existingLedgerEntries.isEmpty()) {
            TransactionType expectedTransactionType = expected == WalletOperationType.DEPOSIT
                    ? TransactionType.DEPOSIT : TransactionType.WITHDRAWAL;
            boolean matchingSuccessfulLedger = existingLedgerEntries.size() == 1
                    && existingLedgerEntries.getFirst().getStatus() == TransactionStatus.SUCCESS
                    && existingLedgerEntries.getFirst().getTransactionType() == expectedTransactionType
                    && existingLedgerEntries.getFirst().getAmount().compareTo(operation.getAmount()) == 0;
            if (!matchingSuccessfulLedger) throw invalidIpn("existing_ledger_entry_conflicts_with_operation", operation.getId());

            if (operations.settleIfPending(operation.getId(), ipn.getTransactionId()) != 1)
                throw invalidIpn("operation_settlement_lost_race", operation.getId());
            operation.setSepayTransactionId(ipn.getTransactionId());
            operation.setStatus(WalletOperationStatus.SUCCESS);
            operation.setFailureReason(null);
            log.warn("Reconciled wallet operation status from existing successful ledger entry: operationId={}", operation.getId());
            return true;
        }

        if (operations.settleIfPending(operation.getId(), ipn.getTransactionId()) != 1)
            throw invalidIpn("operation_settlement_lost_race", operation.getId());
        Wallet wallet = wallets.findByIdForUpdate(operation.getWallet().getId())
                .orElseThrow(() -> invalidIpn("wallet_not_found", operation.getId()));
        if (expected == WalletOperationType.DEPOSIT) {
            wallet.setAvailableBalance(wallet.getAvailableBalance().add(operation.getAmount()));
        } else {
            if (wallet.getWithdrawalReservedBalance().compareTo(operation.getAmount()) < 0)
                throw invalidIpn("withdrawal_reserve_insufficient", operation.getId());
            wallet.setWithdrawalReservedBalance(wallet.getWithdrawalReservedBalance().subtract(operation.getAmount()));
        }
        operation.setSepayTransactionId(ipn.getTransactionId());
        operation.setStatus(WalletOperationStatus.SUCCESS);
        operation.setFailureReason(null);
        transactions.save(Transaction.builder().wallet(wallet).contract(null).walletOperation(operation)
                .amount(operation.getAmount()).transactionType(expected == WalletOperationType.DEPOSIT ? TransactionType.DEPOSIT : TransactionType.WITHDRAWAL)
                .paymentMethod(PaymentMethod.BANK_TRANSFER).status(TransactionStatus.SUCCESS).build());
        log.info("SePay IPN accepted and wallet operation settled: operationId={}, type={}", operation.getId(), operation.getType());
        return true;
    }

    @Transactional
    public void failAndRelease(UUID operationId, String reason) {
        WalletOperation operation = operations.findByIdForUpdate(operationId).orElseThrow();
        if (operation.getStatus() != WalletOperationStatus.PENDING) return;
        if (operation.getType() == WalletOperationType.WITHDRAWAL) {
            Wallet wallet = wallets.findByIdForUpdate(operation.getWallet().getId()).orElseThrow();
            wallet.setWithdrawalReservedBalance(wallet.getWithdrawalReservedBalance().subtract(operation.getAmount()));
            wallet.setAvailableBalance(wallet.getAvailableBalance().add(operation.getAmount()));
        }
        operation.setStatus(WalletOperationStatus.FAILED);
        operation.setFailureReason(reason == null ? "Provider rejected operation" : reason.substring(0, Math.min(reason.length(), 500)));
    }

    @Transactional
    public void recordProviderTransaction(UUID operationId, String transactionId) {
        if (transactionId == null || transactionId.isBlank()) return;

        int updated = operations.attachSepayTransactionIdIfPending(operationId, transactionId);
        if (updated == 1) return;

        WalletOperation current = operations.findById(operationId).orElseThrow();
        if (current.getStatus() == WalletOperationStatus.SUCCESS && transactionId.equals(current.getSepayTransactionId())) {
            log.info("SePay transaction response arrived after IPN settlement: operationId={}", operationId);
            return;
        }
        if (transactionId.equals(current.getSepayTransactionId())) return;

        log.warn("SePay transaction ID was not attached to operation: operationId={}, status={}",
                operationId, current.getStatus());
    }

    private String findReference(SePayIpnRequest ipn) {
        for (String value : new String[]{ipn.getReferenceCode(), ipn.getPaymentCode(), ipn.getContent()}) {
            if (value == null) continue;
            Matcher matcher = REFERENCE_PATTERN.matcher(value);
            while (matcher.find()) {
                String reference = matcher.group().toUpperCase(Locale.ROOT);
                if (operations.findByReferenceCode(reference).isPresent()) return reference;
            }
        }
        throw invalidIpn("operation_reference_not_found_in_ipn_fields", null);
    }
    private static boolean blank(String s) { return s == null || s.isBlank(); }
    private static BaseAppException invalidIpn(String reason, UUID operationId) {
        log.warn("SePay IPN validation rejected: reason={}, operationId={}", reason, operationId);
        return new BaseAppException(PaymentErrorCode.INVALID_SEPAY_IPN);
    }
}
