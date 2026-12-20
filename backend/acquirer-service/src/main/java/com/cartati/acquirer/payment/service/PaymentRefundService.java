package com.cartati.acquirer.payment.service;

import com.cartati.acquirer.payment.client.SwitchClient;
import com.cartati.acquirer.payment.dto.SwitchRefundRequest;
import com.cartati.acquirer.payment.dto.SwitchRefundResponse;
import org.springframework.stereotype.Service;

/**
 * Payment-module facade used by other modules (e.g. merchant) to call switch refunds.
 * Keeps switch client/DTO types inside the payment module.
 */
@Service
public class PaymentRefundService {

    private final SwitchClient switchClient;

    public PaymentRefundService(SwitchClient switchClient) {
        this.switchClient = switchClient;
    }

    public SwitchRefundResult refund(SwitchRefundCommand command) {
        SwitchRefundResponse response = switchClient.refund(new SwitchRefundRequest(
                command.refundId(),
                command.transactionId(),
                command.amountMinor(),
                command.currency(),
                command.reason(),
                command.requestedAt()));
        return new SwitchRefundResult(
                response != null ? response.refundId() : null,
                response != null ? response.transactionId() : null,
                response != null ? response.status() : null,
                response != null ? response.refusalCode() : null,
                response != null ? response.respondedAt() : null);
    }
}
