package com.occupify.payment.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import com.occupify.payment.dto.request.WithdrawalRequest;
import com.occupify.payment.entity.User;
import com.occupify.payment.entity.Wallet;
import com.occupify.payment.enums.WalletOperationType;
import com.occupify.payment.service.WalletOperationService;
import com.occupify.payment.service.sepay.SePayBankHubClient;
import com.occupify.payment.service.sepay.SePayTransactionResult;
import com.occupify.payment.service.sepay.SePayProviderException;
import java.math.BigDecimal;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "app.sepay.bankhub.client-id=test-client", "app.sepay.bankhub.client-secret=test-secret",
        "app.sepay.bankhub.bank-account-xid=sandbox-xid", "app.sepay.bankhub.ipn-api-key=test-ipn-key"
})
class WalletWithdrawalConcurrencyTest {
    @Autowired UserRepository users;
    @Autowired WalletRepository wallets;
    @Autowired WalletOperationRepository operations;
    @Autowired WalletOperationService service;
    @MockBean SePayBankHubClient sePay;

    @Test
    void onlyOneConcurrentWithdrawalCanReserveFunds() throws Exception {
        UUID userId = UUID.randomUUID();
        User user = users.saveAndFlush(User.builder().id(userId).email(userId + "@withdraw.test").fullName("Concurrent").build());
        Wallet wallet = wallets.saveAndFlush(Wallet.builder().user(user).availableBalance(new BigDecimal("100000"))
                .lockedBalance(new BigDecimal("1000000")).build());
        when(sePay.createMockTransaction(any(), any(), anyString())).thenAnswer(invocation ->
                new SePayTransactionResult(UUID.randomUUID().toString(), null, invocation.getArgument(0),
                        invocation.getArgument(1), "sandbox-xid", invocation.getArgument(2)));
        WithdrawalRequest request = request();
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(2);
        try {
            var first = executor.submit(() -> attempt(userId, request, ready, start));
            var second = executor.submit(() -> attempt(userId, request, ready, start));
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            int accepted = (first.get(10, TimeUnit.SECONDS) ? 1 : 0) + (second.get(10, TimeUnit.SECONDS) ? 1 : 0);
            assertThat(accepted).isEqualTo(1);
        } finally {
            executor.shutdownNow();
        }

        Wallet updated = wallets.findById(wallet.getId()).orElseThrow();
        assertThat(updated.getAvailableBalance()).isEqualByComparingTo("30000");
        assertThat(updated.getWithdrawalReservedBalance()).isEqualByComparingTo("70000");
        assertThat(operations.findAll().stream().filter(o -> userId.equals(o.getUserId()) && o.getType() == WalletOperationType.WITHDRAWAL)).hasSize(1);
    }

    @Test
    void unknownProviderOutcomeKeepsDepositPendingForReconciliation() {
        UUID userId = UUID.randomUUID();
        User user = users.saveAndFlush(User.builder().id(userId).email(userId + "@deposit.test").fullName("Deposit").build());
        Wallet wallet = wallets.saveAndFlush(Wallet.builder().user(user).availableBalance(BigDecimal.ZERO).build());
        when(sePay.createMockTransaction(any(), any(), anyString())).thenThrow(new SePayProviderException("timeout", true));

        var operation = service.createDeposit(userId, new BigDecimal("10000"));

        assertThat(operation.getStatus()).isEqualTo(com.occupify.payment.enums.WalletOperationStatus.PENDING);
        assertThat(wallets.findById(wallet.getId()).orElseThrow().getAvailableBalance()).isEqualByComparingTo("0");
    }

    @Test
    void definiteProviderFailureReleasesWithdrawalReserve() {
        UUID userId = UUID.randomUUID();
        User user = users.saveAndFlush(User.builder().id(userId).email(userId + "@failed-withdraw.test").fullName("Failed withdrawal").build());
        Wallet wallet = wallets.saveAndFlush(Wallet.builder().user(user).availableBalance(new BigDecimal("100000")).build());
        when(sePay.createMockTransaction(any(), any(), anyString())).thenThrow(new SePayProviderException("rejected", false));

        var operation = service.createWithdrawal(userId, request());

        assertThat(operation.getStatus()).isEqualTo(com.occupify.payment.enums.WalletOperationStatus.FAILED);
        Wallet restored = wallets.findById(wallet.getId()).orElseThrow();
        assertThat(restored.getAvailableBalance()).isEqualByComparingTo("100000");
        assertThat(restored.getWithdrawalReservedBalance()).isEqualByComparingTo("0");
    }

    private boolean attempt(UUID userId, WithdrawalRequest request, CountDownLatch ready, CountDownLatch start) {
        ready.countDown();
        try {
            start.await(); service.createWithdrawal(userId, request); return true;
        } catch (RuntimeException ex) { return false; }
        catch (InterruptedException ex) { Thread.currentThread().interrupt(); return false; }
    }

    private static WithdrawalRequest request() {
        WithdrawalRequest request = new WithdrawalRequest(); request.setAmount(new BigDecimal("70000"));
        request.setBankCode("VCB"); request.setAccountNumber("123456789"); request.setAccountName("TEST USER");
        return request;
    }
}
