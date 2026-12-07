package cop4027.catrace.server;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.Socket;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class RaceServerTest {

    @Test
    void bindsRequestedPortAndReleasesItOnClose() throws IOException {
        int port;
        try (ServerSocket probe = new ServerSocket(0)) {
            port = probe.getLocalPort();
        }

        try (RaceServer server = new RaceServer(port)) {
            assertThrows(IOException.class, () -> {
                try (ServerSocket ignored = new ServerSocket(port)) {
                    // The port should still be held by the RaceServer.
                }
            });
        }
        try (ServerSocket rebound = new ServerSocket(port)) {
            // Closing the server releases its listening socket.
        }
    }

    @Test
    void acceptsCatFieldForSelectRequests() throws Exception {
        int port;
        try (ServerSocket probe = new ServerSocket(0)) {
            port = probe.getLocalPort();
        }

        ObjectMapper json = new ObjectMapper();
        try (RaceServer server = new RaceServer(port)) {
            Thread serverThread = new Thread(() -> {
                try {
                    server.serve();
                } catch (IOException e) {
                    throw new RuntimeException(e);
                }
            });
            serverThread.setDaemon(true);
            serverThread.start();

            try (Socket socket = new Socket("localhost", port);
                 BufferedReader input = new BufferedReader(
                         new InputStreamReader(socket.getInputStream(),
                                 StandardCharsets.UTF_8));
                 BufferedWriter output = new BufferedWriter(
                         new OutputStreamWriter(socket.getOutputStream(),
                                 StandardCharsets.UTF_8))) {
                socket.setSoTimeout(2000);
                input.readLine();
                JsonNode initialState = json.readTree(input.readLine())
                        .path("state");
                long round = initialState.path("round").asLong();

                output.write("{\"type\":\"select\",\"round\":"
                        + round + ",\"cat\":1}");
                output.newLine();
                output.flush();

                JsonNode response;
                do {
                    response = json.readTree(input.readLine());
                } while (!"result".equals(response.path("type").asText()));

                assertTrue(response.path("accepted").asBoolean());
            }
        }
    }
}
