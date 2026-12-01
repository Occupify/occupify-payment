package com.occupify.payment.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.occupify.payment.config.JpaAuditingConfig;
import com.occupify.payment.dto.request.SePayIpnRequest;
import com.occupify.payment.entity.User;
import com.occupify.payment.entity.Wallet;
import com.occupify.payment.entity.WalletOperation;
import com.occupify.payment.enums.WalletOperationStatus;
import com.occupify.payment.enums.WalletOperationType;
import com.occupify.payment.exception.BaseAppException;
import com.occupify.payment.repository.TransactionRepository;
import com.occupify.payment.repository.UserRepository;
import com.occupify.payment.repository.WalletOperationRepository;
import com.occupify.payment.repository.WalletRepository;
import com.occupify.payment.service.impl.WalletOperationWriter;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;

@DataJpaTest
@Import({JpaAuditingConfig.class, WalletOperationWriter.class})
@TestPropertySource(properties = "app.sepay.bankhub.ipn-api-key=ipn-test")
class WalletDepositServiceTest {
    @Autowired UserRepository users;
    @Autowired WalletRepository wallets;
    @Autowired WalletOperationRepository operations;
    @Autowired TransactionRepository transactions;
    @Autowired WalletOperationWriter writer;

    @Test
    void matchingIpnCreditsWalletAndRepeatedIpnWritesOnce() {
        User user = users.saveAndFlush(User.builder().id(UUID.randomUUID()).email("ipn-owner@test.local").fullName("IPN").build());
        Wallet wallet = wallets.saveAndFlush(Wallet.builder().user(user).availableBalance(BigDecimal.ZERO).build());
        WalletOperation operation = operations.saveAndFlush(WalletOperation.builder().userId(user.getId()).wallet(wallet)
                .type(WalletOperationType.DEPOSIT).status(WalletOperationStatus.PENDING).amount(new BigDecimal("100000"))
                .referenceCode("WOP-IPN-001").bankAccountXid("sandbox-xid").build());
        SePayIpnRequest ipn = ipn("WOP-IPN-001", "txn-ipn-001", "credit", "100000", "sandbox-xid");

        assertThat(writer.authenticate("Apikey ipn-test")).isTrue();
        writer.processIpn(ipn);
        writer.processIpn(ipn);
        wallets.flush(); operations.flush();

        assertThat(wallets.findById(wallet.getId()).orElseThrow().getAvailableBalance()).isEqualByComparingTo("100000");
        assertThat(operations.findById(operation.getId()).orElseThrow().getStatus()).isEqualTo(WalletOperationStatus.SUCCESS);
        assertThat(transactions.findByWalletOperation_Id(operation.getId())).hasSize(1);
    }

    @Test
    void mismatchedIpnDoesNotCreditWallet() {
        User user = users.saveAndFlush(User.builder().id(UUID.randomUUID()).email("bad-ipn@test.local").fullName("Bad IPN").build());
        Wallet wallet = wallets.saveAndFlush(Wallet.builder().user(user).availableBalance(BigDecimal.ZERO).build());
        operations.saveAndFlush(WalletOperation.builder().userId(user.getId()).wallet(wallet).type(WalletOperationType.DEPOSIT)
                .amount(new BigDecimal("100000")).referenceCode("WOP-IPN-002").bankAccountXid("sandbox-xid").build());
        SePayIpnRequest ipn = ipn("WOP-IPN-002", "txn-ipn-002", "credit", "99000", "sandbox-xid");

        assertThatThrownBy(() -> writer.processIpn(ipn)).isInstanceOf(BaseAppException.class);
        assertThat(wallets.findById(wallet.getId()).orElseThrow().getAvailableBalance()).isEqualByComparingTo("0");
    }

    @Test
    void withdrawalDebitIpnConsumesReserveWithoutChangingAvailableAgain() {
        User user = users.saveAndFlush(User.builder().id(UUID.randomUUID()).email("withdraw-ipn@test.local").fullName("Withdraw").build());
        Wallet wallet = wallets.saveAndFlush(Wallet.builder().user(user).availableBalance(new BigDecimal("50000"))
                .withdrawalReservedBalance(new BigDecimal("50000")).build());
        WalletOperation operation = operations.saveAndFlush(WalletOperation.builder().userId(user.getId()).wallet(wallet)
                .type(WalletOperationType.WITHDRAWAL).amount(new BigDecimal("50000")).referenceCode("WOP-IPN-003")
                .bankAccountXid("sandbox-xid").build());

        writer.processIpn(ipn("WOP-IPN-003", "txn-ipn-003", "debit", "50000", "sandbox-xid"));
        wallets.flush(); operations.flush();
        Wallet updated = wallets.findById(wallet.getId()).orElseThrow();
        assertThat(updated.getAvailableBalance()).isEqualByComparingTo("50000");
        assertThat(updated.getWithdrawalReservedBalance()).isEqualByComparingTo("0");
        assertThat(transactions.findByWalletOperation_Id(operation.getId())).hasSize(1);
    }

    private static SePayIpnRequest ipn(String ref, String transactionId, String type, String amount, String xid) {
        SePayIpnRequest request = new SePayIpnRequest(); request.setContent("Deposit " + ref);
        request.setTransactionId(transactionId); request.setTransferType(type); request.setAmount(new BigDecimal(amount));
        request.setBankAccountXid(xid); return request;
    }
}
