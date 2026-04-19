package com.marketplace.catalog.runtime;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.marketplace.catalog.domain.MatchAdjudication;
import com.marketplace.catalog.domain.MatchAdjudicationRequest;
import com.marketplace.catalog.domain.MatchAdjudicator;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Optional;

final class HttpMatchAdjudicator implements MatchAdjudicator {

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final RuntimeMatchAdjudicatorConfiguration configuration;

    HttpMatchAdjudicator(
            HttpClient httpClient,
            ObjectMapper objectMapper,
            RuntimeMatchAdjudicatorConfiguration configuration
    ) {
        this.httpClient = httpClient;
        this.objectMapper = objectMapper;
        this.configuration = configuration;
    }

    @Override
    public Optional<MatchAdjudication> adjudicate(MatchAdjudicationRequest request) {
        try {
            HttpRequest.Builder requestBuilder = HttpRequest.newBuilder()
                    .uri(URI.create(configuration.endpoint()))
                    .timeout(configuration.timeout())
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(request)));

            if (!configuration.apiKey().isBlank()) {
                requestBuilder.header("Authorization", "Bearer " + configuration.apiKey());
            }

            HttpResponse<String> response = httpClient.send(
                    requestBuilder.build(),
                    HttpResponse.BodyHandlers.ofString()
            );

            if (response.statusCode() < 200 || response.statusCode() >= 300 || response.body().isBlank()) {
                return Optional.empty();
            }

            return Optional.of(objectMapper.readValue(response.body(), MatchAdjudication.class));
        } catch (InterruptedException interruptedException) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        } catch (Exception exception) {
            return Optional.empty();
        }
    }
}
