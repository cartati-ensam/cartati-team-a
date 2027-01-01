package com.cartati.acquirer.merchant;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cartati.acquirer.merchant.config.MerchantMessagingConfig;
import com.cartati.acquirer.merchant.dto.TransactionStatusChangedEvent;
import com.cartati.acquirer.merchant.repository.MerchantRefundRepository;
import com.cartati.acquirer.merchant.repository.MerchantTransactionRepository;
import com.cartati.common.status.TransactionStatus;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.WireMock;
import com.github.tomakehurst.wiremock.http.Fault;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.RabbitMQContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.awaitility.Awaitility.await;

@SpringBootTest(properties = {
        "eureka.client.enabled=false",
        "management.tracing.enabled=false",
        "acquirer.outbox.enabled=false",
        "acquirer.polling.enabled=false",
        "acquirer.merchant.listener.auto-startup=true"
})
@AutoConfigureMockMvc
@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class MerchantRefundIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Container
    @ServiceConnection
    static RabbitMQContainer rabbitmq = new RabbitMQContainer("rabbitmq:3.13-management-alpine");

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
        registry.add("switch.timeout-ms", () -> "5000");
    }

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired RabbitAdmin rabbitAdmin;
    @Autowired RabbitTemplate rabbitTemplate;
    @Autowired TopicExchange paymentsExchange;
    @Autowired Queue merchantTransactionStatusQueue;
    @Autowired MerchantRefundRepository refundRepository;
    @Autowired MerchantTransactionRepository transactionRepository;

    @BeforeEach
    void setup() {
        switchStub.resetAll();
        rabbitAdmin.declareExchange(paymentsExchange);
        rabbitAdmin.declareQueue(merchantTransactionStatusQueue);
        rabbitAdmin.declareBinding(BindingBuilder.bind(merchantTransactionStatusQueue)
                .to(paymentsExchange)
                .with(MerchantMessagingConfig.ROUTING_KEY));
    }

    @Test
    void totalAndPartialRefundsAreAcceptedAndSumCannotExceedCaptured() throws Exception {
        UUID owner = UUID.randomUUID();
        UUID merchantId = createMerchant(owner, "RC-REF-" + owner);
        UUID txId = UUID.randomUUID();
        projectCapturedTransaction(txId, merchantId, 10000L);

        UUID refund1 = UUID.randomUUID();
        stubRefund(refund1, txId, "REMBOURSEE", null);

        mockMvc.perform(post("/api/merchants/transactions/{txId}/refund", txId)
                        .header("X-User-Id", owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"refundId":"%s","transactionId":"%s","amountMinor":4000,"currency":"MAD","reason":"partial"}
                                """.formatted(refund1, txId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.refundId").value(refund1.toString()))
                .andExpect(jsonPath("$.status").value("REMBOURSEE"))
                .andExpect(jsonPath("$.amountMinor").value(4000))
                .andExpect(jsonPath("$.capturedMinor").value(10000))
                .andExpect(jsonPath("$.refundedMinor").value(4000));

        UUID refund2 = UUID.randomUUID();
        stubRefund(refund2, txId, "REMBOURSEE", null);

        mockMvc.perform(post("/api/merchants/transactions/{txId}/refund", txId)
                        .header("X-User-Id", owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"refundId":"%s","transactionId":"%s","amountMinor":6000,"currency":"MAD"}
                                """.formatted(refund2, txId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REMBOURSEE"))
                .andExpect(jsonPath("$.refundedMinor").value(10000));

        UUID refund3 = UUID.randomUUID();
        mockMvc.perform(post("/api/merchants/transactions/{txId}/refund", txId)
                        .header("X-User-Id", owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"refundId":"%s","transactionId":"%s","amountMinor":1,"currency":"MAD"}
                                """.formatted(refund3, txId)))
                .andExpect(status().isConflict());

        switchStub.verify(1, postRequestedFor(urlEqualTo("/api/switch/refunds"))
                .withRequestBody(matchingJsonPath("$.refundId", equalTo(refund1.toString()))));
        switchStub.verify(1, postRequestedFor(urlEqualTo("/api/switch/refunds"))
                .withRequestBody(matchingJsonPath("$.refundId", equalTo(refund2.toString()))));
        switchStub.verify(0, postRequestedFor(urlEqualTo("/api/switch/refunds"))
                .withRequestBody(matchingJsonPath("$.refundId", equalTo(refund3.toString()))));
        assertThat(refundRepository.findAll().stream().filter(r -> r.getTransactionId().equals(txId)).count()).isEqualTo(2);
    }

    @Test
    void refundIsIdempotentOnRefundIdAndRejectsDifferentPayload() throws Exception {
        UUID owner = UUID.randomUUID();
        UUID merchantId = createMerchant(owner, "RC-IDEMP-" + owner);
        UUID txId = UUID.randomUUID();
        projectCapturedTransaction(txId, merchantId, 5000L);

        UUID refundId = UUID.randomUUID();
        stubRefund(refundId, txId, "REMBOURSEE", null);
        String body = """
                {"refundId":"%s","transactionId":"%s","amountMinor":2000,"currency":"MAD"}
                """.formatted(refundId, txId);

        mockMvc.perform(post("/api/merchants/transactions/{txId}/refund", txId)
                        .header("X-User-Id", owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REMBOURSEE"));

        mockMvc.perform(post("/api/merchants/transactions/{txId}/refund", txId)
                        .header("X-User-Id", owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REMBOURSEE"))
                .andExpect(jsonPath("$.refundedMinor").value(2000));

        mockMvc.perform(post("/api/merchants/transactions/{txId}/refund", txId)
                        .header("X-User-Id", owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"refundId":"%s","transactionId":"%s","amountMinor":3000,"currency":"MAD"}
                                """.formatted(refundId, txId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_CONFLICT"));

        switchStub.verify(1, postRequestedFor(urlEqualTo("/api/switch/refunds"))
                .withRequestBody(matchingJsonPath("$.refundId", equalTo(refundId.toString()))));
    }

    @Test
    void refundRequiresCapturedTransactionAndOwner() throws Exception {
        UUID owner = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        UUID merchantId = createMerchant(owner, "RC-OWN-" + owner);
        createMerchant(other, "RC-OTH-" + other);
        UUID txId = UUID.randomUUID();

        publishEvent(txId, merchantId, 0, null, TransactionStatus.EN_ATTENTE, 5000L, 0L);
        publishEvent(txId, merchantId, 1, TransactionStatus.EN_ATTENTE, TransactionStatus.AUTORISEE, 5000L, 0L);
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(transactionRepository.findById(txId)).isPresent().get()
                        .extracting("status").isEqualTo(TransactionStatus.AUTORISEE));

        UUID refundId = UUID.randomUUID();
        mockMvc.perform(post("/api/merchants/transactions/{txId}/refund", txId)
                        .header("X-User-Id", owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"refundId":"%s","transactionId":"%s","amountMinor":1000,"currency":"MAD"}
                                """.formatted(refundId, txId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATUS_TRANSITION"));

        // capture it then check ownership
        publishEvent(txId, merchantId, 2, TransactionStatus.AUTORISEE, TransactionStatus.CAPTUREE, 5000L, 5000L);
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(transactionRepository.findById(txId)).isPresent().get()
                        .extracting("status").isEqualTo(TransactionStatus.CAPTUREE));

        mockMvc.perform(post("/api/merchants/transactions/{txId}/refund", txId)
                        .header("X-User-Id", other)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"refundId":"%s","transactionId":"%s","amountMinor":1000,"currency":"MAD"}
                                """.formatted(refundId, txId)))
                .andExpect(status().isForbidden());

        switchStub.verify(0, postRequestedFor(urlEqualTo("/api/switch/refunds")));
    }

    /** CFL-170: the bank may have credited before the timeout, so only the same refundId can be sent again. */
    @Test
    void refundStaysPendingAfterATimeoutAndOnlyTheSameRefundIdCanBeRetried() throws Exception {
        UUID owner = UUID.randomUUID();
        UUID merchantId = createMerchant(owner, "RC-TIMEOUT-" + owner);
        UUID txId = UUID.randomUUID();
        projectCapturedTransaction(txId, merchantId, 10000L);
        UUID refundId = UUID.randomUUID();
        UUID otherRefundId = UUID.randomUUID();

        switchStub.stubFor(WireMock.post(urlEqualTo("/api/switch/refunds"))
                .willReturn(aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER)));
        sendRefund(owner, txId, refundId, 3000L)
                .andExpect(status().isGatewayTimeout())
                .andExpect(jsonPath("$.code").value("UPSTREAM_TIMEOUT"));
        assertThat(refundRepository.findById(refundId)).get().extracting("status").isEqualTo("PENDING");

        // the merchant web reads it to send the same refund again
        mockMvc.perform(get("/api/merchants/{m}/transactions/{t}", merchantId, txId).header("X-User-Id", owner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pendingRefund.refundId").value(refundId.toString()))
                .andExpect(jsonPath("$.pendingRefund.amountMinor").value(3000));

        switchStub.resetAll();
        stubRefund(refundId, txId, "REMBOURSEE", null);
        sendRefund(owner, txId, otherRefundId, 3000L)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REFUND_PENDING"));
        switchStub.verify(0, postRequestedFor(urlEqualTo("/api/switch/refunds")));

        sendRefund(owner, txId, refundId, 3000L)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REMBOURSEE"))
                .andExpect(jsonPath("$.refundedMinor").value(3000));
        mockMvc.perform(get("/api/merchants/{m}/transactions/{t}", merchantId, txId).header("X-User-Id", owner))
                .andExpect(jsonPath("$.pendingRefund").doesNotExist());
    }

    @Test
    void refundStaysPendingWhenTheBankDoesNotConfirm() throws Exception {
        UUID owner = UUID.randomUUID();
        UUID merchantId = createMerchant(owner, "RC-BANK-" + owner);
        UUID txId = UUID.randomUUID();
        projectCapturedTransaction(txId, merchantId, 10000L);
        UUID refundId = UUID.randomUUID();
        stubRefund(refundId, txId, "REFUSEE", "BANQUE_INDISPONIBLE");

        sendRefund(owner, txId, refundId, 3000L).andExpect(status().isGatewayTimeout());

        assertThat(refundRepository.findById(refundId)).get().extracting("status").isEqualTo("PENDING");
    }

    @Test
    void aCertainRefusalDoesNotBlockTheNextRefund() throws Exception {
        UUID owner = UUID.randomUUID();
        UUID merchantId = createMerchant(owner, "RC-REFUSED-" + owner);
        UUID txId = UUID.randomUUID();
        projectCapturedTransaction(txId, merchantId, 10000L);
        UUID refused = UUID.randomUUID();
        switchStub.stubFor(WireMock.post(urlEqualTo("/api/switch/refunds"))
                .willReturn(aResponse().withStatus(409)));

        sendRefund(owner, txId, refused, 3000L)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REFUND_CONFLICT"));
        assertThat(refundRepository.findById(refused)).isEmpty();

        switchStub.resetAll();
        UUID next = UUID.randomUUID();
        stubRefund(next, txId, "REMBOURSEE", null);
        sendRefund(owner, txId, next, 3000L).andExpect(status().isOk());
    }

    @Test
    void aPartialRefundKeepsThePaymentCaptured() throws Exception {
        UUID owner = UUID.randomUUID();
        UUID merchantId = createMerchant(owner, "RC-PART-" + owner);
        UUID txId = UUID.randomUUID();
        projectCapturedTransaction(txId, merchantId, 1250L);

        refundOk(owner, txId, UUID.randomUUID(), 500L);

        expectStatusInDetailAndList(owner, merchantId, txId, "CAPTUREE");
        readDetail(owner, merchantId, txId)
                .andExpect(jsonPath("$.authorizationCode").value("FQ02W6"))
                .andExpect(jsonPath("$.timeline[3].status").value("CAPTUREE"))
                .andExpect(jsonPath("$.timeline[3].detail").value(startsWith("Remboursement partiel RF-")));
    }

    @Test
    void partialRefundsThatReachTheTotalMakeThePaymentRefunded() throws Exception {
        UUID owner = UUID.randomUUID();
        UUID merchantId = createMerchant(owner, "RC-TWO-" + owner);
        UUID txId = UUID.randomUUID();
        projectCapturedTransaction(txId, merchantId, 1250L);

        refundOk(owner, txId, UUID.randomUUID(), 500L);
        refundOk(owner, txId, UUID.randomUUID(), 750L);

        expectStatusInDetailAndList(owner, merchantId, txId, "REMBOURSEE");
        readDetail(owner, merchantId, txId)
                .andExpect(jsonPath("$.authorizationCode").value("FQ02W6"))
                .andExpect(jsonPath("$.refundedMinor").value(1250))
                .andExpect(jsonPath("$.timeline[3].status").value("CAPTUREE"))
                .andExpect(jsonPath("$.timeline[4].status").value("REMBOURSEE"))
                .andExpect(jsonPath("$.timeline[4].detail").value(startsWith("Remboursement total RF-")));
    }

    @Test
    void aFullRefundInOneGoMakesThePaymentRefunded() throws Exception {
        UUID owner = UUID.randomUUID();
        UUID merchantId = createMerchant(owner, "RC-FULL-" + owner);
        UUID txId = UUID.randomUUID();
        projectCapturedTransaction(txId, merchantId, 1250L);

        refundOk(owner, txId, UUID.randomUUID(), 1250L);

        expectStatusInDetailAndList(owner, merchantId, txId, "REMBOURSEE");
    }

    @Test
    void aRefundAboveTheRestIsRefusedAndChangesNothing() throws Exception {
        UUID owner = UUID.randomUUID();
        UUID merchantId = createMerchant(owner, "RC-ABOVE-" + owner);
        UUID txId = UUID.randomUUID();
        projectCapturedTransaction(txId, merchantId, 1250L);
        refundOk(owner, txId, UUID.randomUUID(), 500L);
        UUID tooMuch = UUID.randomUUID();

        sendRefund(owner, txId, tooMuch, 751L)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REFUND_AMOUNT_EXCEEDS_CAPTURED"));

        assertThat(refundRepository.findById(tooMuch)).isEmpty();
        switchStub.verify(1, postRequestedFor(urlEqualTo("/api/switch/refunds")));
        expectStatusInDetailAndList(owner, merchantId, txId, "CAPTUREE");
        readDetail(owner, merchantId, txId).andExpect(jsonPath("$.refundedMinor").value(500));
    }

    /** The payment is already REMBOURSEE when the second click arrives: same answer, one refund. */
    @Test
    void aDoubleClickOnTheLastRefundGivesTheSameAnswerAndOneRefund() throws Exception {
        UUID owner = UUID.randomUUID();
        UUID merchantId = createMerchant(owner, "RC-DOUBLE-" + owner);
        UUID txId = UUID.randomUUID();
        projectCapturedTransaction(txId, merchantId, 1250L);
        UUID refundId = UUID.randomUUID();
        stubRefund(refundId, txId, "REMBOURSEE", null);

        Callable<Integer> click = () -> sendRefund(owner, txId, refundId, 1250L)
                .andReturn().getResponse().getStatus();
        try (ExecutorService clicks = Executors.newFixedThreadPool(2)) {
            for (Future<Integer> answer : clicks.invokeAll(List.of(click, click))) {
                assertThat(answer.get()).isEqualTo(200);
            }
        }
        sendRefund(owner, txId, refundId, 1250L)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.refundedMinor").value(1250));

        switchStub.verify(1, postRequestedFor(urlEqualTo("/api/switch/refunds")));
        expectStatusInDetailAndList(owner, merchantId, txId, "REMBOURSEE");
    }

    @Test
    void theAuthorizationCodeIsStillThereAfterTheCapture() throws Exception {
        UUID owner = UUID.randomUUID();
        UUID merchantId = createMerchant(owner, "RC-CODE-" + owner);
        UUID txId = UUID.randomUUID();
        projectCapturedTransaction(txId, merchantId, 1250L);

        readDetail(owner, merchantId, txId)
                .andExpect(jsonPath("$.status").value("CAPTUREE"))
                .andExpect(jsonPath("$.authorizationCode").value("FQ02W6"));
    }

    private void refundOk(UUID owner, UUID txId, UUID refundId, long amountMinor) throws Exception {
        stubRefund(refundId, txId, "REMBOURSEE", null);
        sendRefund(owner, txId, refundId, amountMinor).andExpect(status().isOk());
    }

    private ResultActions readDetail(UUID owner, UUID merchantId, UUID txId) throws Exception {
        return mockMvc.perform(get("/api/merchants/{m}/transactions/{t}", merchantId, txId).header("X-User-Id", owner))
                .andExpect(status().isOk());
    }

    private void expectStatusInDetailAndList(UUID owner, UUID merchantId, UUID txId, String expected) throws Exception {
        readDetail(owner, merchantId, txId).andExpect(jsonPath("$.status").value(expected));
        mockMvc.perform(get("/api/merchants/{m}/transactions", merchantId)
                        .header("X-User-Id", owner).param("status", expected))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].transactionId").value(txId.toString()))
                .andExpect(jsonPath("$.content[0].status").value(expected));
    }

    private ResultActions sendRefund(UUID owner, UUID txId, UUID refundId, long amountMinor) throws Exception {
        return mockMvc.perform(post("/api/merchants/transactions/{txId}/refund", txId)
                .header("X-User-Id", owner)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"refundId":"%s","transactionId":"%s","amountMinor":%d,"currency":"MAD"}
                        """.formatted(refundId, txId, amountMinor)));
    }

    private void projectCapturedTransaction(UUID txId, UUID merchantId, long amountMinor) {
        publishEvent(txId, merchantId, 0, null, TransactionStatus.EN_ATTENTE, amountMinor, 0L);
        publishEvent(txId, merchantId, 1, TransactionStatus.EN_ATTENTE, TransactionStatus.AUTORISEE, amountMinor, 0L);
        publishEvent(txId, merchantId, 2, TransactionStatus.AUTORISEE, TransactionStatus.CAPTUREE, amountMinor, amountMinor);
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(transactionRepository.findById(txId))
                        .isPresent()
                        .get()
                        .extracting("status")
                        .isEqualTo(TransactionStatus.CAPTUREE));
    }

    private void publishEvent(UUID txId, UUID merchantId, long sequence,
                              TransactionStatus previous, TransactionStatus status,
                              long amountMinor, long capturedMinor) {
        rabbitTemplate.convertAndSend("payments", MerchantMessagingConfig.ROUTING_KEY,
                new TransactionStatusChangedEvent(
                        UUID.randomUUID(), MerchantMessagingConfig.ROUTING_KEY, "1.0", Instant.now(),
                        txId, sequence, merchantId.toString(), "ECOMMERCE", previous, status,
                        null, status == TransactionStatus.AUTORISEE ? "FQ02W6" : null,
                        amountMinor, capturedMinor, "MAD", "497010******1234"));
    }

    private void stubRefund(UUID refundId, UUID txId, String status, String refusalCode) {
        String refusal = refusalCode == null ? "null" : "\"" + refusalCode + "\"";
        switchStub.stubFor(WireMock.post(urlEqualTo("/api/switch/refunds"))
                .withRequestBody(matchingJsonPath("$.refundId", equalTo(refundId.toString())))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("""
                                {
                                  "refundId":"%s",
                                  "transactionId":"%s",
                                  "status":"%s",
                                  "refusalCode":%s,
                                  "respondedAt":"%s"
                                }
                                """.formatted(refundId, txId, status, refusal, Instant.now()))));
    }

    private UUID createMerchant(UUID ownerUserId, String legalId) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/merchants")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Cafe Test","legalId":"%s","status":"ACTIVE","ownerUserId":"%s"}
                                """.formatted(legalId, ownerUserId)))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        return UUID.fromString(body.get("id").asText());
    }
}
