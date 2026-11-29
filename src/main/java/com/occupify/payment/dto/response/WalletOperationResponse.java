package com.occupify.payment.dto.response;

import com.occupify.payment.entity.WalletOperation;
import com.occupify.payment.enums.WalletOperationStatus;
import com.occupify.payment.enums.WalletOperationType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.Builder;
import lombok.Value;

@Value
@Builder
public class WalletOperationResponse {
    UUID id;
    WalletOperationType type;
    WalletOperationStatus status;
    BigDecimal amount;
    String referenceCode;
    Instant createdAt;
    boolean simulated;
    String direction;
    String bankCode;
    String maskedAccountNumber;
    String accountName;

    public static WalletOperationResponse from(WalletOperation operation) {
        String account = operation.getBankAccountNumber();
        return WalletOperationResponse.builder().id(operation.getId()).type(operation.getType())
                .status(operation.getStatus()).amount(operation.getAmount()).referenceCode(operation.getReferenceCode())
                .createdAt(operation.getCreatedAt()).simulated(true)
                .direction(operation.getType() == WalletOperationType.DEPOSIT ? "in" : "out")
                .bankCode(operation.getBankCode())
                .maskedAccountNumber(account == null ? null : "****" + account.substring(Math.max(0, account.length() - 4)))
                .accountName(operation.getBankAccountName()).build();
    }
}
