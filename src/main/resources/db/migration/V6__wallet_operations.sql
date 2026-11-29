ALTER TABLE wallets
    ADD COLUMN withdrawal_reserved_balance DECIMAL(19, 4) NOT NULL DEFAULT 0.0000;

ALTER TABLE wallets
    ADD CONSTRAINT chk_wallets_withdrawal_reserved_positive
        CHECK (withdrawal_reserved_balance >= 0);

-- This index is also the migration safety check: duplicates cause Flyway to stop.
-- Reconcile duplicate wallet balances manually before deploying if this creation fails.
CREATE UNIQUE INDEX uq_wallets_user_id ON wallets(user_id);

CREATE TABLE wallet_operations (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users(id),
    wallet_id UUID NOT NULL REFERENCES wallets(id),
    operation_type VARCHAR(20) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    amount DECIMAL(19, 4) NOT NULL,
    reference_code VARCHAR(64) NOT NULL UNIQUE,
    sepay_transaction_id VARCHAR(100) UNIQUE,
    bank_account_xid VARCHAR(64) NOT NULL,
    bank_code VARCHAR(30),
    bank_account_number VARCHAR(40),
    bank_account_name VARCHAR(150),
    failure_reason VARCHAR(500),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_wallet_operations_type CHECK (operation_type IN ('DEPOSIT', 'WITHDRAWAL')),
    CONSTRAINT chk_wallet_operations_status CHECK (status IN ('PENDING', 'SUCCESS', 'FAILED')),
    CONSTRAINT chk_wallet_operations_amount_positive CHECK (amount > 0)
);

CREATE INDEX idx_wallet_operations_wallet_created ON wallet_operations(wallet_id, created_at DESC, id DESC);
CREATE INDEX idx_wallet_operations_user_created ON wallet_operations(user_id, created_at DESC, id DESC);

ALTER TABLE transactions ALTER COLUMN contract_id DROP NOT NULL;
ALTER TABLE transactions ADD COLUMN wallet_operation_id UUID;
ALTER TABLE transactions
    ADD CONSTRAINT fk_transactions_wallet_operation
        FOREIGN KEY (wallet_operation_id) REFERENCES wallet_operations(id);
CREATE UNIQUE INDEX uq_transactions_wallet_operation ON transactions(wallet_operation_id);
