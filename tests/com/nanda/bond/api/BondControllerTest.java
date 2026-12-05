package com.nanda.bond.api;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.closeTo;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(BondController.class)
class BondControllerTest {

    @Autowired
    private MockMvc mvc;

    private static final String BOND = """
            {"issue":"2024-01-15","maturity":"2029-01-15","couponRate":0.06,
             "frequency":"SEMI_ANNUAL","dayCount":"THIRTY_360_BOND_BASIS"}""";

    private static String priceBody(String yield) {
        return "{\"bond\":" + BOND + ",\"settlement\":\"2024-01-15\",\"yield\":" + yield + "}";
    }

    @Test
    void priceEndpoint() throws Exception {
        mvc.perform(post("/api/v1/price").contentType(MediaType.APPLICATION_JSON).content(priceBody("0.05")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dirtyPrice", closeTo(104.37603197, 1e-7)))
                .andExpect(jsonPath("$.cleanPrice", closeTo(104.37603197, 1e-7)));
    }

    @Test
    void yieldEndpoint() throws Exception {
        String body = "{\"bond\":" + BOND + ",\"settlement\":\"2024-01-15\",\"cleanPrice\":104.37603197}";
        mvc.perform(post("/api/v1/yield").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.yield", closeTo(0.05, 1e-9)));
    }

    @Test
    void riskEndpoint() throws Exception {
        mvc.perform(post("/api/v1/risk").contentType(MediaType.APPLICATION_JSON).content(priceBody("0.05")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.macaulayDuration", closeTo(4.40840759, 1e-7)));
    }

    @Test
    void scheduleEndpoint() throws Exception {
        mvc.perform(post("/api/v1/schedule").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bond\":" + BOND + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(10)))
                .andExpect(jsonPath("$[0].accrualStart").value("2024-01-15"))
                .andExpect(jsonPath("$[9].accrualEnd").value("2029-01-15"));
    }

    @Test
    void invalidYieldGives400WithJsonError() throws Exception {
        mvc.perform(post("/api/v1/price").contentType(MediaType.APPLICATION_JSON).content(priceBody("-5")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("invalid_request"));
    }

    @Test
    void missingFieldGives400NamingTheField() throws Exception {
        String noRate = "{\"bond\":{\"issue\":\"2024-01-15\",\"maturity\":\"2029-01-15\","
                + "\"frequency\":\"ANNUAL\",\"dayCount\":\"ACT_365F\"},"
                + "\"settlement\":\"2024-01-15\",\"yield\":0.05}";
        mvc.perform(post("/api/v1/price").contentType(MediaType.APPLICATION_JSON).content(noRate))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("couponRate")));
    }

    @Test
    void malformedJsonGives400() throws Exception {
        mvc.perform(post("/api/v1/price").contentType(MediaType.APPLICATION_JSON).content("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("malformed_request"));
    }

    @Test
    void unknownEnumValueGives400() throws Exception {
        String weekly = "{\"bond\":{\"issue\":\"2024-01-15\",\"maturity\":\"2029-01-15\",\"couponRate\":0.06,"
                + "\"frequency\":\"WEEKLY\",\"dayCount\":\"ACT_365F\"},"
                + "\"settlement\":\"2024-01-15\",\"yield\":0.05}";
        mvc.perform(post("/api/v1/price").contentType(MediaType.APPLICATION_JSON).content(weekly))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("malformed_request"));
    }

    @Test
    void wrongHttpMethodStays405_notTurnedInto500() throws Exception {
        mvc.perform(get("/api/v1/price")).andExpect(status().isMethodNotAllowed());
    }

    @Test
    void batchEndpointKeepsOrderAndReportsPerItemErrors() throws Exception {
        String body = "{\"requests\":[" + priceBody("0.05") + "," + priceBody("-5") + "]}";
        mvc.perform(post("/api/v1/batch/price").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].ok").value(true))
                .andExpect(jsonPath("$[1].ok").value(false))
                .andExpect(jsonPath("$[1].error", notNullValue()));
    }
}