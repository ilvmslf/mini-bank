
package bank;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(
        webEnvironment =
                SpringBootTest.WebEnvironment.RANDOM_PORT
)
public class PingControllerTest {

    @Value("${local.server.port}")
    private int port;

    @Test
    void pingReturnsHttp200AndJson()
            throws Exception {

        // Arrange
        HttpClient client =
                HttpClient.newHttpClient();

        HttpRequest request =
                HttpRequest.newBuilder()
                        .uri(
                                URI.create(
                                        "http://127.0.0.1:"
                                                + port
                                                + "/api/ping"
                                )
                        )
                        .GET()
                        .build();

        // Act
        HttpResponse<String> response =
                client.send(
                        request,
                        HttpResponse.BodyHandlers.ofString()
                );

        // Assert: HTTP 200
        assertEquals(
                200,
                response.statusCode()
        );

        // Assert: Content-Type JSON
        String contentType =
                response.headers()
                        .firstValue("content-type")
                        .orElse("");

        assertTrue(
                contentType.contains(
                        "application/json"
                )
        );

        // Assert: корректное JSON-тело
        ObjectMapper mapper =
                new ObjectMapper();

        JsonNode json =
                mapper.readTree(
                        response.body()
                );

        assertEquals(
                "ok",
                json.get("status").asText()
        );
    }
}
