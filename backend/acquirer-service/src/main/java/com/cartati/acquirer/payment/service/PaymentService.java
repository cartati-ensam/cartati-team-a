package com.cartati.acquirer.payment.service;

import com.cartati.acquirer.merchant.service.MerchantService;
import com.cartati.acquirer.payment.client.SwitchAuthorizationRequest;
import com.cartati.acquirer.payment.client.SwitchAuthorizationResponse;
import com.cartati.acquirer.payment.client.SwitchClient;
import com.cartati.acquirer.payment.domain.Payment;
import com.cartati.acquirer.payment.dto.CreatePaymentRequest;
import com.cartati.acquirer.payment.dto.PaymentResponse;
import com.cartati.acquirer.payment.exception.IdempotencyConflictException;
import com.cartati.acquirer.payment.exception.PaymentForbiddenException;
import com.cartati.acquirer.payment.exception.PaymentUnauthenticatedException;
import com.cartati.acquirer.payment.util.CardExpiry;
import com.cartati.common.card.PanMasking;
import com.cartati.common.logging.TransactionMdc;
import com.cartati.common.money.Money;
import com.cartati.common.status.TransactionStatus;
import com.cartati.common.time.DateTimes;
import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;

@Service
public class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);
    private static final String DEFAULT_CHANNEL = "ECOMMERCE";
    private static final String DEFAULT_COUNTRY = "MA";

    private final PaymentTransactionStore store;
    private final SwitchClient switchClient;
    private final MerchantService merchantService;
    private final Clock clock;

    public PaymentService(
            PaymentTransactionStore store,
            SwitchClient switchClient,
            MerchantService merchantService,
            Clock clock) {
        this.store = store;
        this.switchClient = switchClient;
        this.merchantService = merchantService;
        this.clock = clock;
    }

    public PaymentResponse createTransaction(CreatePaymentRequest request) {
        Money amount = Money.ofMinor(request.amountMinor(), request.currency());
        // Accepts MM/YY and Team C's virtual-card validity (dd/MM HH:mm); the switch only gets MM/YY.
        String expiry = CardExpiry.normalize(request.expiry(), clock);
        Instant now = Instant.now();

        ResolvedPayment resolved = resolveOrCreatePayment(request, amount, now);
        Payment payment = resolved.payment();
        TransactionMdc.set(payment.getTransactionId());

        if (!resolved.createdNow()) {
            boolean otpResubmission = payment.getStatus() == TransactionStatus.OTP_REQUIRED
                    && request.otp() != null && !request.otp().isBlank();
            if (!otpResubmission) {
                log.info("Idempotent duplicate request: returning stored payment status={} amount={} {}",
                        payment.getStatus(), amount.toBigDecimal(), amount.currencyCode());
                return PaymentResponse.from(payment, request.currency());
            }
        }

        SwitchAuthorizationRequest switchReq = new SwitchAuthorizationRequest(
                payment.getTransactionId(),
                amount.amountMinor(),
                amount.currencyCode(),
                request.pan(),
                expiry,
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

    public PaymentResponse captureTransaction(UUID transactionId) {
        TransactionMdc.set(transactionId);
        Payment captured = store.capture(transactionId, Instant.now());
        switchClient.capture(transactionId);
        Money amount = captured.toMoney(Money.MAD);
        log.info("Captured acquirer transaction status={} amount={} {}",
                captured.getStatus(), amount.toBigDecimal(), amount.currencyCode());
        return PaymentResponse.from(captured, Money.MAD);
    }

    public PaymentResponse cancelTransaction(UUID transactionId, UUID callerUserId) {
        TransactionMdc.set(transactionId);
        if (callerUserId == null) {
            throw new PaymentUnauthenticatedException("X-User-Id is required");
        }
        Payment existing = store.getById(transactionId);
        UUID callerMerchantId = merchantService.findMerchantIdByOwnerUserId(callerUserId)
                .orElseThrow(() -> new PaymentForbiddenException(
                        "No merchant linked to user " + callerUserId));
        if (!callerMerchantId.equals(existing.getMerchantId())) {
            throw new PaymentForbiddenException(
                    "Payment " + transactionId + " does not belong to merchant " + callerMerchantId);
        }

        Payment cancelled = store.cancel(transactionId, Instant.now());
        switchClient.reverse(transactionId);
        Money amount = cancelled.toMoney(Money.MAD);
        log.info("Cancelled acquirer transaction status={} amount={} {}",
                cancelled.getStatus(), amount.toBigDecimal(), amount.currencyCode());
        return PaymentResponse.from(cancelled, Money.MAD);
    }

    private ResolvedPayment resolveOrCreatePayment(CreatePaymentRequest request, Money amount, Instant now) {
        Optional<Payment> existing = findExistingPayment(request);
        if (existing.isPresent()) {
            Payment payment = existing.get();
            TransactionMdc.set(payment.getTransactionId());
            assertSamePaymentRequest(payment, request, amount);
            return new ResolvedPayment(payment, false);
        }

        try {
            Payment created = store.createPending(request, amount, now);
            TransactionMdc.set(created.getTransactionId());
            log.info("Created acquirer transaction status={} amount={} {} pan={}",
                    created.getStatus(), amount.toBigDecimal(), amount.currencyCode(), created.getPanMasked());
            return new ResolvedPayment(created, true);
        } catch (DataIntegrityViolationException ex) {
            Payment payment = findExistingPayment(request)
                    .orElseThrow(() -> ex);
            TransactionMdc.set(payment.getTransactionId());
            assertSamePaymentRequest(payment, request, amount);
            return new ResolvedPayment(payment, false);
        }
    }

    private Optional<Payment> findExistingPayment(CreatePaymentRequest request) {
        if (request.transactionId() != null) {
            Optional<Payment> byId = store.findById(request.transactionId());
            if (byId.isPresent()) {
                return byId;
            }
        }
        return store.findByIdempotencyKey(request.idempotencyKey());
    }

    private static void assertSamePaymentRequest(Payment existing, CreatePaymentRequest request, Money amount) {
        String requestedMaskedPan = PanMasking.mask(request.pan());
        boolean same = existing.getIdempotencyKey().equals(request.idempotencyKey())
                && existing.getMerchantId().equals(request.merchantId())
                && Objects.equals(existing.getTerminalId(), request.terminalId())
                && existing.getAmountCents().equals(amount.amountMinor())
                && existing.getPanMasked().equals(requestedMaskedPan);
        if (!same) {
            throw new IdempotencyConflictException(
                    "Idempotency conflict: request payload does not match existing payment "
                            + existing.getTransactionId());
        }
    }

    private record ResolvedPayment(Payment payment, boolean createdNow) {
    }
}
