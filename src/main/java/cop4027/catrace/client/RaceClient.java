package cop4027.catrace.client;

import javafx.application.Application;

public final class RaceClient {
	private RaceClient() {}	
	public static void main(String[] args) {
		Application.launch(RaceWindow.class, args);
	}
}