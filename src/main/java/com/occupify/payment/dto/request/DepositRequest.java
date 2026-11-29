package com.occupify.payment.dto.request;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import lombok.Data;

@Data
public class DepositRequest {
    @NotNull @DecimalMin("10000") @Digits(integer = 15, fraction = 0)
    private BigDecimal amount;
}
