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
 * Merchant-side projection of a payment. Created and updated only from
 * transaction.status.changed events; no payment table is ever read here.
 */
@Entity
@Table(name = "merchant_transactions")
public class MerchantTransaction {

    @Id
    @Column(name = "transaction_id", nullable = false, updatable = false)
    private UUID transactionId;

    @Column(name = "transaction_id_text", nullable = false, updatable = false, length = 36)
    private String transactionIdText;

    @Column(name = "merchant_id", nullable = false, updatable = false, length = 64)
    private String merchantId;

    @Column(name = "terminal_id", length = 64)
    private String terminalId;

    @Column(nullable = false, updatable = false, length = 16)
    private String reference;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TransactionStatus status;

    @Column(name = "previous_status", length = 20)
    private String previousStatus;

    @Column(name = "refusal_code", length = 40)
    @Enumerated(EnumType.STRING)
    private RefusalCode refusalCode;

    @Column(name = "authorization_code", length = 64)
    private String authorizationCode;

    @Column(name = "amount_minor", nullable = false)
    private long amountMinor;

    @Column(name = "captured_amount_minor", nullable = false)
    private long capturedAmountMinor;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "masked_pan", nullable = false, length = 64)
    private String maskedPan;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private MerchantTransactionChannel channel;

    @Column(name = "terminal_label", length = 120)
    private String terminalLabel;

    @Column(nullable = false)
    private long sequence;

    public UUID getTransactionId() { return transactionId; }
    public void setTransactionId(UUID transactionId) { this.transactionId = transactionId; }

    public String getTransactionIdText() { return transactionIdText; }
    public void setTransactionIdText(String transactionIdText) { this.transactionIdText = transactionIdText; }

    public String getMerchantId() { return merchantId; }
    public void setMerchantId(String merchantId) { this.merchantId = merchantId; }

    public String getTerminalId() { return terminalId; }
    public void setTerminalId(String terminalId) { this.terminalId = terminalId; }

    public String getReference() { return reference; }
    public void setReference(String reference) { this.reference = reference; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }

    public TransactionStatus getStatus() { return status; }
    public void setStatus(TransactionStatus status) { this.status = status; }

    public String getPreviousStatus() { return previousStatus; }
    public void setPreviousStatus(String previousStatus) { this.previousStatus = previousStatus; }

    public RefusalCode getRefusalCode() { return refusalCode; }
    public void setRefusalCode(RefusalCode refusalCode) { this.refusalCode = refusalCode; }

    public String getAuthorizationCode() { return authorizationCode; }
    public void setAuthorizationCode(String authorizationCode) { this.authorizationCode = authorizationCode; }

    public long getAmountMinor() { return amountMinor; }
    public void setAmountMinor(long amountMinor) { this.amountMinor = amountMinor; }

    public long getCapturedAmountMinor() { return capturedAmountMinor; }
    public void setCapturedAmountMinor(long capturedAmountMinor) { this.capturedAmountMinor = capturedAmountMinor; }

    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }

    public String getMaskedPan() { return maskedPan; }
    public void setMaskedPan(String maskedPan) { this.maskedPan = maskedPan; }

    public MerchantTransactionChannel getChannel() { return channel; }
    public void setChannel(MerchantTransactionChannel channel) { this.channel = channel; }

    public String getTerminalLabel() { return terminalLabel; }
    public void setTerminalLabel(String terminalLabel) { this.terminalLabel = terminalLabel; }

    public long getSequence() { return sequence; }
    public void setSequence(long sequence) { this.sequence = sequence; }
}
