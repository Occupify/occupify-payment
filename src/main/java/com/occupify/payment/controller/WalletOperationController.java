package com.occupify.payment.controller;

import com.occupify.payment.dto.request.DepositRequest;
import com.occupify.payment.dto.request.WithdrawalRequest;
import com.occupify.payment.dto.response.WalletOperationResponse;
import com.occupify.payment.dto.response.WalletFinancialSummaryResponse;
import com.occupify.payment.dto.response.base.PageResponse;
import com.occupify.payment.dto.response.base.SingleResponse;
import com.occupify.payment.entity.WalletOperation;
import com.occupify.payment.exception.BaseAppException;
import com.occupify.payment.exception.error.PaymentErrorCode;
import com.occupify.payment.security.UserContextHolder;
import com.occupify.payment.service.WalletOperationService;
import com.occupify.payment.service.WalletHistoryService;
import com.occupify.payment.enums.WalletOperationStatus;
import java.time.LocalDate;
import org.springframework.data.domain.Page;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/wallets/me")
public class WalletOperationController extends AbstractBaseController {
    private final WalletOperationService service;
    private final WalletHistoryService historyService;
    public WalletOperationController(WalletOperationService service, WalletHistoryService historyService) { this.service = service; this.historyService = historyService; }

    @PostMapping("/deposits")
    public ResponseEntity<SingleResponse<WalletOperationResponse>> deposit(@Valid @RequestBody DepositRequest request) {
        WalletOperation operation = service.createDeposit(requireUser(), request.getAmount());
        return responseFactory.success(HttpStatus.ACCEPTED, WalletOperationResponse.from(operation), "Deposit sandbox operation accepted");
    }

    @PostMapping("/withdrawals")
    public ResponseEntity<SingleResponse<WalletOperationResponse>> withdraw(@Valid @RequestBody WithdrawalRequest request) {
        WalletOperation operation = service.createWithdrawal(requireUser(), request);
        return responseFactory.success(HttpStatus.ACCEPTED, WalletOperationResponse.from(operation), "Withdrawal sandbox operation accepted");
    }

    @GetMapping("/operations/{id}")
    public ResponseEntity<SingleResponse<WalletOperationResponse>> getOperation(@PathVariable UUID id) {
        return success(WalletOperationResponse.from(service.getOwnedOperation(requireUser(), id)), "Wallet operation retrieved");
    }

    @GetMapping("/transactions")
    public ResponseEntity<SingleResponse<PageResponse<WalletOperationResponse>>> history(
            @RequestParam(defaultValue = "all") String direction, @RequestParam(required = false) WalletOperationStatus status,
            @RequestParam(required = false) LocalDate fromDate, @RequestParam(required = false) LocalDate toDate,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        Page<WalletOperationResponse> result = historyService.search(requireUser(), direction, status, fromDate, toDate, page, size)
                .map(WalletOperationResponse::from);
        return responseFactory.success(org.springframework.http.HttpStatus.OK, PageResponse.from(result), "Wallet history retrieved");
    }

    @GetMapping("/financial-summary")
    public ResponseEntity<SingleResponse<WalletFinancialSummaryResponse>> summary(
            @RequestParam(required = false) LocalDate fromDate, @RequestParam(required = false) LocalDate toDate) {
        return success(historyService.summary(requireUser(), fromDate, toDate), "Wallet financial summary retrieved");
    }

    private UUID requireUser() {
        UUID userId = UserContextHolder.getUserId();
        if (userId == null) throw new BaseAppException(PaymentErrorCode.UNAUTHORIZED_WALLET_ACCESS, "User context required");
        return userId;
    }
}
