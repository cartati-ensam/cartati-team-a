package com.cartati.acquirer.payment.web;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cartati.acquirer.payment.exception.PaymentExceptionHandler;
import com.cartati.acquirer.payment.service.SimulatedTerminalService;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class SimulatedTerminalControllerTest {

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(Instant.parse("2026-06-01T10:00:00Z"), ZoneOffset.UTC);
        SimulatedTerminalService service = new SimulatedTerminalService(clock);
        mockMvc = MockMvcBuilders.standaloneSetup(new SimulatedTerminalController(service))
                .setControllerAdvice(new PaymentExceptionHandler())
                .build();
    }

    @Test
    void submit_validRequest_returnsMaskedPan() throws Exception {
        mockMvc.perform(post("/api/terminal/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "pan": "4111111111111111",
                                  "expiry": "12/28",
                                  "cvv": "123",
                                  "amountMinor": 1250,
                                  "currency": "MAD",
                                  "merchantId": "MERCHANT-001"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.maskedPan").value("411111******1111"))
                .andExpect(jsonPath("$.status").value("RECEIVED"))
                .andExpect(jsonPath("$.amountMinor").value(1250))
                .andExpect(jsonPath("$.currency").value("MAD"))
                .andExpect(jsonPath("$.transactionId").isNotEmpty())
                .andExpect(jsonPath("$.maskedPan", not(containsString("4111111111111111"))));
    }

    @Test
    void submit_teamCVirtualCardValidity_isAccepted() throws Exception {
        mockMvc.perform(post("/api/terminal/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "pan": "4111111111111111",
                                  "expiry": "30/06 03:45",
                                  "cvv": "123",
                                  "amountMinor": 1250,
                                  "currency": "MAD"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("RECEIVED"));
    }

    @Test
    void submit_impossibleTeamCDate_returns400() throws Exception {
        mockMvc.perform(post("/api/terminal/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "pan": "4111111111111111",
                                  "expiry": "31/06 03:45",
                                  "cvv": "123",
                                  "amountMinor": 1250,
                                  "currency": "MAD"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.detail").value("Expiry is not a valid date"));
    }

    @Test
    void submit_invalidPanFormat_returns400() throws Exception {
        mockMvc.perform(post("/api/terminal/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "pan": "12",
                                  "expiry": "12/28",
                                  "cvv": "123",
                                  "amountMinor": 1250,
                                  "currency": "MAD"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    void submit_invalidCvv_returns400WithoutLeakingValue() throws Exception {
        mockMvc.perform(post("/api/terminal/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "pan": "4111111111111111",
                                  "expiry": "12/28",
                                  "cvv": "12",
                                  "amountMinor": 1250,
                                  "currency": "MAD"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.detail", not(containsString("\"12\""))));
    }
}
