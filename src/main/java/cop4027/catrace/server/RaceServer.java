package cop4027.catrace.server;

import java.io.IOException;
import java.net.ServerSocket;
import cop4027.catrace.protocol.*;

public final class RaceServer implements AutoCloseable {
	private final RaceEngine engine; 
	private final ServerSocket listener;

	public RaceServer(int port) throws IOException {
		this.engine = new RaceEngine();
		this.listener = new ServerSocket(port);
	}

	@Override
	public void close() throws IOException {
		listener.close();
		engine.close();
	}
	
}
