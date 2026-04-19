package com.marketplace.catalog.runtime;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.marketplace.catalog.domain.MatchAdjudication;
import com.marketplace.catalog.domain.MatchAdjudicationOutcome;
import com.marketplace.catalog.domain.MatchAdjudicator;
import com.marketplace.catalog.domain.MatchReason;
import com.marketplace.catalog.domain.MatcherSettings;
import com.marketplace.catalog.domain.NoopMatchAdjudicator;
import com.marketplace.catalog.model.CatalogProduct;
import com.marketplace.catalog.model.IncomingProduct;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RuntimeMatchAdjudicatorFactoryTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void keepsDeterministicFallbackWhenLlmIsDisabled() {
        MatchAdjudicator adjudicator = RuntimeMatchAdjudicatorFactory.create(
                MatcherSettings.defaults(),
                new RuntimeMatchAdjudicatorConfiguration("http://localhost:8080/adjudications", "", Duration.ofSeconds(2)),
                HttpClient.newHttpClient(),
                objectMapper
        );

        assertInstanceOf(NoopMatchAdjudicator.class, adjudicator);
    }

    @Test
    void keepsDeterministicFallbackWhenNoRuntimeEndpointIsConfigured() {
        MatchAdjudicator adjudicator = RuntimeMatchAdjudicatorFactory.create(
                new MatcherSettings(0.84, 0.08, 0.58, true, 3, 0.72),
                new RuntimeMatchAdjudicatorConfiguration("", "", Duration.ofSeconds(2)),
                HttpClient.newHttpClient(),
                objectMapper
        );

        assertInstanceOf(NoopMatchAdjudicator.class, adjudicator);
    }

    @Test
    void usesConfiguredHttpAdjudicatorWhenEndpointIsPresent() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/adjudications", this::writeSuccessfulResponse);
        server.start();

        try {
            String endpoint = "http://localhost:" + server.getAddress().getPort() + "/adjudications";
            MatchAdjudicator adjudicator = RuntimeMatchAdjudicatorFactory.create(
                    new MatcherSettings(0.84, 0.08, 0.58, true, 3, 0.72),
                    new RuntimeMatchAdjudicatorConfiguration(endpoint, "", Duration.ofSeconds(2)),
                    HttpClient.newHttpClient(),
                    objectMapper
            );

            Optional<MatchAdjudication> decision = adjudicator.adjudicate(new com.marketplace.catalog.domain.MatchAdjudicationRequest(
                    new IncomingProduct("incoming-1", "MegaStore", "Galaxy S23 Ultra", "Samsung", "Electronics"),
                    List.of(new com.marketplace.catalog.domain.MatchAdjudicationCandidate(
                            new CatalogProduct(10L, "Samsung Galaxy S23", "Samsung", "Electronics"),
                            0.79,
                            List.of(MatchReason.SHARED_MODEL_IDENTIFIER),
                            List.of()
                    )),
                    0.79
            ));

            assertTrue(decision.isPresent());
            assertEquals(MatchAdjudicationOutcome.MATCH_EXISTING, decision.get().outcome());
            assertEquals(10L, decision.get().matchedProductId());
            assertEquals(0.91, decision.get().confidence());
            assertTrue(decision.get().reasons().contains(MatchReason.LLM_ADJUDICATION_MATCH));
        } finally {
            server.stop(0);
        }
    }

    private void writeSuccessfulResponse(HttpExchange exchange) throws IOException {
        byte[] response = objectMapper.writeValueAsBytes(new MatchAdjudication(
                MatchAdjudicationOutcome.MATCH_EXISTING,
                10L,
                0.91,
                "Candidate 10 stays ahead after the advisory check.",
                List.of(MatchReason.LLM_ADJUDICATION_MATCH)
        ));

        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(200, response.length);
        try (OutputStream outputStream = exchange.getResponseBody()) {
            outputStream.write(response);
        } finally {
            exchange.close();
        }
    }
}
