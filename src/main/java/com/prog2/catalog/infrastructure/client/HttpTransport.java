package com.prog2.catalog.infrastructure.client;

import io.netty.channel.ChannelOption;
import java.net.URI;
import java.time.Duration;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.netty.http.client.HttpClient;
import tools.jackson.databind.json.JsonMapper;

/** Transporte común para REST central, con límite de lectura y sin reintentos implícitos. */
public final class HttpTransport {
    private HttpTransport() {}

    public static WebClient.Builder client(URI baseUrl, Duration connection, Duration read) {
        var transport = HttpClient.create().disableRetry(true)
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, Math.toIntExact(connection.toMillis()))
                .responseTimeout(read);
        return WebClient.builder().baseUrl(baseUrl.toString())
                .clientConnector(new ReactorClientHttpConnector(transport));
    }

    public static String errorCode(JsonMapper mapper, String body) {
        try {
            return mapper.readTree(body).path("code").asString("");
        } catch (RuntimeException _) {
            // El anexo admite cuerpos sin JSON o sin code.
            return "";
        }
    }
}
