package com.prog2.catalog.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.prog2.catalog.infrastructure.client.HttpTransport;
import com.prog2.catalog.infrastructure.config.IntegrationProperties;
import com.prog2.catalog.integration.application.usecases.GetTechnicalTokenUseCaseImpl;
import com.prog2.catalog.integration.application.usecases.InvalidateTechnicalAccessUseCaseImpl;
import com.prog2.catalog.integration.domain.exception.IntegrationUnavailableException;
import com.prog2.catalog.integration.infrastructure.client.adapter.WebClientCentralIntegrationAdapter;
import com.prog2.catalog.integration.infrastructure.persistence.adapter.InMemoryIntegrationSessionAdapter;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import com.prog2.catalog.integration.infrastructure.client.mapper.TechnicalAccessMapper;

/** Sesión técnica contra un servidor ficticio. */
@Timeout(20)
class TechnicalAccessTests {
    private static final Instant NOW = Instant.parse("2026-11-02T11:00:00Z");
    private static final String TOKEN = TechnicalIntegrationTestServer.TOKEN;
    private TechnicalIntegrationTestServer central;
    private final InMemoryIntegrationSessionAdapter sessions = new InMemoryIntegrationSessionAdapter();

    @BeforeEach
    void start() throws IOException {
        central = new TechnicalIntegrationTestServer();
    }

    @AfterEach
    void stop() {
        central.close();
    }

    private GetTechnicalTokenUseCaseImpl tokens(Instant now) {
        var properties = new IntegrationProperties(
                central.baseUrl(), "test-user", TechnicalIntegrationTestServer.PASSWORD, "test-group");
        var gateway = new WebClientCentralIntegrationAdapter(
                HttpTransport.client(central.baseUrl(), Duration.ofMillis(500)), properties, new TechnicalAccessMapper());
        return new GetTechnicalTokenUseCaseImpl(sessions, gateway, Clock.fixed(now, ZoneOffset.UTC));
    }

    private void login(String token) {
        central.respond(200, TechnicalIntegrationTestServer.login(token, "PROVISIONED"));
    }

    private void fails(String reason) {
        var tokens = tokens(NOW);
        assertThatThrownBy(tokens::getToken).isInstanceOf(IntegrationUnavailableException.class)
                .hasMessage(reason).hasNoCause();
        assertThat(sessions.find()).isEmpty();
    }

    @Test
    void logsInOnceAndReusesTheSession() {
        login(TOKEN);
        var tokens = tokens(NOW);
        assertThat(IntStream.range(0, 8).parallel().mapToObj(_ -> tokens.getToken())).containsOnly(TOKEN);
        assertThat(central.requests()).hasSize(1);
        var request = central.requests().getFirst();
        assertThat(request.path()).isEqualTo("/api/authenticate");
        assertThat(request.body()).contains("\"username\":\"test-user\"", "\"rememberMe\":true");
    }

    @Test
    void anExpiredOrInvalidatedSessionStartsAnother() {
        var expiring = TechnicalIntegrationTestServer.fictionalToken("{\"exp\":" + NOW.plusSeconds(10).getEpochSecond() + "}");
        login(expiring);
        login(TOKEN);
        login(TOKEN);
        assertThat(tokens(NOW).getToken()).isEqualTo(expiring);
        assertThat(tokens(NOW.plusSeconds(10)).getToken()).isEqualTo(TOKEN);
        new InvalidateTechnicalAccessUseCaseImpl(sessions).invalidate();
        tokens(NOW).getToken();
        assertThat(central.requests()).hasSize(3);
    }

    @Test
    void aFailureDoesNotRequireARestart() {
        central.respond(503, "{}");
        fails("CENTRAL_HTTP_503");
        login(TOKEN);
        assertThat(tokens(NOW).getToken()).isEqualTo(TOKEN);
    }

    @ParameterizedTest
    @ValueSource(strings = {"PENDING", "FAILED", "REVOKED"})
    void anIntegrationThatIsNotProvisionedIsRejected(String status) {
        central.respond(200, TechnicalIntegrationTestServer.login(TOKEN, status));
        fails("INTEGRATION_NOT_PROVISIONED");
    }

    @Test
    void anotherGroupIsRejected() {
        central.respond(200, TechnicalIntegrationTestServer.login(TOKEN, "PROVISIONED").replace("test-group", "other"));
        fails("INTEGRATION_MISMATCH");
    }

    @ParameterizedTest
    @ValueSource(ints = {401, 500})
    void rejectionsAreInformedWithoutTheirBody(int status) {
        central.respond(status, "{\"detail\":\"fictional-private-detail\"}");
        fails("CENTRAL_HTTP_" + status);
    }

    @ParameterizedTest
    @ValueSource(strings = {"not-json", "", "{}"})
    void unreadableResponsesAreRejected(String body) {
        central.respond(200, body);
        var tokens = tokens(NOW);
        assertThatThrownBy(tokens::getToken).isInstanceOf(IntegrationUnavailableException.class);
    }

    @Test
    void anInvalidTokenOrADisconnectionIsRejected() {
        login("not-a-jwt");
        fails("INVALID_TECHNICAL_TOKEN");
        central.disconnect();
        fails("CENTRAL_UNAVAILABLE");
    }
}
