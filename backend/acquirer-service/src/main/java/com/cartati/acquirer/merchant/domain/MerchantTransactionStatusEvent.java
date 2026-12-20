package com.cartati.acquirer.merchant.domain;

import com.cartati.common.status.RefusalCode;
import com.cartati.common.status.TransactionStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * Merchant-local copy of each accepted transaction.status.changed event.
 * It feeds the MER-03 timeline and the MER-05/MER-06 day aggregates without
 * letting the merchant module read the payment module's status history.
 */
@Entity
@Table(name = "merchant_transaction_status_events")
public class MerchantTransactionStatusEvent {

    @Id
    @Column(name = "event_id", nullable = false, updatable = false)
    private UUID eventId;

    @Column(name = "transaction_id", nullable = false, updatable = false)
    private UUID transactionId;

    @Column(name = "merchant_id", nullable = false, updatable = false, length = 64)
    private String merchantId;

    @Column(nullable = false, updatable = false)
    private long sequence;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 20)
    private TransactionStatus status;

    @Column(name = "previous_status", length = 20)
    private String previousStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "refusal_code", length = 40)
    private RefusalCode refusalCode;

    @Column(name = "authorization_code", length = 64)
    private String authorizationCode;

    @Column(name = "captured_amount_minor", nullable = false, updatable = false)
    private long capturedAmountMinor;

    @Column(name = "occurred_at", nullable = false, updatable = false)
    private Instant occurredAt;

    public UUID getEventId() { return eventId; }
    public void setEventId(UUID eventId) { this.eventId = eventId; }

    public UUID getTransactionId() { return transactionId; }
    public void setTransactionId(UUID transactionId) { this.transactionId = transactionId; }

    public String getMerchantId() { return merchantId; }
    public void setMerchantId(String merchantId) { this.merchantId = merchantId; }

    public long getSequence() { return sequence; }
    public void setSequence(long sequence) { this.sequence = sequence; }

    public TransactionStatus getStatus() { return status; }
    public void setStatus(TransactionStatus status) { this.status = status; }

    public String getPreviousStatus() { return previousStatus; }
    public void setPreviousStatus(String previousStatus) { this.previousStatus = previousStatus; }

    public RefusalCode getRefusalCode() { return refusalCode; }
    public void setRefusalCode(RefusalCode refusalCode) { this.refusalCode = refusalCode; }

    public String getAuthorizationCode() { return authorizationCode; }
    public void setAuthorizationCode(String authorizationCode) { this.authorizationCode = authorizationCode; }

    public long getCapturedAmountMinor() { return capturedAmountMinor; }
    public void setCapturedAmountMinor(long capturedAmountMinor) { this.capturedAmountMinor = capturedAmountMinor; }

    public Instant getOccurredAt() { return occurredAt; }
    public void setOccurredAt(Instant occurredAt) { this.occurredAt = occurredAt; }
}
