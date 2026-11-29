# Wallet and SePay Bank Hub sandbox API

This backend feature supports simulated wallet deposits and withdrawals. SePay sandbox creates test transactions and sends IPN notifications; it does not transfer real funds. There is no escrow or employer-to-freelancer transfer in these endpoints.

## Configuration

Copy `.env.example` to the ignored local file `payment.env`, then fill these values from the SePay Bank Hub sandbox account:

| Variable | Purpose |
|---|---|
| `SEPAY_BANKHUB_BASE_URL` | Keep `https://bankhub-api-sandbox.sepay.vn`. The service rejects any other host. |
| `SEPAY_BANKHUB_CLIENT_ID` / `SEPAY_BANKHUB_CLIENT_SECRET` | Server-side credentials for `POST /v1/token`. |
| `SEPAY_BANKHUB_BANK_ACCOUNT_XID` | XID of a linked sandbox bank account enabled for transaction simulations. |
| `SEPAY_BANKHUB_IPN_API_KEY` | Secret used in SePay's `Authorization: Apikey …` IPN header. |
| `SEPAY_BANKHUB_CONNECT_TIMEOUT_MS` / `SEPAY_BANKHUB_READ_TIMEOUT_MS` | Outbound HTTP timeouts. |

The API creates a token with Basic authentication, then calls `POST /v1/transaction/create` with Bearer authentication, `transfer_type=credit` or `debit`, an integer VND amount, and the operation reference as transaction content. SePay documents the endpoint as sandbox-only and states that it triggers the configured IPN webhook.

Set the SePay IPN URL to the public HTTPS route `POST https://<gateway-host>/payments/sepay/ipn`. For local development use an HTTPS tunnel and configure the gateway to forward this exact route without JWT. All `/wallets/**` routes remain authenticated. Do not expose the payment service's mock creation endpoints publicly without gateway authentication.

## Authenticated wallet APIs

The gateway supplies the user's trusted `X-User-Id` context. Do not send a user ID in request bodies.

### Read wallet

```http
GET /wallets/me
```

Returns available balance, escrow locked balance, withdrawal reserve and `currency: "VND"`.

### Create a deposit simulation

```http
POST /wallets/me/deposits
Content-Type: application/json

{"amount":100000}
```

Amount must be a whole VND value of at least 10,000. The response is HTTP 202 and includes an operation ID, reference code, status and `simulated: true`. The status stays `PENDING` until a matching IPN is accepted. A definite provider rejection marks it `FAILED`; an ambiguous timeout leaves it pending for reconciliation.

### Create a withdrawal simulation

```http
POST /wallets/me/withdrawals
Content-Type: application/json

{"amount":50000,"bankCode":"VCB","accountNumber":"123456789","accountName":"NGUYEN VAN A"}
```

Amount must be whole VND of at least 50,000 and cannot exceed available balance. The backend moves the amount from available balance into the withdrawal reserve before calling SePay with `transfer_type=debit`. Destination bank details are stored for the user's own history and are not sent to SePay. The response explicitly says `simulated: true`; it does not mean money was paid to that bank account.

### Poll operation status

```http
GET /wallets/me/operations/{operationId}
```

Only the wallet owner can retrieve an operation.

### Filter wallet operation history

```http
GET /wallets/me/transactions?direction=all&status=PENDING&fromDate=2026-11-01&toDate=2026-11-30&page=0&size=20
```

`direction` accepts `all`, `in`, or `out`; `status` accepts `PENDING`, `SUCCESS`, or `FAILED`. Dates are inclusive in `Asia/Ho_Chi_Minh`; page starts at zero and size is 1–100. The response includes only the current user's wallet operations, newest first, and masks withdrawal account numbers to their final four digits. Contract escrow and payout ledger entries are outside this history.

### Summary

```http
GET /wallets/me/financial-summary?fromDate=2026-11-01&toDate=2026-11-30
```

Totals include successful deposits and withdrawals only. Pending and failed operations do not count. The response also includes the last six calendar months.

## IPN example

SePay sends JSON similar to:

```json
{
  "bank_account_xid": "sandbox-account-xid",
  "transfer_type": "credit",
  "amount": 100000,
  "content": "WOP-...",
  "transaction_id": "provider-transaction-id"
}
```

The IPN route checks the `Authorization: Apikey <SEPAY_BANKHUB_IPN_API_KEY>` header and matches the type, amount, account XID and operation reference. A valid notification receives `{"success":true}`. Repeated notifications are idempotent. A successful operation adds one immutable `transactions` ledger row; pending and failed requests do not add a ledger row.

## SePay setup notes

Create/enable a sandbox company and link its test bank account in Bank Hub, then copy that account's XID into `SEPAY_BANKHUB_BANK_ACCOUNT_XID`. Configure transaction amount limits so the sandbox account can receive test simulations. Configure the IPN URL and API key separately from SePay event webhooks; this flow uses the transaction IPN with `Authorization: Apikey`.

References: [SePay sandbox transaction simulation](https://developer.sepay.vn/vi/bankhub/api/api-giao-dich/gia-lap-giao-dich), [Bank Hub token authentication](https://developer.sepay.vn/vi/bankhub/api/tong-quan-api), [transaction IPN](https://developer.sepay.vn/vi/bankhub/thong-bao-bien-dong-so-du).
