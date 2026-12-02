package com.occupify.payment.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.occupify.payment.config.JpaAuditingConfig;
import com.occupify.payment.entity.User;
import com.occupify.payment.entity.Wallet;
import com.occupify.payment.entity.WalletOperation;
import com.occupify.payment.enums.WalletOperationStatus;
import com.occupify.payment.enums.WalletOperationType;
import com.occupify.payment.service.impl.WalletHistoryServiceImpl;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;

@DataJpaTest
@Import({JpaAuditingConfig.class, WalletHistoryServiceImpl.class})
class WalletOperationHistoryTest {
    @Autowired UserRepository users;
    @Autowired WalletRepository wallets;
    @Autowired WalletOperationRepository operations;
    @Autowired WalletHistoryServiceImpl history;

    @Test
    void filtersByDirectionStatusAndOwnerAndCountsSuccessOnly() {
        User user = users.saveAndFlush(User.builder().id(UUID.randomUUID()).email("history-owner@test.local").fullName("Owner").build());
        Wallet wallet = wallets.saveAndFlush(Wallet.builder().user(user).build());
        add(user, wallet, WalletOperationType.DEPOSIT, WalletOperationStatus.SUCCESS, "100000", "WOP-HIST-1");
        add(user, wallet, WalletOperationType.WITHDRAWAL, WalletOperationStatus.SUCCESS, "50000", "WOP-HIST-2");
        add(user, wallet, WalletOperationType.DEPOSIT, WalletOperationStatus.PENDING, "20000", "WOP-HIST-3");
        add(user, wallet, WalletOperationType.DEPOSIT, WalletOperationStatus.FAILED, "30000", "WOP-HIST-4");

        assertThat(history.search(user.getId(), "all", null, null, null, 0, 20).getTotalElements()).isEqualTo(4);
        assertThat(history.search(user.getId(), "in", null, null, null, 0, 20).getTotalElements()).isEqualTo(3);
        assertThat(history.search(user.getId(), "all", WalletOperationStatus.SUCCESS, null, null, 0, 20).getTotalElements()).isEqualTo(2);
        assertThat(history.search(user.getId(), "all", null, LocalDate.now().minusDays(1), null, 0, 20).getTotalElements()).isEqualTo(4);
        assertThat(history.search(user.getId(), "all", null, null, LocalDate.now().plusDays(1), 0, 20).getTotalElements()).isEqualTo(4);
        assertThat(history.search(user.getId(), "out", WalletOperationStatus.SUCCESS, LocalDate.now().minusDays(1), LocalDate.now().plusDays(1), 0, 20).getTotalElements()).isEqualTo(1);

        var summaryAll = history.summary(user.getId(), null, null);
        assertThat(summaryAll.getTotalDeposit()).isEqualByComparingTo("100000");
        assertThat(summaryAll.getTotalWithdrawal()).isEqualByComparingTo("50000");
        assertThat(summaryAll.getMonthly()).hasSize(6);

        var summaryFromOnly = history.summary(user.getId(), LocalDate.now().minusDays(1), null);
        assertThat(summaryFromOnly.getTotalDeposit()).isEqualByComparingTo("100000");

        var summaryToOnly = history.summary(user.getId(), null, LocalDate.now().plusDays(1));
        assertThat(summaryToOnly.getTotalWithdrawal()).isEqualByComparingTo("50000");

        var summaryRange = history.summary(user.getId(), LocalDate.now().minusDays(1), LocalDate.now().plusDays(1));
        assertThat(summaryRange.getTotalDeposit()).isEqualByComparingTo("100000");
        assertThat(summaryRange.getTotalWithdrawal()).isEqualByComparingTo("50000");
        assertThat(summaryRange.getMonthly()).hasSize(6);
    }

    private void add(User user, Wallet wallet, WalletOperationType type, WalletOperationStatus status, String amount, String reference) {
        operations.saveAndFlush(WalletOperation.builder().userId(user.getId()).wallet(wallet).type(type).status(status)
                .amount(new BigDecimal(amount)).referenceCode(reference).bankAccountXid("sandbox-xid").build());
    }
}
