package com.occupify.payment.dto.request;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import lombok.Data;

@Data
public class WithdrawalRequest {
    @NotNull @DecimalMin("50000") @Digits(integer = 15, fraction = 0)
    private BigDecimal amount;
    @NotBlank @Size(max = 30) private String bankCode;
    @NotBlank @Pattern(regexp = "[0-9]{6,40}") private String accountNumber;
    @NotBlank @Size(max = 150) private String accountName;
}
