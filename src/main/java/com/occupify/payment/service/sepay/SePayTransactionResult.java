package com.occupify.payment.service.sepay;

import com.occupify.payment.enums.WalletOperationType;
import java.math.BigDecimal;

public record SePayTransactionResult(String transactionId, String referenceCode,
                                     WalletOperationType type, BigDecimal amount,
                                     String bankAccountXid, String content) {}
