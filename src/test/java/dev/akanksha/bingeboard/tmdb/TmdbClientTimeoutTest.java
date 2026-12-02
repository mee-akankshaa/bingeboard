package dev.akanksha.bingeboard.tmdb;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.net.ServerSocket;
import java.net.Socket;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

class TmdbClientTimeoutTest {

    @Test
    void stalledTmdbFailsFastInsteadOfHanging() throws Exception {
        List<Socket> held = new ArrayList<>();
        try (ServerSocket server = new ServerSocket(0)) {
            Thread.ofVirtual().start(() -> {
                try {
                    while (true) {
                        held.add(server.accept()); // accept, never answer
                    }
                }
                catch (Exception ignored) {
                }
            });
            TmdbClient client = new TmdbClient(RestClient.builder(),
                    new TmdbProperties("key", "http://127.0.0.1:" + server.getLocalPort()));
            assertTimeoutPreemptively(Duration.ofSeconds(12),
                    () -> assertThatThrownBy(() -> client.summary("movie", 1)).isInstanceOf(RestClientException.class));
        }
    }
}
