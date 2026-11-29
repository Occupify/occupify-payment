package com.occupify.payment.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.math.BigDecimal;
import lombok.Data;

@Data
public class SePayIpnRequest {
    private String gateway;
    @JsonProperty("bank_account_xid") private String bankAccountXid;
    @JsonProperty("transfer_type") private String transferType;
    private BigDecimal amount;
    private String content;
    @JsonProperty("payment_code") private String paymentCode;
    @JsonProperty("reference_code") private String referenceCode;
    @JsonProperty("transaction_id") private String transactionId;
}
