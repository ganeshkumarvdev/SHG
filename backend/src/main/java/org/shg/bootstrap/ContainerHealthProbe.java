package org.shg.bootstrap;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/** Standalone JDK-only probe; management listens on container loopback only. */
public final class ContainerHealthProbe {
    private ContainerHealthProbe() { }
    public static void main(String[] arguments) {
        try {
            var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
            var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:9090/actuator/health/readiness"))
                    .timeout(Duration.ofSeconds(3)).GET().build();
            var result = client.send(request, HttpResponse.BodyHandlers.discarding());
            if (result.statusCode() != 200) { System.exit(1); }
        } catch (Exception unavailable) { System.exit(1); }
    }
}
