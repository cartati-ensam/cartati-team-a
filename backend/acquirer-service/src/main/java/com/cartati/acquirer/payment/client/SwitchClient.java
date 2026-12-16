package com.cartati.acquirer.payment.client;

import com.cartati.common.logging.TransactionIdMdcFilter;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class SwitchClient {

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
}
