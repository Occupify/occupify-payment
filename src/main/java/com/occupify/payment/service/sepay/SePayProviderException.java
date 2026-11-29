package com.occupify.payment.service.sepay;

public class SePayProviderException extends RuntimeException {
    private final boolean outcomeUnknown;
    public SePayProviderException(String message, boolean outcomeUnknown) { super(message); this.outcomeUnknown = outcomeUnknown; }
    public boolean isOutcomeUnknown() { return outcomeUnknown; }
}
