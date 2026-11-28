# Real-Time Multiplayer Quiz Game (Java Network Programming)

A pure Java SE (Java 17+) multiplayer trivia game demonstrating five core Java Network Programming (`java.net`, `java.nio`, `com.sun.net.httpserver`) architectures across dedicated ports with zero external dependencies.

## Network Architecture

| Service | Class | Port | Protocol / API |
| :--- | :--- | :--- | :--- |
| LAN Discovery Responder | `DiscoveryResponder` | `5003` | UDP (`NetworkInterface`, `InetAddress`, `DatagramSocket`) |
| Core Game Engine | `NioGameServer` | `5000` | Non-blocking TCP (`Selector`, `ServerSocketChannel`, `SocketChannel`, `ByteBuffer`) |
| Live Round Timer (Member 3) | `TimerBroadcaster` / `TimerUDPListener` | `5001` -> Ephemeral (`0`) | UDP (`DatagramSocket`, `DatagramPacket`) + dedicated `Thread`s. See [MEMBER3.md](MEMBER3.md) |
| Match Receipt Exporter | `ReceiptServer` | `5002` | Blocking TCP (`ServerSocket`, `Socket`, `Executors.newFixedThreadPool`) |
| Live Web Scoreboard | `WebBoardHTTP` | `8080` | HTTP/1.1 (`com.sun.net.httpserver.HttpServer`) |

## Build & Run

```bash
# 1. Compile all Java files into the 'out' directory
mkdir -p out
javac -d out src/com/quizgame/common/*.java src/com/quizgame/server/*.java src/com/quizgame/client/*.java

# 2. Terminal 1: Start the Server
java -cp out com.quizgame.server.ServerMain

# 3. Terminal 2: Launch Player 1 GUI
java -cp out com.quizgame.client.PlayerApp

# 4. Terminal 3: Launch Player 2 GUI
java -cp out com.quizgame.client.PlayerApp

# 5. Open Web Browser to view live HTTP Scoreboard
# Navigate to: http://localhost:8080
```

> **Windows PowerShell note:** Use `New-Item -ItemType Directory -Force -Path out | Out-Null` instead of `mkdir -p out` if running directly in PowerShell.
