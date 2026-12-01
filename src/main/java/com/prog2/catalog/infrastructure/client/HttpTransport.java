package com.prog2.catalog.infrastructure.client;

import io.netty.channel.ChannelOption;
import java.net.URI;
import java.time.Duration;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.netty.http.client.HttpClient;

/** Cliente HTTP con espera acotada y sin reintentos implícitos. */
public final class HttpTransport {
    private static final int MAX_BYTES = 8 * 1024 * 1024;

    private HttpTransport() {}

    public static WebClient client(URI baseUrl, Duration timeout) {
        var transport = HttpClient.create().disableRetry(true)
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, Math.toIntExact(timeout.toMillis()))
                .responseTimeout(timeout);
        return WebClient.builder().baseUrl(baseUrl.toString())
                // Los redirects no se siguen: solo un 2xx es una respuesta válida.
                .defaultStatusHandler(status -> !status.is2xxSuccessful(), ClientResponse::createException)
                .clientConnector(new ReactorClientHttpConnector(transport))
                .codecs(codecs -> codecs.defaultCodecs().maxInMemorySize(MAX_BYTES)).build();
    }
}
