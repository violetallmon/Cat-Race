package cop4027.catrace.client;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

public final class ClientConnection implements AutoCloseable {
	
	private final Socket socket;
	private final BufferedReader reader;
	private final BufferedWriter writer;
	
	private final ExecutorService sender =
            Executors.newSingleThreadExecutor();

    private final AtomicBoolean closed = new AtomicBoolean(false);
    private final Consumer<String> onDisconnected;
    
    public ClientConnection(String host, int port,
    		Consumer<String> onMessage,
    		Consumer<String> onDisconnected) throws IOException {
    	
    	this.onDisconnected = onDisconnected;
    	
    	socket = new Socket();
    	socket.connect(new InetSocketAddress(host, port), 3000);
    	
    	reader = new BufferedReader(new InputStreamReader(
    			socket.getInputStream(), StandardCharsets.UTF_8));
    	
    	writer = new BufferedWriter(new OutputStreamWriter(
    			socket.getOutputStream(), StandardCharsets.UTF_8));
    	
    	Thread receiver = new Thread(() -> {
            try {
                String message;

                while ((message = reader.readLine()) != null) {
                    onMessage.accept(message);
                }

                disconnect("Server disconnected.");

            } catch (IOException e) {
                disconnect("Connection lost: " + e.getMessage());
            }
        }, "client-receiver");

        receiver.setDaemon(true);
        receiver.start();
    }

    public void send(String json) {
        if (closed.get()) {
            return;
        }

        try {
            sender.execute(() -> {
                if (closed.get()) {
                    return;
                }

                try {
                    writer.write(json);
                    writer.newLine();
                    writer.flush();

                } catch (IOException e) {
                    disconnect("Unable to send: " + e.getMessage());
                }
            });
        } catch (RejectedExecutionException ignored) {
            // Connection was already closing.
        }
    }

    private void disconnect(String reason) {
        if (!closed.get()) {
            close();
            onDisconnected.accept(reason);
        }
    }

    @Override
    public void close() {
        if (closed.compareAndSet(false, true)) {
            sender.shutdownNow();

            try {
                socket.close();
            } catch (IOException ignored) {
                // Socket is already closed.
            }
        }
    }
}