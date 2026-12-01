package com.occupify.payment.dto.response;

import java.math.BigDecimal;
import java.util.List;
import lombok.Builder;
import lombok.Value;

@Value
@Builder
public class WalletFinancialSummaryResponse {
    BigDecimal totalDeposit;
    BigDecimal totalWithdrawal;
    List<MonthlyTotal> monthly;
    @Value @Builder public static class MonthlyTotal { String month; BigDecimal deposit; BigDecimal withdrawal; }
}
