package com.occupify.payment.service.sepay;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.occupify.payment.config.SePayBankHubProperties;
import com.occupify.payment.enums.WalletOperationType;
import java.math.BigDecimal;
import java.net.http.HttpClient;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

@Component
@EnableConfigurationProperties(SePayBankHubProperties.class)
public class SePayBankHubHttpClient implements SePayBankHubClient {
    private final RestClient client;
    private final SePayBankHubProperties properties;
    private final AtomicReference<CachedToken> token = new AtomicReference<>();

    @Autowired
    public SePayBankHubHttpClient(RestClient.Builder builder, SePayBankHubProperties properties) {
        this(builder, properties, true);
    }

    public SePayBankHubHttpClient(RestClient.Builder builder, SePayBankHubProperties properties, boolean configureTimeouts) {
        this.properties = properties;
        String baseUrl = properties.baseUrl() == null || properties.baseUrl().isBlank()
                ? "https://bankhub-api-sandbox.sepay.vn" : properties.baseUrl();
        if (!"https://bankhub-api-sandbox.sepay.vn".equalsIgnoreCase(baseUrl.replaceAll("/$", ""))) {
            throw new IllegalArgumentException("SePay Bank Hub sandbox host is required");
        }
        if (configureTimeouts) {
            HttpClient httpClient = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofMillis(Math.max(250, properties.connectTimeoutMs()))).build();
            JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
            requestFactory.setReadTimeout(Duration.ofMillis(Math.max(500, properties.readTimeoutMs())));
            builder.requestFactory(requestFactory);
        }
        this.client = builder.baseUrl(baseUrl).build();
    }

    @Override
    public SePayTransactionResult createMockTransaction(WalletOperationType type, BigDecimal amount, String referenceCode) {
        requireConfigured();
        CreateRequest body = new CreateRequest(properties.bankAccountXid(), type == WalletOperationType.DEPOSIT ? "credit" : "debit",
                amount.longValueExact(), referenceCode);
        String accessToken;
        try { accessToken = getToken(); }
        catch (Exception ex) { throw new SePayProviderException("SePay sandbox authentication is unavailable", false); }
        try {
            CreateEnvelope result = client.post().uri("/v1/transaction/create")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                    .contentType(MediaType.APPLICATION_JSON).body(body).retrieve().body(CreateEnvelope.class);
            if (result == null || result.data == null || result.data.transactionId == null) {
                throw new SePayProviderException("SePay returned an incomplete transaction response", false);
            }
            return new SePayTransactionResult(result.data.transactionId, result.data.referenceNumber, type,
                    amount, properties.bankAccountXid(), referenceCode);
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().value() == 401) {
                token.set(null);
                try {
                    CreateEnvelope retry = client.post().uri("/v1/transaction/create")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + getToken())
                            .contentType(MediaType.APPLICATION_JSON).body(body).retrieve().body(CreateEnvelope.class);
                    if (retry != null && retry.data != null && retry.data.transactionId != null)
                        return new SePayTransactionResult(retry.data.transactionId, retry.data.referenceNumber, type,
                                amount, properties.bankAccountXid(), referenceCode);
                } catch (RestClientResponseException retryError) {
                    throw new SePayProviderException("SePay transaction retry failed", retryError.getStatusCode().is5xxServerError());
                } catch (Exception retryError) {
                    throw new SePayProviderException("SePay transaction retry outcome is unknown", true);
                }
            }
            throw new SePayProviderException("SePay transaction request failed with HTTP " + ex.getStatusCode().value(),
                    ex.getStatusCode().is5xxServerError() || ex.getStatusCode().value() == 401);
        } catch (SePayProviderException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new SePayProviderException("SePay transaction outcome is unknown", true);
        }
    }

    @Override
    public Optional<SePayTransactionResult> findTransaction(String transactionId) {
        requireConfigured();
        try {
            TransactionEnvelope result = client.get().uri("/v1/transaction/{id}", transactionId)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + getToken()).retrieve().body(TransactionEnvelope.class);
            return Optional.ofNullable(result).map(r -> map(r.data));
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().value() == 404) return Optional.empty();
            throw new SePayProviderException("SePay lookup failed with HTTP " + ex.getStatusCode().value(), true);
        }
    }

    @Override
    public Optional<SePayTransactionResult> findByReference(String referenceCode) {
        requireConfigured();
        try {
            TransactionList result = client.get().uri(uri -> uri.path("/v1/transaction")
                            .queryParam("page", 1).queryParam("per_page", 50)
                            .queryParam("bank_account_xid", properties.bankAccountXid()).queryParam("q", referenceCode).build())
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + getToken()).retrieve().body(TransactionList.class);
            if (result == null || result.data == null) return Optional.empty();
            return result.data.stream().filter(row -> row.transactionContent != null && row.transactionContent.contains(referenceCode))
                    .findFirst().map(this::map);
        } catch (Exception ex) {
            throw new SePayProviderException("SePay reference lookup is unavailable", true);
        }
    }

    private SePayTransactionResult map(TransactionData data) {
        if (data == null) return null;
        WalletOperationType type = "credit".equalsIgnoreCase(data.transferType) ? WalletOperationType.DEPOSIT :
                "debit".equalsIgnoreCase(data.transferType) ? WalletOperationType.WITHDRAWAL : null;
        return new SePayTransactionResult(data.transactionId, data.referenceCode, type,
                data.amount, data.bankAccountXid, data.transactionContent);
    }

    private synchronized String getToken() {
        CachedToken current = token.get();
        if (current != null && current.expiresAt.isAfter(Instant.now().plusSeconds(30))) return current.value;
        requireConfigured();
        String basic = Base64.getEncoder().encodeToString((properties.clientId() + ":" + properties.clientSecret()).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        try {
            TokenResponse response = client.post().uri("/v1/token").header(HttpHeaders.AUTHORIZATION, "Basic " + basic)
                    .retrieve().body(TokenResponse.class);
            if (response == null || response.accessToken == null || response.ttl == null)
                throw new SePayProviderException("SePay token response was incomplete", false);
            token.set(new CachedToken(response.accessToken, Instant.now().plusSeconds(Math.max(1, response.ttl - 30))));
            return response.accessToken;
        } catch (SePayProviderException ex) { throw ex; }
        catch (Exception ex) { throw new SePayProviderException("Could not authenticate with SePay sandbox", true); }
    }

    private void requireConfigured() {
        if (!properties.credentialsConfigured()) throw new SePayProviderException("SePay sandbox credentials are not configured", false);
    }
    private record CachedToken(String value, Instant expiresAt) {}
    private record CreateRequest(@JsonProperty("bank_account_xid") String bankAccountXid,
                                 @JsonProperty("transfer_type") String transferType, long amount,
                                 @JsonProperty("transaction_content") String transactionContent) {}
    private static class TokenResponse { @JsonProperty("access_token") public String accessToken; public Long ttl; }
    private static class CreateEnvelope { public CreateData data; }
    private static class TransactionEnvelope { public TransactionData data; }
    private static class CreateData { @JsonProperty("transaction_id") public String transactionId; @JsonProperty("reference_number") public String referenceNumber; }
    private static class TransactionList { public List<TransactionData> data; }
    private static class TransactionData {
        @JsonProperty("transaction_id") public String transactionId;
        @JsonProperty("reference_code") public String referenceCode;
        @JsonProperty("reference_number") public String referenceNumber;
        @JsonProperty("bank_account_xid") public String bankAccountXid;
        @JsonProperty("transfer_type") public String transferType;
        public BigDecimal amount;
        @JsonProperty("transaction_content") public String transactionContent;
    }
}
