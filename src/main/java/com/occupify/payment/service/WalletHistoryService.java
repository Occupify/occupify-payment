package com.occupify.payment.service;

import com.occupify.payment.dto.response.WalletFinancialSummaryResponse;
import com.occupify.payment.entity.WalletOperation;
import com.occupify.payment.enums.WalletOperationStatus;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.data.domain.Page;

public interface WalletHistoryService {
    Page<WalletOperation> search(UUID userId, String direction, WalletOperationStatus status,
                                 LocalDate from, LocalDate to, int page, int size);
    WalletFinancialSummaryResponse summary(UUID userId, LocalDate from, LocalDate to);
}
