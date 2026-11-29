package com.occupify.payment.service.impl;

import com.occupify.payment.dto.response.WalletFinancialSummaryResponse;
import com.occupify.payment.entity.WalletOperation;
import com.occupify.payment.enums.WalletOperationStatus;
import com.occupify.payment.enums.WalletOperationType;
import com.occupify.payment.exception.BaseAppException;
import com.occupify.payment.exception.error.PaymentErrorCode;
import com.occupify.payment.repository.WalletOperationRepository;
import com.occupify.payment.service.WalletHistoryService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

@Service
public class WalletHistoryServiceImpl implements WalletHistoryService {
    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private final WalletOperationRepository operations;
    public WalletHistoryServiceImpl(WalletOperationRepository operations) { this.operations = operations; }

    @Override
    public Page<WalletOperation> search(UUID userId, String direction, WalletOperationStatus status,
                                        LocalDate from, LocalDate to, int page, int size) {
        validateDates(from, to);
        if (page < 0 || size < 1 || size > 100) throw new BaseAppException(PaymentErrorCode.INVALID_WALLET_OPERATION, "page >= 0 và size từ 1 đến 100");
        WalletOperationType type = switch (direction == null ? "all" : direction.toLowerCase()) {
            case "all" -> null; case "in" -> WalletOperationType.DEPOSIT; case "out" -> WalletOperationType.WITHDRAWAL;
            default -> throw new BaseAppException(PaymentErrorCode.INVALID_WALLET_OPERATION, "direction phải là all, in hoặc out");
        };
        return operations.searchHistory(userId, type, status, start(from), end(to),
                PageRequest.of(page, size, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"))));
    }

    @Override
    public WalletFinancialSummaryResponse summary(UUID userId, LocalDate from, LocalDate to) {
        validateDates(from, to);
        BigDecimal deposits = operations.sumSuccessful(userId, WalletOperationType.DEPOSIT, start(from), end(to));
        BigDecimal withdrawals = operations.sumSuccessful(userId, WalletOperationType.WITHDRAWAL, start(from), end(to));
        YearMonth currentMonth = YearMonth.now(ZONE);
        YearMonth firstMonth = currentMonth.minusMonths(5);
        var successful = operations.findByUserIdAndStatusAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(userId,
                WalletOperationStatus.SUCCESS, firstMonth.atDay(1).atStartOfDay(ZONE).toInstant(),
                currentMonth.plusMonths(1).atDay(1).atStartOfDay(ZONE).toInstant());
        Map<YearMonth, Map<WalletOperationType, BigDecimal>> monthTotals = successful.stream().collect(Collectors.groupingBy(
                o -> YearMonth.from(o.getCreatedAt().atZone(ZONE)), Collectors.groupingBy(WalletOperation::getType,
                        Collectors.reducing(BigDecimal.ZERO, WalletOperation::getAmount, BigDecimal::add))));
        var months = new ArrayList<WalletFinancialSummaryResponse.MonthlyTotal>();
        for (int i = 0; i < 6; i++) {
            YearMonth month = firstMonth.plusMonths(i);
            Map<WalletOperationType, BigDecimal> totals = monthTotals.getOrDefault(month, Map.of());
            months.add(WalletFinancialSummaryResponse.MonthlyTotal.builder().month(month.toString())
                    .deposit(totals.getOrDefault(WalletOperationType.DEPOSIT, BigDecimal.ZERO))
                    .withdrawal(totals.getOrDefault(WalletOperationType.WITHDRAWAL, BigDecimal.ZERO)).build());
        }
        return WalletFinancialSummaryResponse.builder().totalDeposit(zero(deposits)).totalWithdrawal(zero(withdrawals)).monthly(months).build();
    }

    private static void validateDates(LocalDate from, LocalDate to) {
        if (from != null && to != null && from.isAfter(to)) throw new BaseAppException(PaymentErrorCode.INVALID_WALLET_OPERATION, "fromDate không được sau toDate");
    }
    private static java.time.Instant start(LocalDate date) { return date == null ? null : date.atStartOfDay(ZONE).toInstant(); }
    private static java.time.Instant end(LocalDate date) { return date == null ? null : date.plusDays(1).atStartOfDay(ZONE).toInstant(); }
    private static BigDecimal zero(BigDecimal value) { return value == null ? BigDecimal.ZERO : value; }
}
