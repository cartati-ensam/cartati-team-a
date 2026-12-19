package com.cartati.acquirer.payment.domain;

import com.cartati.common.money.Money;
import com.cartati.common.status.RefusalCode;
import com.cartati.common.status.TransactionStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "payments")
public class Payment {

    @Id
    @Column(name = "transaction_id", nullable = false, updatable = false)
    private UUID transactionId;

    @Column(name = "idempotency_key", nullable = false, unique = true, length = 128)
    private String idempotencyKey;

    @Column(name = "merchant_id", nullable = false)
    private UUID merchantId;

    @Column(name = "terminal_id")
    private UUID terminalId;

    @Column(name = "amount_cents", nullable = false)
    private Long amountCents;

    @Column(name = "captured_amount_cents", nullable = false)
    private Long capturedAmountCents;

    @Column(name = "card_bin", nullable = false, length = 6)
    private String cardBin;

    @Column(name = "pan_masked", nullable = false, length = 19)
    private String panMasked;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private TransactionStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "refusal_code", length = 40)
    private RefusalCode refusalCode;

    @Column(name = "authorization_code", length = 32)
    private String authorizationCode;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Payment() {
    }

    public static Payment createPending(
            UUID transactionId,
            String idempotencyKey,
            UUID merchantId,
            UUID terminalId,
            Money amount,
            String cardBin,
            String panMasked,
            Instant now) {
        Payment payment = new Payment();
        payment.transactionId = transactionId;
        payment.idempotencyKey = idempotencyKey;
        payment.merchantId = merchantId;
        payment.terminalId = terminalId;
        payment.amountCents = amount.amountMinor();
        payment.capturedAmountCents = 0L;
        payment.cardBin = cardBin;
        payment.panMasked = panMasked;
        payment.status = TransactionStatus.EN_ATTENTE;
        payment.createdAt = now;
        payment.updatedAt = now;
        return payment;
    }

    public void applySwitchDecision(TransactionStatus nextStatus, RefusalCode refusalCode, Instant now) {
        applySwitchDecision(nextStatus, refusalCode, null, now);
    }

    public void applySwitchDecision(
            TransactionStatus nextStatus,
            RefusalCode refusalCode,
            String authorizationCode,
            Instant now) {
        this.status = this.status.transitionTo(nextStatus);
        this.refusalCode = nextStatus == TransactionStatus.REFUSEE ? refusalCode : null;
        this.authorizationCode = nextStatus == TransactionStatus.AUTORISEE ? authorizationCode : null;
        this.updatedAt = now;
    }

    public void capture(Instant now) {
        this.status = this.status.transitionTo(TransactionStatus.CAPTUREE);
        this.capturedAmountCents = this.amountCents;
        this.updatedAt = now;
    }

    public void cancel(Instant now) {
        this.status = this.status.transitionTo(TransactionStatus.ANNULEE);
        this.refusalCode = null;
        this.authorizationCode = null;
        this.updatedAt = now;
    }

    public Money toMoney(String currencyCode) {
        return Money.ofMinor(amountCents, currencyCode);
    }

    public BigDecimal amountAsBigDecimal(String currencyCode) {
        return toMoney(currencyCode).toBigDecimal();
    }

    public UUID getTransactionId() {
        return transactionId;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public UUID getMerchantId() {
        return merchantId;
    }

    public UUID getTerminalId() {
        return terminalId;
    }

    public Long getAmountCents() {
        return amountCents;
    }

    public Long getCapturedAmountCents() {
        return capturedAmountCents;
    }

    public String getCardBin() {
        return cardBin;
    }

    public String getPanMasked() {
        return panMasked;
    }

    public TransactionStatus getStatus() {
        return status;
    }

    public RefusalCode getRefusalCode() {
        return refusalCode;
    }

    public String getAuthorizationCode() {
        return authorizationCode;
    }

    public Long getVersion() {
        return version;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
