package com.occupify.payment.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.occupify.payment.config.JpaAuditingConfig;
import com.occupify.payment.dto.response.ResponseFactory;
import com.occupify.payment.entity.User;
import com.occupify.payment.entity.Wallet;
import com.occupify.payment.exception.BaseAppException;
import com.occupify.payment.repository.UserRepository;
import com.occupify.payment.repository.WalletRepository;
import com.occupify.payment.security.UserContext;
import com.occupify.payment.security.UserContextHolder;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;

@DataJpaTest
@Import({JpaAuditingConfig.class, WalletController.class, ResponseFactory.class})
class WalletReadApiTest {
    @Autowired WalletController controller;
    @Autowired UserRepository users;
    @Autowired WalletRepository wallets;

    @AfterEach void clearContext() { UserContextHolder.clear(); }

    @Test
    void walletCanBeReadOnlyByOwnerOrAdmin() {
        User owner = createUser("read-owner");
        User other = createUser("read-other");
        Wallet wallet = wallets.saveAndFlush(Wallet.builder().user(owner).build());

        UserContextHolder.setContext(context(owner.getId(), "USER"));
        assertThat(controller.getWalletByUserId(owner.getId()).getBody().getData().getWalletId()).isEqualTo(wallet.getId());

        UserContextHolder.setContext(context(other.getId(), "USER"));
        assertThatThrownBy(() -> controller.getWalletByUserId(owner.getId())).isInstanceOf(BaseAppException.class);

        UserContextHolder.setContext(context(other.getId(), "ADMIN"));
        assertThat(controller.getWalletByUserId(owner.getId()).getBody().getData().getWalletId()).isEqualTo(wallet.getId());
        assertThat(controller.getWalletByUserId(owner.getId()).getBody().getData().getCurrency()).isEqualTo("VND");
    }

    @Test
    void walletWithoutAuthenticatedUserIsRejected() {
        UserContextHolder.clear();
        assertThatThrownBy(() -> controller.getMyWallet()).isInstanceOf(BaseAppException.class);
    }

    private User createUser(String suffix) {
        return users.saveAndFlush(User.builder().id(UUID.randomUUID()).email(suffix + "@test.local").fullName(suffix).build());
    }
    private static UserContext context(UUID id, String role) {
        return UserContext.builder().userId(id).role(role).email("user@test.local").build();
    }
}
