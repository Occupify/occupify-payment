package com.occupify.payment.service.impl;

import com.occupify.payment.config.SePayBankHubProperties;
import com.occupify.payment.dto.request.WithdrawalRequest;
import com.occupify.payment.entity.Wallet;
import com.occupify.payment.entity.WalletOperation;
import com.occupify.payment.enums.WalletOperationStatus;
import com.occupify.payment.enums.WalletOperationType;
import com.occupify.payment.exception.BaseAppException;
import com.occupify.payment.exception.error.PaymentErrorCode;
import com.occupify.payment.repository.WalletOperationRepository;
import com.occupify.payment.repository.WalletRepository;
import com.occupify.payment.service.WalletOperationService;
import com.occupify.payment.service.sepay.SePayBankHubClient;
import com.occupify.payment.service.sepay.SePayProviderException;
import com.occupify.payment.service.sepay.SePayTransactionResult;
import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class WalletOperationServiceImpl implements WalletOperationService {
    private final WalletOperationRepository operations;
    private final WalletRepository wallets;
    private final SePayBankHubClient sePay;
    private final SePayBankHubProperties properties;
    private final WalletOperationWriter writer;
    private final TransactionTemplate transactionTemplate;

    public WalletOperationServiceImpl(WalletOperationRepository operations, WalletRepository wallets, SePayBankHubClient sePay,
                                      SePayBankHubProperties properties, WalletOperationWriter writer,
                                      PlatformTransactionManager transactionManager) {
        this.operations = operations; this.wallets = wallets; this.sePay = sePay; this.properties = properties;
        this.writer = writer; this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    @Override
    public WalletOperation createDeposit(UUID userId, BigDecimal amount) {
        validateAmount(amount, new BigDecimal("10000"));
        ensureProviderConfigured();
        WalletOperation operation = transactionTemplate.execute(status -> {
            Wallet wallet = wallets.findByUserIdForUpdate(userId).orElseThrow(() -> new BaseAppException(PaymentErrorCode.WALLET_NOT_FOUND));
            WalletOperation created = base(wallet, userId, WalletOperationType.DEPOSIT, amount);
            return operations.saveAndFlush(created);
        });
        return callProvider(operation);
    }

    @Override
    public WalletOperation createWithdrawal(UUID userId, WithdrawalRequest request) {
        validateAmount(request.getAmount(), new BigDecimal("50000"));
        ensureProviderConfigured();
        WalletOperation operation = transactionTemplate.execute(status -> {
            Wallet wallet = wallets.findByUserIdForUpdate(userId).orElseThrow(() -> new BaseAppException(PaymentErrorCode.WALLET_NOT_FOUND));
            if (wallet.getAvailableBalance().compareTo(request.getAmount()) < 0)
                throw new BaseAppException(PaymentErrorCode.INSUFFICIENT_FUNDS);
            wallet.setAvailableBalance(wallet.getAvailableBalance().subtract(request.getAmount()));
            wallet.setWithdrawalReservedBalance(wallet.getWithdrawalReservedBalance().add(request.getAmount()));
            WalletOperation created = base(wallet, userId, WalletOperationType.WITHDRAWAL, request.getAmount());
            created.setBankCode(request.getBankCode().trim().toUpperCase());
            created.setBankAccountNumber(request.getAccountNumber());
            created.setBankAccountName(request.getAccountName().trim());
            return operations.saveAndFlush(created);
        });
        return callProvider(operation);
    }

    @Override
    public WalletOperation getOwnedOperation(UUID userId, UUID operationId) {
        return operations.findByIdAndUserId(operationId, userId)
                .orElseThrow(() -> new BaseAppException(PaymentErrorCode.TRANSACTION_NOT_FOUND));
    }

    private WalletOperation callProvider(WalletOperation operation) {
        try {
            SePayTransactionResult result = sePay.createMockTransaction(operation.getType(), operation.getAmount(), operation.getReferenceCode());
            writer.recordProviderTransaction(operation.getId(), result.transactionId());
        } catch (SePayProviderException ex) {
            if (!ex.isOutcomeUnknown()) writer.failAndRelease(operation.getId(), ex.getMessage());
        } catch (Exception ex) {
            // The provider may have accepted the transaction before the connection failed.
            // Keep the operation pending for reconciliation.
        }
        return operations.findById(operation.getId()).orElse(operation);
    }

    private WalletOperation base(Wallet wallet, UUID userId, WalletOperationType type, BigDecimal amount) {
        String reference = "WOP-" + UUID.randomUUID().toString().replace("-", "").toUpperCase();
        return WalletOperation.builder().userId(userId).wallet(wallet).type(type).status(WalletOperationStatus.PENDING)
                .amount(amount).referenceCode(reference).bankAccountXid(properties.bankAccountXid()).build();
    }
    private void ensureProviderConfigured() {
        if (!properties.credentialsConfigured()) throw new BaseAppException(PaymentErrorCode.SEPAY_NOT_CONFIGURED);
    }
    private static void validateAmount(BigDecimal amount, BigDecimal minimum) {
        if (amount == null || amount.compareTo(minimum) < 0 || amount.scale() > 0)
            throw new BaseAppException(PaymentErrorCode.INVALID_WALLET_OPERATION, "Số tiền phải là VND nguyên và đạt mức tối thiểu");
    }
}
