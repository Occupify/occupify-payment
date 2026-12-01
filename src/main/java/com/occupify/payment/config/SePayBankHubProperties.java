package com.occupify.payment.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.sepay.bankhub")
public record SePayBankHubProperties(String baseUrl, String clientId, String clientSecret,
                                     String bankAccountXid, String ipnApiKey,
                                     long connectTimeoutMs, long readTimeoutMs) {
    public boolean credentialsConfigured() {
        return nonBlank(clientId) && nonBlank(clientSecret) && nonBlank(bankAccountXid);
    }
    private static boolean nonBlank(String value) { return value != null && !value.isBlank(); }
}
