package com.occupify.payment.service.sepay;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;

import com.occupify.payment.config.SePayBankHubProperties;
import com.occupify.payment.enums.WalletOperationType;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class SePayBankHubHttpClientTest {
    @Test
    void usesSandboxTokenAndCreatesCreditWithReferenceContent() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        SePayBankHubHttpClient client = new SePayBankHubHttpClient(builder, properties("https://bankhub-api-sandbox.sepay.vn"), false);

        server.expect(requestTo("https://bankhub-api-sandbox.sepay.vn/v1/token"))
                .andExpect(method(HttpMethod.POST)).andExpect(header("Authorization", "Basic dGVzdC1pZDpwYXNz"))
                .andRespond(org.springframework.test.web.client.response.MockRestResponseCreators.withStatus(HttpStatus.CREATED).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"code\":201,\"access_token\":\"temporary-token\",\"ttl\":600}"));
        server.expect(requestTo("https://bankhub-api-sandbox.sepay.vn/v1/transaction/create"))
                .andExpect(method(HttpMethod.POST)).andExpect(header("Authorization", "Bearer temporary-token"))
                .andExpect(jsonPath("$.bank_account_xid").value("sandbox-xid"))
                .andExpect(jsonPath("$.transfer_type").value("credit"))
                .andExpect(jsonPath("$.amount").value(100000))
                .andExpect(jsonPath("$.transaction_content").value("WOP-TEST-123"))
                .andRespond(org.springframework.test.web.client.response.MockRestResponseCreators.withStatus(HttpStatus.CREATED).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"code\":201,\"data\":{\"transaction_id\":\"txn-1\",\"reference_number\":\"ref-1\"}}"));

        SePayTransactionResult result = client.createMockTransaction(WalletOperationType.DEPOSIT,
                new BigDecimal("100000"), "WOP-TEST-123");
        assertThat(result.transactionId()).isEqualTo("txn-1");
        assertThat(result.amount()).isEqualByComparingTo("100000");
        server.verify();
    }

    @Test
    void rejectsProductionHost() {
        assertThatThrownBy(() -> new SePayBankHubHttpClient(RestClient.builder(), properties("https://bankhub-api.sepay.vn"), false))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static SePayBankHubProperties properties(String host) {
        return new SePayBankHubProperties(host, "test-id", "pass", "sandbox-xid", "ipn-secret", 3000, 8000);
    }
}
