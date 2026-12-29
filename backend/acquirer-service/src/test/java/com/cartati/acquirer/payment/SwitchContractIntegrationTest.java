package com.cartati.acquirer.payment;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cartati.acquirer.payment.service.PendingPaymentPoller;

import com.github.tomakehurst.wiremock.client.WireMock;

import com.cartati.acquirer.merchant.domain.Merchant;
import com.cartati.acquirer.merchant.domain.MerchantStatus;
import com.cartati.acquirer.merchant.repository.MerchantRepository;
import com.cartati.acquirer.payment.domain.Payment;
import com.cartati.acquirer.payment.repository.OutboxEventRepository;
import com.cartati.acquirer.payment.repository.PaymentRepository;
import com.cartati.acquirer.payment.repository.PaymentStatusHistoryRepository;
import com.cartati.common.status.RefusalCode;
import com.cartati.common.status.TransactionStatus;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest(properties = {
        "eureka.client.enabled=false",
        "management.tracing.enabled=false",
        "acquirer.outbox.enabled=false",
        "acquirer.polling.delay-ms=60000"
})
@AutoConfigureMockMvc
@Testcontainers
class SwitchContractIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    static final WireMockServer switchStub = new WireMockServer(wireMockConfig().dynamicPort());

    static {
        switchStub.start();
    }

    @AfterAll
    static void stopWireMock() {
        switchStub.stop();
    }

    @DynamicPropertySource
    static void registerProperties(DynamicPropertyRegistry registry) {
        registry.add("switch.base-url", switchStub::baseUrl);
        registry.add("switch.timeout-ms", () -> "500");
    }

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    PaymentRepository paymentRepository;

    @Autowired
    PaymentStatusHistoryRepository historyRepository;

    @Autowired
    OutboxEventRepository outboxRepository;

    @Autowired
    MerchantRepository merchantRepository;

    @Autowired
    PendingPaymentPoller pendingPaymentPoller;

    @BeforeEach
    void resetStub() {
        switchStub.resetAll();
    }

    @Test
    void authorizesPaymentAndUpdatesStatusToAutorisee() throws Exception {
        switchStub.stubFor(WireMock.post(urlEqualTo("/api/switch/authorizations"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withTransformers("response-template")
                        .withBody("""
                                {
                                  "transactionId": "{{jsonPath request.body '$.transactionId'}}",
                                  "status": "AUTORISEE",
                                  "authorizationCode": "AUTH99",
                                  "maskedPan": "497010******1234",
                                  "respondedAt": "2026-12-15T12:00:00Z"
                                }
                                """)));

        String body = """
                {
                  "idempotencyKey": "idem-%s",
                  "merchantId": "11111111-1111-1111-1111-111111111111",
                  "amountMinor": 2500,
                  "currency": "MAD",
                  "pan": "4970101234561234",
                  "expiry": "09/28",
                  "cvv": "123",
                  "channel": "ECOMMERCE"
                }
                """.formatted(UUID.randomUUID());

        MvcResult result = mockMvc.perform(post("/api/acquirer/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("AUTORISEE"))
                .andExpect(jsonPath("$.authorizationCode").value("AUTH99"))
                .andReturn();

        UUID txId = UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString())
                .get("transactionId").asText());

        Payment saved = paymentRepository.findById(txId).orElseThrow();
        assertThat(saved.getStatus()).isEqualTo(TransactionStatus.AUTORISEE);
        assertThat(historyRepository.findByTransactionIdOrderByCreatedAtAsc(txId))
                .extracting(h -> h.getToStatus())
                .containsExactly(TransactionStatus.EN_ATTENTE, TransactionStatus.AUTORISEE);

        switchStub.verify(postRequestedFor(urlEqualTo("/api/switch/authorizations"))
                .withHeader("X-Transaction-Id", equalTo(txId.toString()))
                .withRequestBody(matchingJsonPath("$.transactionId", equalTo(txId.toString())))
                .withRequestBody(matchingJsonPath("$.amountMinor", equalTo("2500")))
                .withRequestBody(matchingJsonPath("$.currency", equalTo("MAD")))
                .withRequestBody(matchingJsonPath("$.requestedAt")));
    }

    @Test
    void acceptsTeamCVirtualCardValidityAndForwardsMmYyToSwitch() throws Exception {
        LocalDateTime validUntil = LocalDateTime.now(ZoneOffset.UTC).plusHours(6)
                .withSecond(0)
                .withNano(0);
        String teamCExpiry = validUntil.format(DateTimeFormatter.ofPattern("dd/MM HH:mm", Locale.ROOT));
        String expectedExpiry = validUntil.format(DateTimeFormatter.ofPattern("MM/yy", Locale.ROOT));

        switchStub.stubFor(WireMock.post(urlEqualTo("/api/switch/authorizations"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withTransformers("response-template")
                        .withBody("""
                                {
                                  "transactionId": "{{jsonPath request.body '$.transactionId'}}",
                                  "status": "AUTORISEE",
                                  "authorizationCode": "AUTHTC",
                                  "maskedPan": "497010******1234",
                                  "respondedAt": "2026-12-15T12:00:00Z"
                                }
                                """)));

        String body = """
                {
                  "idempotencyKey": "idem-%s",
                  "merchantId": "11111111-1111-1111-1111-111111111111",
                  "amountMinor": 2500,
                  "currency": "MAD",
                  "pan": "4970101234561234",
                  "expiry": "%s",
                  "cvv": "123",
                  "channel": "ECOMMERCE"
                }
                """.formatted(UUID.randomUUID(), teamCExpiry);

        mockMvc.perform(post("/api/acquirer/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("AUTORISEE"));

        switchStub.verify(postRequestedFor(urlEqualTo("/api/switch/authorizations"))
                .withRequestBody(matchingJsonPath("$.expiry", equalTo(expectedExpiry))));
    }

    @Test
    void refusesPaymentWithRefusalCodeFromSwitch() throws Exception {
        switchStub.stubFor(WireMock.post(urlEqualTo("/api/switch/authorizations"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withTransformers("response-template")
                        .withBody("""
                                {
                                  "transactionId": "{{jsonPath request.body '$.transactionId'}}",
                                  "status": "REFUSEE",
                                  "refusalCode": "SOLDE_INSUFFISANT",
                                  "respondedAt": "2026-12-15T12:00:00Z"
                                }
                                """)));

        String body = """
                {
                  "idempotencyKey": "idem-%s",
                  "merchantId": "11111111-1111-1111-1111-111111111111",
                  "amountMinor": 1001,
                  "currency": "MAD",
                  "pan": "4970101234561234",
                  "expiry": "09/28",
                  "cvv": "123"
                }
                """.formatted(UUID.randomUUID());

        MvcResult result = mockMvc.perform(post("/api/acquirer/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("REFUSEE"))
                .andExpect(jsonPath("$.refusalCode").value("SOLDE_INSUFFISANT"))
                .andReturn();

        UUID txId = UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString())
                .get("transactionId").asText());

        Payment saved = paymentRepository.findById(txId).orElseThrow();
        assertThat(saved.getStatus()).isEqualTo(TransactionStatus.REFUSEE);
        assertThat(saved.getRefusalCode()).isEqualTo(RefusalCode.SOLDE_INSUFFISANT);
    }

    @Test
    void handlesTwoStepOtpWithSameTransactionId() throws Exception {
        switchStub.stubFor(WireMock.post(urlEqualTo("/api/switch/authorizations"))
                .withRequestBody(matchingJsonPath("$.otp", com.github.tomakehurst.wiremock.client.WireMock.absent()))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withTransformers("response-template")
                        .withBody("""
                                {
                                  "transactionId": "{{jsonPath request.body '$.transactionId'}}",
                                  "status": "OTP_REQUIRED",
                                  "respondedAt": "2026-12-15T12:00:00Z"
                                }
                                """)));

        switchStub.stubFor(WireMock.post(urlEqualTo("/api/switch/authorizations"))
                .withRequestBody(matchingJsonPath("$.otp", equalTo("654321")))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withTransformers("response-template")
                        .withBody("""
                                {
                                  "transactionId": "{{jsonPath request.body '$.transactionId'}}",
                                  "status": "AUTORISEE",
                                  "authorizationCode": "OTP001",
                                  "respondedAt": "2026-12-15T12:00:01Z"
                                }
                                """)));

        String idemKey = "idem-" + UUID.randomUUID();
        String step1 = """
                {
                  "idempotencyKey": "%s",
                  "merchantId": "11111111-1111-1111-1111-111111111111",
                  "amountMinor": 8888,
                  "currency": "MAD",
                  "pan": "4970101234561234",
                  "expiry": "09/28",
                  "cvv": "123"
                }
                """.formatted(idemKey);

        MvcResult res1 = mockMvc.perform(post("/api/acquirer/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(step1))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("OTP_REQUIRED"))
                .andReturn();

        JsonNode json1 = objectMapper.readTree(res1.getResponse().getContentAsString());
        UUID txId = UUID.fromString(json1.get("transactionId").asText());

        String step2 = """
                {
                  "idempotencyKey": "%s",
                  "transactionId": "%s",
                  "merchantId": "11111111-1111-1111-1111-111111111111",
                  "amountMinor": 8888,
                  "currency": "MAD",
                  "pan": "4970101234561234",
                  "expiry": "09/28",
                  "cvv": "123",
                  "otp": "654321"
                }
                """.formatted(idemKey, txId);

        mockMvc.perform(post("/api/acquirer/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(step2))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.transactionId").value(txId.toString()))
                .andExpect(jsonPath("$.status").value("AUTORISEE"))
                .andExpect(jsonPath("$.authorizationCode").value("OTP001"));
    }

    @Test
    void handlesOtpRetryAndFinalRefusalWithOtpInvalide() throws Exception {
        switchStub.stubFor(WireMock.post(urlEqualTo("/api/switch/authorizations"))
                .withRequestBody(matchingJsonPath("$.otp", com.github.tomakehurst.wiremock.client.WireMock.absent()))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withTransformers("response-template")
                        .withBody("""
                                {
                                  "transactionId": "{{jsonPath request.body '$.transactionId'}}",
                                  "status": "OTP_REQUIRED",
                                  "respondedAt": "2026-12-17T20:00:00Z"
                                }
                                """)));

        switchStub.stubFor(WireMock.post(urlEqualTo("/api/switch/authorizations"))
                .withRequestBody(matchingJsonPath("$.otp", equalTo("000000")))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withTransformers("response-template")
                        .withBody("""
                                {
                                  "transactionId": "{{jsonPath request.body '$.transactionId'}}",
                                  "status": "OTP_REQUIRED",
                                  "respondedAt": "2026-12-17T20:00:01Z"
                                }
                                """)));

        switchStub.stubFor(WireMock.post(urlEqualTo("/api/switch/authorizations"))
                .withRequestBody(matchingJsonPath("$.otp", equalTo("111111")))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withTransformers("response-template")
                        .withBody("""
                                {
                                  "transactionId": "{{jsonPath request.body '$.transactionId'}}",
                                  "status": "REFUSEE",
                                  "refusalCode": "OTP_INVALIDE",
                                  "respondedAt": "2026-12-17T20:00:02Z"
                                }
                                """)));

        String idemKey = "idem-" + UUID.randomUUID();
        UUID txId = UUID.randomUUID();
        String step1 = """
                {
                  "idempotencyKey": "%s",
                  "transactionId": "%s",
                  "merchantId": "11111111-1111-1111-1111-111111111111",
                  "amountMinor": 8888,
                  "currency": "MAD",
                  "pan": "4970101234561234",
                  "expiry": "09/28",
                  "cvv": "123"
                }
                """.formatted(idemKey, txId);

        mockMvc.perform(post("/api/acquirer/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(step1))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.transactionId").value(txId.toString()))
                .andExpect(jsonPath("$.status").value("OTP_REQUIRED"));

        String step2WrongOtp = """
                {
                  "idempotencyKey": "%s",
                  "transactionId": "%s",
                  "merchantId": "11111111-1111-1111-1111-111111111111",
                  "amountMinor": 8888,
                  "currency": "MAD",
                  "pan": "4970101234561234",
                  "expiry": "09/28",
                  "cvv": "123",
                  "otp": "000000"
                }
                """.formatted(idemKey, txId);

        mockMvc.perform(post("/api/acquirer/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(step2WrongOtp))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.transactionId").value(txId.toString()))
                .andExpect(jsonPath("$.status").value("OTP_REQUIRED"));

        String step3FinalRefusal = """
                {
                  "idempotencyKey": "%s",
                  "transactionId": "%s",
                  "merchantId": "11111111-1111-1111-1111-111111111111",
                  "amountMinor": 8888,
                  "currency": "MAD",
                  "pan": "4970101234561234",
                  "expiry": "09/28",
                  "cvv": "123",
                  "otp": "111111"
                }
                """.formatted(idemKey, txId);

        mockMvc.perform(post("/api/acquirer/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(step3FinalRefusal))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.transactionId").value(txId.toString()))
                .andExpect(jsonPath("$.status").value("REFUSEE"))
                .andExpect(jsonPath("$.refusalCode").value("OTP_INVALIDE"));

        Payment saved = paymentRepository.findById(txId).orElseThrow();
        assertThat(saved.getStatus()).isEqualTo(TransactionStatus.REFUSEE);
        assertThat(saved.getRefusalCode()).isEqualTo(RefusalCode.OTP_INVALIDE);
    }

    @Test
    void keepsPaymentEnAttenteWhenSwitchTimesOut() throws Exception {
        switchStub.stubFor(WireMock.post(urlEqualTo("/api/switch/authorizations"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withFixedDelay(1200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"status\":\"AUTORISEE\"}")));

        String body = """
                {
                  "idempotencyKey": "idem-%s",
                  "merchantId": "11111111-1111-1111-1111-111111111111",
                  "amountMinor": 9999,
                  "currency": "MAD",
                  "pan": "4970101234561234",
                  "expiry": "09/28",
                  "cvv": "123"
                }
                """.formatted(UUID.randomUUID());

        MvcResult result = mockMvc.perform(post("/api/acquirer/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("EN_ATTENTE"))
                .andReturn();

        UUID txId = UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString())
                .get("transactionId").asText());
        assertThat(paymentRepository.findById(txId).orElseThrow().getStatus())
                .isEqualTo(TransactionStatus.EN_ATTENTE);
    }

    @Test
    void pollsPendingTransactionUntilFinalDecisionAndStopsPolling() throws Exception {
        switchStub.stubFor(WireMock.post(urlEqualTo("/api/switch/authorizations"))
                .willReturn(aResponse().withStatus(200).withFixedDelay(1200)));

        String body = """
                {
                  "idempotencyKey": "idem-%s",
                  "merchantId": "11111111-1111-1111-1111-111111111111",
                  "amountMinor": 4500,
                  "currency": "MAD",
                  "pan": "4970101234561234",
                  "expiry": "09/28",
                  "cvv": "123"
                }
                """.formatted(UUID.randomUUID());

        MvcResult result = mockMvc.perform(post("/api/acquirer/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("EN_ATTENTE"))
                .andReturn();

        UUID txId = UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString())
                .get("transactionId").asText());

        // 1st poll: switch still returns EN_ATTENTE
        switchStub.stubFor(WireMock.get(urlEqualTo("/api/switch/authorizations/" + txId))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("""
                                {
                                  "transactionId": "%s",
                                  "status": "EN_ATTENTE",
                                  "respondedAt": "2026-12-18T19:00:01Z"
                                }
                                """.formatted(txId))));

        pendingPaymentPoller.pollPending();
        assertThat(paymentRepository.findById(txId).orElseThrow().getStatus())
                .isEqualTo(TransactionStatus.EN_ATTENTE);

        // 2nd poll: switch now returns final decision AUTORISEE
        switchStub.stubFor(WireMock.get(urlEqualTo("/api/switch/authorizations/" + txId))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("""
                                {
                                  "transactionId": "%s",
                                  "status": "AUTORISEE",
                                  "authorizationCode": "POLL77",
                                  "respondedAt": "2026-12-18T19:00:04Z"
                                }
                                """.formatted(txId))));

        pendingPaymentPoller.pollPending();
        assertThat(paymentRepository.findById(txId).orElseThrow().getStatus())
                .isEqualTo(TransactionStatus.AUTORISEE);

        // 3rd poll: must NOT call the switch again for this transaction
        pendingPaymentPoller.pollPending();
        switchStub.verify(2, getRequestedFor(urlEqualTo("/api/switch/authorizations/" + txId)));
    }

    @Test
    void getPaymentRefreshesPendingStatusFromSwitch() throws Exception {
        switchStub.stubFor(WireMock.post(urlEqualTo("/api/switch/authorizations"))
                .willReturn(aResponse().withStatus(200).withFixedDelay(1200)));

        String body = """
                {
                  "idempotencyKey": "idem-%s",
                  "merchantId": "11111111-1111-1111-1111-111111111111",
                  "amountMinor": 3200,
                  "currency": "MAD",
                  "pan": "4970101234561234",
                  "expiry": "09/28",
                  "cvv": "123"
                }
                """.formatted(UUID.randomUUID());

        MvcResult result = mockMvc.perform(post("/api/acquirer/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("EN_ATTENTE"))
                .andReturn();

        UUID txId = UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString())
                .get("transactionId").asText());

        switchStub.stubFor(WireMock.get(urlEqualTo("/api/switch/authorizations/" + txId))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("""
                                {
                                  "transactionId": "%s",
                                  "status": "REFUSEE",
                                  "refusalCode": "BANQUE_INDISPONIBLE",
                                  "respondedAt": "2026-12-18T19:00:05Z"
                                }
                                """.formatted(txId))));

        mockMvc.perform(get("/api/acquirer/payments/" + txId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REFUSEE"))
                .andExpect(jsonPath("$.refusalCode").value("BANQUE_INDISPONIBLE"));

        assertThat(paymentRepository.findById(txId).orElseThrow().getStatus())
                .isEqualTo(TransactionStatus.REFUSEE);
    }

    @Test
    void duplicateRequestWithSameIdempotencyKeyReturnsSameResponseWithoutRecallingSwitch() throws Exception {
        switchStub.stubFor(WireMock.post(urlEqualTo("/api/switch/authorizations"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withTransformers("response-template")
                        .withBody("""
                                {
                                  "transactionId": "{{jsonPath request.body '$.transactionId'}}",
                                  "status": "AUTORISEE",
                                  "authorizationCode": "AUTH93",
                                  "respondedAt": "2026-12-18T21:00:00Z"
                                }
                                """)));

        String idemKey = "idem-" + UUID.randomUUID();
        String body = """
                {
                  "idempotencyKey": "%s",
                  "merchantId": "11111111-1111-1111-1111-111111111111",
                  "amountMinor": 4500,
                  "currency": "MAD",
                  "pan": "4970101234561234",
                  "expiry": "09/28",
                  "cvv": "123"
                }
                """.formatted(idemKey);

        long countBefore = paymentRepository.count();

        MvcResult first = mockMvc.perform(post("/api/acquirer/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("AUTORISEE"))
                .andExpect(jsonPath("$.authorizationCode").value("AUTH93"))
                .andReturn();

        String txId = objectMapper.readTree(first.getResponse().getContentAsString())
                .get("transactionId").asText();

        mockMvc.perform(post("/api/acquirer/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.transactionId").value(txId))
                .andExpect(jsonPath("$.status").value("AUTORISEE"))
                .andExpect(jsonPath("$.authorizationCode").value("AUTH93"))
                .andExpect(jsonPath("$.amountMinor").value(4500));

        assertThat(paymentRepository.count()).isEqualTo(countBefore + 1);
        switchStub.verify(1, postRequestedFor(urlEqualTo("/api/switch/authorizations")));
    }

    @Test
    void duplicateRequestWithDifferentPayloadReturns409IdempotencyConflict() throws Exception {
        switchStub.stubFor(WireMock.post(urlEqualTo("/api/switch/authorizations"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withTransformers("response-template")
                        .withBody("""
                                {
                                  "transactionId": "{{jsonPath request.body '$.transactionId'}}",
                                  "status": "AUTORISEE",
                                  "authorizationCode": "AUTH94",
                                  "respondedAt": "2026-12-18T21:00:00Z"
                                }
                                """)));

        String idemKey = "idem-" + UUID.randomUUID();
        String firstBody = """
                {
                  "idempotencyKey": "%s",
                  "merchantId": "11111111-1111-1111-1111-111111111111",
                  "amountMinor": 4500,
                  "currency": "MAD",
                  "pan": "4970101234561234",
                  "expiry": "09/28",
                  "cvv": "123"
                }
                """.formatted(idemKey);

        mockMvc.perform(post("/api/acquirer/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(firstBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("AUTORISEE"));

        String conflictingBody = """
                {
                  "idempotencyKey": "%s",
                  "merchantId": "11111111-1111-1111-1111-111111111111",
                  "amountMinor": 9900,
                  "currency": "MAD",
                  "pan": "4970101234561234",
                  "expiry": "09/28",
                  "cvv": "123"
                }
                """.formatted(idemKey);

        mockMvc.perform(post("/api/acquirer/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(conflictingBody))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_CONFLICT"));

        switchStub.verify(1, postRequestedFor(urlEqualTo("/api/switch/authorizations")));
    }

    @Test
    void capturesAuthorizedPaymentPublishesOutboxAndCallsSwitchCapture() throws Exception {
        switchStub.stubFor(WireMock.post(urlEqualTo("/api/switch/authorizations"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withTransformers("response-template")
                        .withBody("""
                                {
                                  "transactionId": "{{jsonPath request.body '$.transactionId'}}",
                                  "status": "AUTORISEE",
                                  "authorizationCode": "AUTH113",
                                  "respondedAt": "2026-12-18T21:45:00Z"
                                }
                                """)));

        String body = """
                {
                  "idempotencyKey": "idem-%s",
                  "merchantId": "11111111-1111-1111-1111-111111111111",
                  "amountMinor": 6400,
                  "currency": "MAD",
                  "pan": "4970101234561234",
                  "expiry": "09/28",
                  "cvv": "123"
                }
                """.formatted(UUID.randomUUID());

        MvcResult created = mockMvc.perform(post("/api/acquirer/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("AUTORISEE"))
                .andReturn();

        UUID txId = UUID.fromString(objectMapper.readTree(created.getResponse().getContentAsString())
                .get("transactionId").asText());

        switchStub.stubFor(WireMock.post(urlEqualTo("/api/switch/authorizations/" + txId + "/capture"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("""
                                {
                                  "transactionId": "%s",
                                  "status": "CAPTUREE",
                                  "respondedAt": "2026-12-18T21:45:05Z"
                                }
                                """.formatted(txId))));

        mockMvc.perform(post("/api/acquirer/payments/" + txId + "/capture"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.transactionId").value(txId.toString()))
                .andExpect(jsonPath("$.status").value("CAPTUREE"))
                .andExpect(jsonPath("$.amountMinor").value(6400));

        Payment saved = paymentRepository.findById(txId).orElseThrow();
        assertThat(saved.getStatus()).isEqualTo(TransactionStatus.CAPTUREE);
        assertThat(saved.getCapturedAmountCents()).isEqualTo(6400L);

        assertThat(outboxRepository.findAll())
                .anySatisfy(e -> {
                    assertThat(e.getAggregateId()).isEqualTo(txId);
                    assertThat(e.getEventType()).isEqualTo("transaction.status.changed");
                    JsonNode payload = objectMapper.readTree(e.getPayload());
                    assertThat(payload.get("status").asText()).isEqualTo("CAPTUREE");
                    assertThat(payload.get("capturedAmountMinor").asLong()).isEqualTo(6400L);
                });

        // Idempotent second capture returns 200 CAPTUREE
        mockMvc.perform(post("/api/acquirer/payments/" + txId + "/capture"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CAPTUREE"));

        switchStub.verify(2, postRequestedFor(urlEqualTo("/api/switch/authorizations/" + txId + "/capture")));
    }

    @Test
    void captureRefusedWhenStatusIsNotAutorisee() throws Exception {
        switchStub.stubFor(WireMock.post(urlEqualTo("/api/switch/authorizations"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withTransformers("response-template")
                        .withBody("""
                                {
                                  "transactionId": "{{jsonPath request.body '$.transactionId'}}",
                                  "status": "REFUSEE",
                                  "refusalCode": "SOLDE_INSUFFISANT",
                                  "respondedAt": "2026-12-18T21:45:00Z"
                                }
                                """)));

        String body = """
                {
                  "idempotencyKey": "idem-%s",
                  "merchantId": "11111111-1111-1111-1111-111111111111",
                  "amountMinor": 1001,
                  "currency": "MAD",
                  "pan": "4970101234561234",
                  "expiry": "09/28",
                  "cvv": "123"
                }
                """.formatted(UUID.randomUUID());

        MvcResult created = mockMvc.perform(post("/api/acquirer/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("REFUSEE"))
                .andReturn();

        UUID txId = UUID.fromString(objectMapper.readTree(created.getResponse().getContentAsString())
                .get("transactionId").asText());

        mockMvc.perform(post("/api/acquirer/payments/" + txId + "/capture"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATUS_TRANSITION"));
    }

    private Merchant createMerchantWithOwner(UUID ownerUserId) {
        Merchant merchant = new Merchant();
        merchant.setName("Shop-" + ownerUserId.toString().substring(0, 8));
        merchant.setLegalId("RC-" + UUID.randomUUID().toString().substring(0, 8));
        merchant.setStatus(MerchantStatus.ACTIVE);
        merchant.setOwnerUserId(ownerUserId);
        return merchantRepository.saveAndFlush(merchant);
    }

    @Test
    void cancelsAuthorizedPaymentBeforeCapturePublishesOutboxAndCallsSwitchReversal() throws Exception {
        UUID ownerUserId = UUID.randomUUID();
        Merchant merchant = createMerchantWithOwner(ownerUserId);

        switchStub.stubFor(WireMock.post(urlEqualTo("/api/switch/authorizations"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withTransformers("response-template")
                        .withBody("""
                                {
                                  "transactionId": "{{jsonPath request.body '$.transactionId'}}",
                                  "status": "AUTORISEE",
                                  "authorizationCode": "AUTH108",
                                  "respondedAt": "2026-12-18T22:18:00Z"
                                }
                                """)));

        String body = """
                {
                  "idempotencyKey": "idem-%s",
                  "merchantId": "%s",
                  "amountMinor": 5200,
                  "currency": "MAD",
                  "pan": "4970101234561234",
                  "expiry": "09/28",
                  "cvv": "123"
                }
                """.formatted(UUID.randomUUID(), merchant.getId());

        MvcResult created = mockMvc.perform(post("/api/acquirer/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("AUTORISEE"))
                .andReturn();

        UUID txId = UUID.fromString(objectMapper.readTree(created.getResponse().getContentAsString())
                .get("transactionId").asText());

        switchStub.stubFor(WireMock.post(urlEqualTo("/api/switch/authorizations/" + txId + "/reversal"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("""
                                {
                                  "transactionId": "%s",
                                  "status": "ANNULEE",
                                  "respondedAt": "2026-12-18T22:18:05Z"
                                }
                                """.formatted(txId))));

        mockMvc.perform(post("/api/acquirer/payments/" + txId + "/cancel")
                        .header("X-User-Id", ownerUserId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.transactionId").value(txId.toString()))
                .andExpect(jsonPath("$.status").value("ANNULEE"))
                .andExpect(jsonPath("$.amountMinor").value(5200));

        Payment saved = paymentRepository.findById(txId).orElseThrow();
        assertThat(saved.getStatus()).isEqualTo(TransactionStatus.ANNULEE);

        assertThat(outboxRepository.findAll())
                .anySatisfy(e -> {
                    assertThat(e.getAggregateId()).isEqualTo(txId);
                    assertThat(e.getEventType()).isEqualTo("transaction.status.changed");
                    JsonNode payload = objectMapper.readTree(e.getPayload());
                    assertThat(payload.get("status").asText()).isEqualTo("ANNULEE");
                });

        // Idempotent second cancel returns 200 ANNULEE
        mockMvc.perform(post("/api/acquirer/payments/" + txId + "/cancel")
                        .header("X-User-Id", ownerUserId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ANNULEE"));

        switchStub.verify(2, postRequestedFor(urlEqualTo("/api/switch/authorizations/" + txId + "/reversal")));
    }

    @Test
    void cancelRefusedWhenPaymentAlreadyCaptured() throws Exception {
        UUID ownerUserId = UUID.randomUUID();
        Merchant merchant = createMerchantWithOwner(ownerUserId);

        switchStub.stubFor(WireMock.post(urlEqualTo("/api/switch/authorizations"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withTransformers("response-template")
                        .withBody("""
                                {
                                  "transactionId": "{{jsonPath request.body '$.transactionId'}}",
                                  "status": "AUTORISEE",
                                  "authorizationCode": "AUTH109",
                                  "respondedAt": "2026-12-18T22:18:00Z"
                                }
                                """)));

        String body = """
                {
                  "idempotencyKey": "idem-%s",
                  "merchantId": "%s",
                  "amountMinor": 7100,
                  "currency": "MAD",
                  "pan": "4970101234561234",
                  "expiry": "09/28",
                  "cvv": "123"
                }
                """.formatted(UUID.randomUUID(), merchant.getId());

        MvcResult created = mockMvc.perform(post("/api/acquirer/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("AUTORISEE"))
                .andReturn();

        UUID txId = UUID.fromString(objectMapper.readTree(created.getResponse().getContentAsString())
                .get("transactionId").asText());

        Payment payment = paymentRepository.findById(txId).orElseThrow();
        payment.applySwitchDecision(TransactionStatus.CAPTUREE, null, null, java.time.Instant.now());
        paymentRepository.saveAndFlush(payment);

        mockMvc.perform(post("/api/acquirer/payments/" + txId + "/cancel")
                        .header("X-User-Id", ownerUserId.toString()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATUS_TRANSITION"));
    }

    @Test
    void cancelReturns403WhenCallerIsNotMerchantOwner() throws Exception {
        UUID ownerUserId = UUID.randomUUID();
        Merchant merchant = createMerchantWithOwner(ownerUserId);

        switchStub.stubFor(WireMock.post(urlEqualTo("/api/switch/authorizations"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withTransformers("response-template")
                        .withBody("""
                                {
                                  "transactionId": "{{jsonPath request.body '$.transactionId'}}",
                                  "status": "AUTORISEE",
                                  "authorizationCode": "AUTH403",
                                  "respondedAt": "2026-12-20T21:00:00Z"
                                }
                                """)));

        String body = """
                {
                  "idempotencyKey": "idem-%s",
                  "merchantId": "%s",
                  "amountMinor": 3300,
                  "currency": "MAD",
                  "pan": "4970101234561234",
                  "expiry": "09/28",
                  "cvv": "123"
                }
                """.formatted(UUID.randomUUID(), merchant.getId());

        MvcResult created = mockMvc.perform(post("/api/acquirer/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn();

        UUID txId = UUID.fromString(objectMapper.readTree(created.getResponse().getContentAsString())
                .get("transactionId").asText());

        // Another user (not the merchant owner) -> 403 FORBIDDEN
        mockMvc.perform(post("/api/acquirer/payments/" + txId + "/cancel")
                        .header("X-User-Id", UUID.randomUUID().toString()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        // Missing X-User-Id -> 401 UNAUTHENTICATED
        mockMvc.perform(post("/api/acquirer/payments/" + txId + "/cancel"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));

        assertThat(paymentRepository.findById(txId).orElseThrow().getStatus())
                .isEqualTo(TransactionStatus.AUTORISEE);
    }
}
