package com.cartati.acquirer.payment.service;

import com.cartati.acquirer.payment.domain.Payment;
import com.cartati.common.logging.TransactionMdc;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Periodically polls the switch for EN_ATTENTE payments until a final decision is reached (CFL-91).
 */
@Component
@ConditionalOnProperty(name = "acquirer.polling.enabled", havingValue = "true", matchIfMissing = true)
public class PendingPaymentPoller {

    private final PaymentTransactionStore store;
    private final PaymentService paymentService;

    public PendingPaymentPoller(PaymentTransactionStore store, PaymentService paymentService) {
        this.store = store;
        this.paymentService = paymentService;
    }

    @Scheduled(fixedDelayString = "${acquirer.polling.delay-ms:3000}")
    public void pollPending() {
        List<Payment> pending = store.findPendingTransactions();
        for (Payment payment : pending) {
            try (var ignored = TransactionMdc.open(payment.getTransactionId())) {
                paymentService.pollPendingTransaction(payment.getTransactionId());
            }
        }
    }
}
