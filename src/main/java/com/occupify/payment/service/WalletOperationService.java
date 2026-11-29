package com.occupify.payment.service;

import com.occupify.payment.dto.request.WithdrawalRequest;
import com.occupify.payment.entity.WalletOperation;
import java.math.BigDecimal;
import java.util.UUID;

public interface WalletOperationService {
    WalletOperation createDeposit(UUID userId, BigDecimal amount);
    WalletOperation createWithdrawal(UUID userId, WithdrawalRequest request);
    WalletOperation getOwnedOperation(UUID userId, UUID operationId);
}
