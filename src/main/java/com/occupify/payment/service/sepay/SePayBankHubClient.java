package com.occupify.payment.service.sepay;

import com.occupify.payment.enums.WalletOperationType;
import java.math.BigDecimal;
import java.util.Optional;

public interface SePayBankHubClient {
    SePayTransactionResult createMockTransaction(WalletOperationType type, BigDecimal amount, String referenceCode);
    Optional<SePayTransactionResult> findTransaction(String transactionId);
    Optional<SePayTransactionResult> findByReference(String referenceCode);
}
