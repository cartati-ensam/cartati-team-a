package com.cartati.acquirer.payment.service;

import com.cartati.acquirer.payment.client.SwitchAuthorizationRequest;
import com.cartati.acquirer.payment.client.SwitchAuthorizationResponse;
import com.cartati.acquirer.payment.client.SwitchClient;
import com.cartati.acquirer.payment.domain.Payment;
import com.cartati.acquirer.payment.dto.CreatePaymentRequest;
import com.cartati.acquirer.payment.dto.PaymentResponse;
import com.cartati.common.logging.TransactionMdc;
import com.cartati.common.money.Money;
import com.cartati.common.status.TransactionStatus;
import com.cartati.common.time.DateTimes;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;

@Service
public class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);
    private static final String DEFAULT_CHANNEL = "ECOMMERCE";
    private static final String DEFAULT_COUNTRY = "MA";

    private final PaymentTransactionStore store;
    private final SwitchClient switchClient;

    public PaymentService(PaymentTransactionStore store, SwitchClient switchClient) {
        this.store = store;
        this.switchClient = switchClient;
    }

    public PaymentResponse createTransaction(CreatePaymentRequest request) {
        Money amount = Money.ofMinor(request.amountMinor(), request.currency());
        Instant now = Instant.now();

        Payment payment = resolveOrCreatePayment(request, amount, now);
        TransactionMdc.set(payment.getTransactionId());

        if (isFinal(payment.getStatus())) {
            log.info("Returning stored payment status={} amount={} {}",
                    payment.getStatus(), amount.toBigDecimal(), amount.currencyCode());
            return PaymentResponse.from(payment, request.currency());
        }

        if (payment.getStatus() == TransactionStatus.OTP_REQUIRED
                && (request.otp() == null || request.otp().isBlank())) {
            log.info("Payment awaiting OTP submission");
            return PaymentResponse.from(payment, request.currency());
        }

        SwitchAuthorizationRequest switchReq = new SwitchAuthorizationRequest(
                payment.getTransactionId(),
                amount.amountMinor(),
                amount.currencyCode(),
                request.pan(),
                request.expiry(),
                request.cvv(),
                request.otp(),
                request.channel() != null ? request.channel() : DEFAULT_CHANNEL,
                request.merchantId().toString(),
                request.merchantCountry() != null ? request.merchantCountry() : DEFAULT_COUNTRY,
                DateTimes.format(now));

        try {
            SwitchAuthorizationResponse switchRes = switchClient.authorize(switchReq);
            if (switchRes == null || switchRes.status() == null) {
                log.warn("Empty response from switch; keeping payment EN_ATTENTE");
                return PaymentResponse.from(payment, request.currency());
            }

            Payment updated = store.applyDecision(
                    payment.getTransactionId(),
                    switchRes.status(),
                    switchRes.refusalCode(),
                    switchRes.authorizationCode(),
                    request.currency(),
                    Instant.now());

            log.info("Switch decision applied status={} refusalCode={} amount={} {}",
                    updated.getStatus(), updated.getRefusalCode(),
                    amount.toBigDecimal(), amount.currencyCode());

            return PaymentResponse.from(updated, request.currency(), switchRes.authorizationCode());
        } catch (RestClientException ex) {
            // Rule P1: never accepted by default; timeout or unavailable -> stays EN_ATTENTE.
            log.warn("Switch call failed or timed out; payment remains EN_ATTENTE: {}", ex.getMessage());
            return PaymentResponse.from(payment, request.currency());
        }
    }

    public PaymentResponse getTransaction(UUID transactionId) {
        TransactionMdc.set(transactionId);
        Payment payment = store.getById(transactionId);
        if (payment.getStatus() == TransactionStatus.EN_ATTENTE) {
            return pollPendingTransaction(transactionId);
        }
        log.info("Fetched acquirer transaction status={}", payment.getStatus());
        return PaymentResponse.from(payment, Money.MAD);
    }

    public PaymentResponse pollPendingTransaction(UUID transactionId) {
        TransactionMdc.set(transactionId);
        Payment payment = store.getById(transactionId);
        if (payment.getStatus() != TransactionStatus.EN_ATTENTE) {
            return PaymentResponse.from(payment, Money.MAD);
        }

        Optional<SwitchAuthorizationResponse> polled = switchClient.getAuthorization(transactionId);
        if (polled.isEmpty() || polled.get().status() == null
                || polled.get().status() == TransactionStatus.EN_ATTENTE) {
            log.info("Polled switch: payment still EN_ATTENTE");
            return PaymentResponse.from(payment, Money.MAD);
        }

        SwitchAuthorizationResponse switchRes = polled.get();
        Payment updated = store.applyDecision(
                transactionId,
                switchRes.status(),
                switchRes.refusalCode(),
                switchRes.authorizationCode(),
                Money.MAD,
                Instant.now());
        log.info("Polled switch decision applied status={} refusalCode={}",
                updated.getStatus(), updated.getRefusalCode());
        return PaymentResponse.from(updated, Money.MAD, switchRes.authorizationCode());
    }

    private Payment resolveOrCreatePayment(CreatePaymentRequest request, Money amount, Instant now) {
        if (request.transactionId() != null) {
            Optional<Payment> byId = store.findById(request.transactionId());
            if (byId.isPresent()) {
                return byId.get();
            }
        }
        Optional<Payment> existing = store.findByIdempotencyKey(request.idempotencyKey());
        if (existing.isPresent()) {
            return existing.get();
        }
        Payment created = store.createPending(request, amount, now);
        TransactionMdc.set(created.getTransactionId());
        log.info("Created acquirer transaction status={} amount={} {} pan={}",
                created.getStatus(), amount.toBigDecimal(), amount.currencyCode(), created.getPanMasked());
        return created;
    }

    private static boolean isFinal(TransactionStatus status) {
        return status == TransactionStatus.AUTORISEE
                || status == TransactionStatus.REFUSEE
                || status == TransactionStatus.ANNULEE
                || status == TransactionStatus.CAPTUREE
                || status == TransactionStatus.REMBOURSEE;
    }
}
