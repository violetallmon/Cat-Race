package cop4027.catrace.server;

import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.net.ServerSocket;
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
}
