package com.quizgame.common;

import java.util.List;

/**
 * Built-in question bank covering core Java Network Programming topics.
 */
public final class QuestionBank {

    private QuestionBank() {
    }

    /**
     * Returns an unmodifiable list of 6 Java Network Programming trivia questions.
     */
    public static List<Question> getDefaultQuestions() {
        return List.of(
                new Question(
                        "Which Java NIO class allows a single thread to monitor multiple SocketChannels for I/O readiness?",
                        "Selector",
                        "DatagramSocket",
                        "ServerSocket",
                        "URLConnection",
                        "A",
                        "Selector multiplexes multiple SelectableChannels on a single thread using SelectionKeys."
                ),
                new Question(
                        "Which Java networking class sends and receives connectionless UDP packets?",
                        "ServerSocketChannel",
                        "DatagramSocket",
                        "Socket",
                        "HttpServer",
                        "B",
                        "DatagramSocket sends and receives DatagramPacket instances over connectionless UDP."
                ),
                new Question(
                        "Which pair of java.net classes inspects local IP addresses and network adapters on a host?",
                        "Socket and PrintWriter",
                        "ByteBuffer and Charset",
                        "InetAddress and NetworkInterface",
                        "ExecutorService and Future",
                        "C",
                        "NetworkInterface enumerates local adapters while InetAddress represents their IP addresses."
                ),
                new Question(
                        "What happens when a thread calls accept() on a traditional blocking java.net.ServerSocket?",
                        "It blocks until a client TCP connection is established",
                        "It immediately returns null if no client is waiting",
                        "It switches the socket into non-blocking NIO mode",
                        "It broadcasts a UDP packet to discover peers",
                        "A",
                        "ServerSocket.accept() blocks the calling thread until an incoming TCP handshake completes."
                ),
                new Question(
                        "Which ByteBuffer method must be called after reading data into a buffer before writing that data to a channel?",
                        "clear()",
                        "allocateDirect()",
                        "rewind()",
                        "flip()",
                        "D",
                        "flip() sets the limit to the current position and resets position to 0 for draining."
                ),
                new Question(
                        "Which HTTP status code indicates that an HTTP GET request succeeded and the response body is returned?",
                        "404 Not Found",
                        "200 OK",
                        "503 Service Unavailable",
                        "302 Found",
                        "B",
                        "HTTP 200 OK signifies a successful request with the requested payload in the response."
                )
        );
    }
}
