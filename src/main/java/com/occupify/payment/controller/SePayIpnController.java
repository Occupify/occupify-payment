package com.occupify.payment.controller;

import com.occupify.payment.dto.request.SePayIpnRequest;
import com.occupify.payment.exception.BaseAppException;
import com.occupify.payment.exception.error.PaymentErrorCode;
import com.occupify.payment.service.impl.WalletOperationWriter;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import lombok.Value;

@RestController
@RequestMapping("/payments/sepay")
public class SePayIpnController extends AbstractBaseController {
    private final WalletOperationWriter writer;
    public SePayIpnController(WalletOperationWriter writer) { this.writer = writer; }

    @PostMapping("/ipn")
    public ResponseEntity<IpnResponse> receive(@RequestHeader(value = "Authorization", required = false) String authorization,
                                                    @RequestBody SePayIpnRequest request) {
        if (!writer.authenticate(authorization)) throw new BaseAppException(PaymentErrorCode.INVALID_SEPAY_IPN);
        writer.processIpn(request);
        return ResponseEntity.ok(new IpnResponse(true));
    }
    @Value private static class IpnResponse { boolean success; }
}
