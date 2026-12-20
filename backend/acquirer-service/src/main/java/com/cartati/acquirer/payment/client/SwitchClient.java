package com.cartati.acquirer.payment.client;

import com.cartati.acquirer.payment.dto.SwitchRefundRequest;
import com.cartati.acquirer.payment.dto.SwitchRefundResponse;
import com.cartati.common.logging.TransactionIdMdcFilter;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

@Component
public class SwitchClient {

    private static final Logger log = LoggerFactory.getLogger(SwitchClient.class);

    private final RestClient switchRestClient;

    public SwitchClient(RestClient switchRestClient) {
        this.switchRestClient = switchRestClient;
    }

    public SwitchAuthorizationResponse authorize(SwitchAuthorizationRequest request) {
        return switchRestClient.post()
                .uri("/api/switch/authorizations")
                .contentType(MediaType.APPLICATION_JSON)
                .header(TransactionIdMdcFilter.HEADER, request.transactionId().toString())
                .body(request)
                .retrieve()
                .body(SwitchAuthorizationResponse.class);
    }

    public Optional<SwitchAuthorizationResponse> getAuthorization(UUID transactionId) {
        try {
            SwitchAuthorizationResponse response = switchRestClient.get()
                    .uri("/api/switch/authorizations/{transactionId}", transactionId)
                    .header(TransactionIdMdcFilter.HEADER, transactionId.toString())
                    .retrieve()
                    .body(SwitchAuthorizationResponse.class);
            return Optional.ofNullable(response);
        } catch (RestClientException ex) {
            log.warn("Failed to poll switch status: {}", ex.getMessage());
            return Optional.empty();
        }
    }

    public Optional<SwitchAuthorizationResponse> capture(UUID transactionId) {
        return postWithRetry("/api/switch/authorizations/{transactionId}/capture", transactionId, "capture");
    }

    public Optional<SwitchAuthorizationResponse> reverse(UUID transactionId) {
        return postWithRetry("/api/switch/authorizations/{transactionId}/reversal", transactionId, "reversal");
    }

    /**
     * Calls switch POST /api/switch/refunds. Idempotent on refundId: the same request may be retried
     * safely after a transient transport failure, so the refundId must never change between retries.
     */
    public SwitchRefundResponse refund(SwitchRefundRequest request) {
        int maxAttempts = 3;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                return switchRestClient.post()
                        .uri("/api/switch/refunds")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(TransactionIdMdcFilter.HEADER, request.transactionId().toString())
                        .body(request)
                        .retrieve()
                        .body(SwitchRefundResponse.class);
            } catch (RestClientResponseException ex) {
                // 4xx/5xx from switch: business or contract error, do not hide it.
                throw ex;
            } catch (RestClientException ex) {
                if (attempt == maxAttempts) {
                    throw ex;
                }
                log.warn("Switch refund attempt {}/{} failed for refundId={} txn={}: {}",
                        attempt, maxAttempts, request.refundId(), request.transactionId(), ex.getMessage());
            }
        }
        throw new IllegalStateException("Unreachable");
    }

    private Optional<SwitchAuthorizationResponse> postWithRetry(String path, UUID transactionId, String action) {
        int maxAttempts = 3;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                SwitchAuthorizationResponse response = switchRestClient.post()
                        .uri(path, transactionId)
                        .header(TransactionIdMdcFilter.HEADER, transactionId.toString())
                        .retrieve()
                        .body(SwitchAuthorizationResponse.class);
                return Optional.ofNullable(response);
            } catch (RestClientException ex) {
                log.warn("Switch {} attempt {}/{} failed: {}", action, attempt, maxAttempts, ex.getMessage());
            }
        }
        return Optional.empty();
    }
}
