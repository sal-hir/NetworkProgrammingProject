package com.quizgame.common;

/**
 * Shared network ports, timing constants, and wire protocol prefixes.
 */
public final class Protocol {

    public static final int NIO_GAME_PORT = 5000;
    public static final int UDP_TIMER_PORT = 5001;
    public static final int BLOCKING_RECEIPT_PORT = 5002;
    public static final int UDP_DISCOVERY_PORT = 5003;
    public static final int HTTP_WEB_PORT = 8080;

    public static final int ROUND_DURATION_SECONDS = 15;
    public static final int POINTS_PER_CORRECT_ANSWER = 10;

    public static final String DISCOVER_REQ = "DISCOVER_QUIZ_SERVER";
    public static final String DISCOVER_RES = "SERVER_FOUND";

    public static final String CMD_JOIN = "JOIN";
    public static final String CMD_ANSWER = "ANSWER";
    public static final String CMD_START = "START_GAME";

    public static final String MSG_LOBBY = "LOBBY";
    public static final String MSG_QUESTION = "QUESTION";
    public static final String MSG_ROUND_RESULT = "ROUND_RESULT";
    public static final String MSG_SCORE = "SCORE";
    public static final String MSG_GAME_OVER = "GAME_OVER";
    public static final String MSG_ERROR = "ERROR";

    public static final String MSG_TIME = "TIME";
    public static final String MSG_STATUS = "STATUS";

    public static final String CMD_GET_RECEIPT = "GET_RECEIPT";
    public static final String END_OF_RECEIPT = "END_OF_RECEIPT";

    private Protocol() {
    }
}
