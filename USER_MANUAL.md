
# Cat Race  User Manual

## Group Members
- Juliana Fitzwilliams
- Violet Allmon

## Requirements
- Java JDK 21
- Eclipse IDE with Maven support

## Running the Project
1. Open Eclipse.
2. Select File > Import > Maven > Existing Maven Projects.
3. Select the Cat-Race project folder and finish importing.
4. Run `cop4027.catrace.server.RaceServer` as a Java Application.
5. Run `cop4027.catrace.client.RaceClient` as a Java Application.
6. Run RaceClient again to open additional client windows.

## Connection Settings
- Default server address: localhost
- Default TCP port: 55000
- The server accepts a custom port as a program argument.
- The client accepts a server address and port as program arguments.

## How to Play
1. Connect to the server.
2. Select an available cat or choose Watch Only.
3. Wait for the 20-second countdown or click Start.
4. Watch all six cats race toward the finish line.
5. View the winning cat, winning client (if any), and elapsed race time.
6. Click New Race to reset the race and begin another round.

All connected clients share the same race state, selections, and results.

## Multiplayer
- Multiple clients can connect to the same server.
- Each cat can belong to only one client per round.
- Clients can participate or watch as spectators.
- Disconnecting during the waiting phase releases a client's selection.
- Starting a new round resets the race for all connected clients.

## Testing
Run `mvn clean test` from the project directory or through Eclipse's Maven build configuration.

The automated tests cover race state, game rules, and server socket behavior.

## Bonus Features
- Six cat character photos displayed as racing markers.
