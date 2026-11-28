# Member 3 – UDP Datagrams & Multithreading (Live Round Timer)

**Module:** IN3111 Network Programming · Syllabus topic: *UDP Datagrams and Sockets* (+ threads for serving multiple clients)
**Branch:** `member3-udp-timer`

## What I built

The 15-second countdown clock in the quiz. While Member 2's NIO server sends the question over TCP, my
code pushes `TIME|15`, `TIME|14`, … `TIME|0` to every player once per second as **UDP datagrams**,
sent and received on **dedicated background threads**.

| Side | File | Key Java classes |
| :--- | :--- | :--- |
| Server | `src/com/quizgame/server/TimerBroadcaster.java` | `DatagramSocket` (port 5001), `DatagramPacket`, `Thread`, `Runnable`, `AtomicLong`, `volatile`, `synchronized` |
| Client | `src/com/quizgame/client/TimerUDPListener.java` | `DatagramSocket(0)` (ephemeral port), `DatagramPacket`, `Thread`, `setSoTimeout`, `SocketTimeoutException` |
| Wiring | `QuizClientController.java`, `PlayerApp.java`, `ServerMain.java` | small hooks only (marked `[Member 3]`) |

## How it works

```
 Server JVM                                              Player JVM (one per player)
 ┌──────────────────────────────┐   UDP datagrams       ┌──────────────────────────────────┐
 │ Thread "udp-timer-thread"    │   TIME|9|42           │ Thread "client-udp-timer-listener"│
 │  loop every 1 s (drift-free) │ ───────────────────▶  │  socket.receive(packet)           │
 │  gameState.tickTimer()       │   STATUS|...|43       │  check sequence number            │
 │  socket.send(packet) x N     │                       │  SwingUtilities.invokeLater(...)  │
 └──────────────────────────────┘                       └──────────────────────────────────┘
        ▲ UDP port 5001                                    ▲ ephemeral UDP port (OS-chosen),
        │                                                  │ sent to the server in TCP "JOIN|name|port"
```

1. **Connectionless UDP.** There is no `accept()` or handshake. Each `DatagramPacket` carries its own
   destination (`player.udpAddress`), so one socket on port 5001 serves every player.
2. **Ephemeral client port.** `new DatagramSocket(0)` lets the OS pick a free port, so 2–3 players can
   run on one laptop without a `BindException`. The port goes to the server inside the TCP `JOIN` message.
3. **Dedicated threads.**
   * Server: `udp-timer-thread` ticks every second using a *drift-corrected* sleep (it sleeps until an
     absolute next-tick time rather than a plain `sleep(1000)`), so the clock stays accurate over a
     whole match. It never blocks the NIO game thread, and the NIO thread never blocks it.
   * Client: `client-udp-timer-listener` blocks on `receive()`, so the Swing GUI stays responsive.
     It hands updates to the GUI with `SwingUtilities.invokeLater` (Swing is not thread-safe).
4. **Thread safety.** Both the timer thread (TIME ticks) and the NIO thread (STATUS, e.g.
   "Alice locked in an answer!") send through the same socket, so `send()` is `synchronized`. The
   sequence counter is an `AtomicLong`. The `running` flag is `volatile`.
5. **Handling UDP's unreliability.** UDP can lose, duplicate or reorder packets, so every datagram ends
   with a sequence number (`TIME|9|42`). The client:
   * **discards late ticks**, so the clock never jumps backwards (e.g. `TIME|8` arriving after `TIME|7`);
   * **counts lost packets** (gaps in the sequence) and out-of-order packets. Hover the mouse over the
     *Time Left* label in the player window to see these statistics.
6. **Clean shutdown.** `stop()` sets `running = false`, calls `interrupt()` and `join()` on the server
   thread, and closes the sockets. On the client, a 1 s `SO_TIMEOUT` lets the loop notice that it should stop.

### Why UDP for the timer (and TCP for answers)?

| | Timer ticks (UDP) | Answers / scores (TCP) |
| :--- | :--- | :--- |
| Losing one message | Harmless: the next tick a second later corrects the clock | Not acceptable: a lost answer means a wrong score |
| Retransmission delay | Bad: a resent stale "9" is useless | Required for correctness |
| Overhead | Small: no connection state, 8-byte header | Connection, ACKs, ordering |

## 2-minute demo script

1. **(15 s)** Start the server: `java -cp out com.quizgame.server.ServerMain`. Point at the
   `Thread 'udp-timer-thread' started ... UDP port 5001` line.
2. **(15 s)** Open two `PlayerApp` windows and join. Each client console prints
   `Thread 'client-udp-timer-listener' listening on UDP port 5xxxx`. Point out that the ports are
   different because they are ephemeral.
3. **(40 s)** Type `start`. Show the server console:
   `[UDP Timer] [udp-timer-thread] seq=8 TIME|9 -> 2 player(s)`. Both GUIs count down together.
   Note that the first tick is sent by the `nio-game-server` thread and the rest by `udp-timer-thread`.
   That is two threads sharing one socket, which is why `send()` is synchronized.
4. **(20 s)** Click an answer while the clock keeps ticking: answers go over TCP (Member 2) while ticks
   go over UDP on a separate thread, and neither blocks the other.
5. **(20 s)** Hover over *Time Left* to show `Received / Out-of-order / Lost`. Explain the sequence number
   and why a late UDP tick is discarded. Type `status` on the server to show
   `UDP timer thread alive=true, UDP datagrams sent=N`.
6. **(10 s)** Type `quit` and show the `stopped after N ticks` line (interrupt + join).

## Likely viva questions

* *Why does the client bind port 0?* So the OS assigns a free port. Several clients can run on one machine.
* *What happens if a UDP packet is lost?* The clock skips one number. The next tick fixes it, and the
  client counts the loss.
* *Why not use `Thread.sleep(1000)`?* The time spent sending adds up, so the clock would drift.
  I sleep until an absolute next-tick time instead.
* *Why `SwingUtilities.invokeLater`?* Swing components may only be touched on the Event Dispatch Thread.
* *Why `synchronized (socket)`?* Two threads (timer and NIO) send on the same `DatagramSocket`.
* *Who decides the game logic?* `GameState.tickTimer()` (shared, `synchronized`). My thread only drives
  the clock and transports the datagrams.
