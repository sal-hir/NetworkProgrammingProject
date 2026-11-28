package com.quizgame.client;

import com.quizgame.common.Protocol;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.util.List;

/**
 * Java Swing GUI client application for the Real-Time Multiplayer Quiz Game.
 */
public class PlayerApp extends JFrame implements QuizClientController.QuizListener {

    private static final Color DEFAULT_BTN_BG = new Color(241, 245, 249);
    private static final Color SELECTED_BTN_BG = new Color(186, 230, 253);
    private static final Color CORRECT_BTN_BG = new Color(187, 247, 208);

    private final QuizClientController controller;

    private final JTextField nameField;
    private final JTextField ipField;
    private final JButton discoverButton;
    private final JButton joinButton;

    private final JLabel roundLabel;
    private final JLabel timerLabel;
    private final JLabel statusLabel;
    private final JTextArea questionArea;

    private final JButton optAButton;
    private final JButton optBButton;
    private final JButton optCButton;
    private final JButton optDButton;

    private final JButton startGameButton;
    private final JButton receiptButton;

    private final JTextArea scoreboardArea;
    private final JLabel webBoardLabel;

    public PlayerApp() {
        super("Java Network Quiz - Player Client");
        this.controller = new QuizClientController(this);

        setSize(760, 540);
        setMinimumSize(new Dimension(700, 480));
        setLocationRelativeTo(null);
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setLayout(new BorderLayout(10, 10));

        // 1. Top Connection Bar
        JPanel topBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 8));
        topBar.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, new Color(203, 213, 225)));
        topBar.setBackground(new Color(248, 250, 252));

        String defaultName = "Player_" + (int) (Math.random() * 900 + 100);
        nameField = new JTextField(defaultName, 11);
        ipField = new JTextField("127.0.0.1", 12);
        discoverButton = new JButton("Find LAN Server");
        joinButton = new JButton("Join Game");

        topBar.add(new JLabel("Name:"));
        topBar.add(nameField);
        topBar.add(new JLabel("Server IP:"));
        topBar.add(ipField);
        topBar.add(discoverButton);
        topBar.add(joinButton);
        add(topBar, BorderLayout.NORTH);

        // 2. Center Arena Panel
        JPanel centerPanel = new JPanel(new BorderLayout(8, 8));
        centerPanel.setBorder(BorderFactory.createEmptyBorder(4, 10, 10, 4));

        // Header bar: Round, UDP Timer, UDP Status
        JPanel headerPanel = new JPanel(new BorderLayout(8, 4));
        roundLabel = new JLabel("Round: 0 / 6");
        roundLabel.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 14));

        timerLabel = new JLabel("Time Left: --s", SwingConstants.RIGHT);
        timerLabel.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 15));
        timerLabel.setForeground(new Color(30, 41, 59));

        statusLabel = new JLabel("Status: Not connected. Click 'Find LAN Server' or 'Join Game'.");
        statusLabel.setFont(new Font(Font.SANS_SERIF, Font.ITALIC, 12));
        statusLabel.setForeground(new Color(71, 85, 105));

        JPanel topRowHeader = new JPanel(new BorderLayout());
        topRowHeader.add(roundLabel, BorderLayout.WEST);
        topRowHeader.add(timerLabel, BorderLayout.EAST);
        headerPanel.add(topRowHeader, BorderLayout.NORTH);
        headerPanel.add(statusLabel, BorderLayout.SOUTH);
        centerPanel.add(headerPanel, BorderLayout.NORTH);

        // Question & Options Area
        JPanel arenaBody = new JPanel(new BorderLayout(8, 8));

        questionArea = new JTextArea(
                "Welcome to the Real-Time Java Network Programming Quiz!\n\n"
                        + "1. Enter your name and Server IP (or click 'Find LAN Server').\n"
                        + "2. Click 'Join Game' to connect via non-blocking NIO TCP & ephemeral UDP.\n"
                        + "3. Click 'Start Game' once players have joined."
        );
        questionArea.setEditable(false);
        questionArea.setLineWrap(true);
        questionArea.setWrapStyleWord(true);
        questionArea.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 15));
        questionArea.setBackground(Color.WHITE);
        questionArea.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(203, 213, 225)),
                BorderFactory.createEmptyBorder(12, 12, 12, 12)
        ));
        arenaBody.add(new JScrollPane(questionArea), BorderLayout.CENTER);

        JPanel optionsGrid = new JPanel(new GridLayout(2, 2, 8, 8));
        optionsGrid.setPreferredSize(new Dimension(0, 150));
        optAButton = createOptionButton("A");
        optBButton = createOptionButton("B");
        optCButton = createOptionButton("C");
        optDButton = createOptionButton("D");
        optionsGrid.add(optAButton);
        optionsGrid.add(optBButton);
        optionsGrid.add(optCButton);
        optionsGrid.add(optDButton);
        setOptionButtonsEnabled(false);
        arenaBody.add(optionsGrid, BorderLayout.SOUTH);

        centerPanel.add(arenaBody, BorderLayout.CENTER);

        // Bottom Action Bar
        JPanel bottomActions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        startGameButton = new JButton("Start Game");
        startGameButton.setEnabled(false);
        receiptButton = new JButton("Download Match Receipt (TCP)");
        receiptButton.setEnabled(false);
        bottomActions.add(startGameButton);
        bottomActions.add(receiptButton);
        centerPanel.add(bottomActions, BorderLayout.SOUTH);

        add(centerPanel, BorderLayout.CENTER);

        // 3. Right Sidebar (200px wide)
        JPanel rightSidebar = new JPanel(new BorderLayout(6, 6));
        rightSidebar.setPreferredSize(new Dimension(200, 0));
        rightSidebar.setBorder(BorderFactory.createEmptyBorder(4, 4, 10, 10));

        JLabel sbTitle = new JLabel("Live Scoreboard");
        sbTitle.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 14));
        rightSidebar.add(sbTitle, BorderLayout.NORTH);

        scoreboardArea = new JTextArea("No players yet.\n");
        scoreboardArea.setEditable(false);
        scoreboardArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        scoreboardArea.setBackground(new Color(248, 250, 252));
        scoreboardArea.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        rightSidebar.add(new JScrollPane(scoreboardArea), BorderLayout.CENTER);

        JPanel sidebarFooter = new JPanel();
        sidebarFooter.setLayout(new BoxLayout(sidebarFooter, BoxLayout.Y_AXIS));
        webBoardLabel = new JLabel("<html>Web Leaderboard:<br>http://127.0.0.1:" + Protocol.HTTP_WEB_PORT + "</html>");
        webBoardLabel.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
        webBoardLabel.setForeground(new Color(37, 99, 235));
        sidebarFooter.add(webBoardLabel);
        rightSidebar.add(sidebarFooter, BorderLayout.SOUTH);

        add(rightSidebar, BorderLayout.EAST);

        wireEventHandlers();
    }

    private JButton createOptionButton(String letter) {
        JButton btn = new JButton(letter + ": ---");
        btn.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 13));
        btn.setBackground(DEFAULT_BTN_BG);
        btn.setFocusPainted(false);
        btn.addActionListener(e -> submitChoice(letter, btn));
        return btn;
    }

    private void wireEventHandlers() {
        discoverButton.addActionListener(e -> {
            discoverButton.setEnabled(false);
            statusLabel.setText("Status: Searching LAN via UDP port " + Protocol.UDP_DISCOVERY_PORT + "...");
            Thread t = new Thread(() -> {
                String foundIp = controller.discoverServer();
                SwingUtilities.invokeLater(() -> {
                    ipField.setText(foundIp);
                    discoverButton.setEnabled(!controller.isConnected());
                    statusLabel.setText("Status: Discovered server at " + foundIp);
                    updateWebBoardLabel(foundIp);
                });
            }, "ui-discovery");
            t.setDaemon(true);
            t.start();
        });

        joinButton.addActionListener(e -> {
            String name = nameField.getText().trim();
            String ip = ipField.getText().trim();
            if (name.isEmpty()) {
                JOptionPane.showMessageDialog(this, "Please enter a player name.", "Input Required", JOptionPane.WARNING_MESSAGE);
                return;
            }
            joinButton.setEnabled(false);
            discoverButton.setEnabled(false);
            statusLabel.setText("Status: Connecting to " + ip + "...");

            Thread t = new Thread(() -> {
                try {
                    controller.connect(ip, name);
                    SwingUtilities.invokeLater(() -> {
                        nameField.setEditable(false);
                        ipField.setEditable(false);
                        startGameButton.setEnabled(true);
                        receiptButton.setEnabled(true);
                        updateWebBoardLabel(controller.getServerIp());
                        statusLabel.setText("Status: Connected as " + controller.getPlayerName() + ". Waiting to start...");
                        questionArea.setText("Connected to Quiz Server (" + controller.getServerIp() + ").\n\n"
                                + "Waiting in the lobby for players.\n"
                                + "Click 'Start Game' below (or type 'start' on the server console) to begin!");
                    });
                } catch (IOException ex) {
                    SwingUtilities.invokeLater(() -> {
                        joinButton.setEnabled(true);
                        discoverButton.setEnabled(true);
                        statusLabel.setText("Status: Connection failed.");
                        JOptionPane.showMessageDialog(
                                this,
                                "Could not connect to server at " + ip + ":" + Protocol.NIO_GAME_PORT + "\n" + ex.getMessage(),
                                "Connection Error",
                                JOptionPane.ERROR_MESSAGE
                        );
                    });
                }
            }, "ui-connect");
            t.setDaemon(true);
            t.start();
        });

        startGameButton.addActionListener(e -> {
            startGameButton.setEnabled(false);
            controller.requestStartGame();
        });

        receiptButton.addActionListener(e -> {
            receiptButton.setEnabled(false);
            Thread t = new Thread(() -> {
                try {
                    String receiptText = controller.downloadReceipt();
                    String fileName = controller.getPlayerName().replaceAll("[^a-zA-Z0-9._-]", "_") + "_MatchReceipt.txt";
                    SwingUtilities.invokeLater(() -> {
                        receiptButton.setEnabled(controller.isConnected());
                        JTextArea area = new JTextArea(receiptText, 18, 52);
                        area.setEditable(false);
                        area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
                        JOptionPane.showMessageDialog(
                                this,
                                new JScrollPane(area),
                                "Match Receipt Saved (" + fileName + ")",
                                JOptionPane.INFORMATION_MESSAGE
                        );
                    });
                } catch (IOException ex) {
                    SwingUtilities.invokeLater(() -> {
                        receiptButton.setEnabled(controller.isConnected());
                        JOptionPane.showMessageDialog(
                                this,
                                "Failed to download receipt from port " + Protocol.BLOCKING_RECEIPT_PORT + ":\n" + ex.getMessage(),
                                "Receipt Error",
                                JOptionPane.ERROR_MESSAGE
                        );
                    });
                }
            }, "ui-receipt");
            t.setDaemon(true);
            t.start();
        });

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                controller.disconnect();
            }
        });
    }

    private void submitChoice(String letter, JButton selectedButton) {
        setOptionButtonsEnabled(false);
        selectedButton.setBackground(SELECTED_BTN_BG);
        statusLabel.setText("Status: You selected " + letter + ". Waiting for other players / timer...");
        controller.sendAnswer(letter);
    }

    private void setOptionButtonsEnabled(boolean enabled) {
        optAButton.setEnabled(enabled);
        optBButton.setEnabled(enabled);
        optCButton.setEnabled(enabled);
        optDButton.setEnabled(enabled);
    }

    private void resetOptionButtonStyles() {
        optAButton.setBackground(DEFAULT_BTN_BG);
        optBButton.setBackground(DEFAULT_BTN_BG);
        optCButton.setBackground(DEFAULT_BTN_BG);
        optDButton.setBackground(DEFAULT_BTN_BG);
    }

    private void updateWebBoardLabel(String ip) {
        webBoardLabel.setText("<html>Web Leaderboard:<br>http://" + ip + ":" + Protocol.HTTP_WEB_PORT + "</html>");
    }

    private void renderLeaderboardCsv(String csv) {
        if (csv == null || csv.isBlank()) {
            scoreboardArea.setText("No players yet.\n");
            return;
        }
        StringBuilder sb = new StringBuilder();
        String[] entries = csv.split(",");
        int rank = 1;
        for (String entry : entries) {
            String[] kv = entry.split(":", 2);
            if (kv.length == 2) {
                sb.append(String.format("#%d %-11s %s pts%n", rank++, kv[0], kv[1]));
            }
        }
        scoreboardArea.setText(sb.toString());
    }

    @Override
    public void onLobbyUpdate(int playerCount, List<String> playerNames) {
        StringBuilder sb = new StringBuilder("Players in Lobby (" + playerCount + "):\n\n");
        for (String p : playerNames) {
            sb.append(" - ").append(p).append('\n');
        }
        scoreboardArea.setText(sb.toString());
        statusLabel.setText("Status: Lobby updated (" + playerCount + " player(s) connected).");
    }

    @Override
    public void onQuestionReceived(int round, int totalRounds, String prompt,
                                   String optA, String optB, String optC, String optD) {
        startGameButton.setEnabled(false);
        roundLabel.setText("Round: " + round + " / " + totalRounds);
        questionArea.setText("Q" + round + ": " + prompt);

        optAButton.setText("<html><b>A:</b> " + escapeHtml(optA) + "</html>");
        optBButton.setText("<html><b>B:</b> " + escapeHtml(optB) + "</html>");
        optCButton.setText("<html><b>C:</b> " + escapeHtml(optC) + "</html>");
        optDButton.setText("<html><b>D:</b> " + escapeHtml(optD) + "</html>");

        resetOptionButtonStyles();
        setOptionButtonsEnabled(true);
    }

    @Override
    public void onRoundResult(String correctLetter, String explanation, String leaderboardCsv) {
        setOptionButtonsEnabled(false);
        highlightCorrectButton(correctLetter);
        renderLeaderboardCsv(leaderboardCsv);

        questionArea.append("\n\n----------------------------------------\n"
                + "Correct Answer: " + correctLetter + "\n"
                + explanation);
        statusLabel.setText("Status: Round complete! Correct option was " + correctLetter + ".");
    }

    private void highlightCorrectButton(String correctLetter) {
        switch (correctLetter.trim().toUpperCase()) {
            case "A" -> optAButton.setBackground(CORRECT_BTN_BG);
            case "B" -> optBButton.setBackground(CORRECT_BTN_BG);
            case "C" -> optCButton.setBackground(CORRECT_BTN_BG);
            case "D" -> optDButton.setBackground(CORRECT_BTN_BG);
            default -> {
            }
        }
    }

    @Override
    public void onScoreUpdate(String leaderboardCsv) {
        renderLeaderboardCsv(leaderboardCsv);
    }

    @Override
    public void onGameOver(String winnerName, String leaderboardCsv) {
        setOptionButtonsEnabled(false);
        startGameButton.setEnabled(true);
        receiptButton.setEnabled(true);
        timerLabel.setText("Time Left: 0s");
        timerLabel.setForeground(new Color(30, 41, 59));
        renderLeaderboardCsv(leaderboardCsv);

        questionArea.setText("GAME OVER!\n\n"
                + "Winner: " + winnerName + "\n\n"
                + "You can click 'Download Match Receipt (TCP)' to save your formatted match report,\n"
                + "or click 'Start Game' to play another match!");
        statusLabel.setText("Status: Match finished! Winner: " + winnerName);
    }

    @Override
    public void onTimerUpdate(int secondsRemaining) {
        timerLabel.setText("Time Left: " + secondsRemaining + "s");
        if (secondsRemaining <= 5) {
            timerLabel.setForeground(new Color(220, 38, 38));
        } else {
            timerLabel.setForeground(new Color(30, 41, 59));
        }
    }

    @Override
    public void onUdpTimerStats(long lastSeq, long received, long outOfOrder, long lost) {
        // [Member 3] Hover the timer to see live UDP packet statistics during the demo
        timerLabel.setToolTipText("<html><b>UDP Timer (port " + Protocol.UDP_TIMER_PORT + ")</b><br>"
                + "Last seq: " + lastSeq + "<br>Received: " + received
                + "<br>Out-of-order: " + outOfOrder + "<br>Lost: " + lost + "</html>");
    }

    @Override
    public void onStatusUpdate(String statusText) {
        statusLabel.setText("Status: " + statusText);
    }

    @Override
    public void onErrorMessage(String errorMessage) {
        statusLabel.setText("Error: " + errorMessage);
    }

    @Override
    public void onDisconnected(String reason) {
        setOptionButtonsEnabled(false);
        startGameButton.setEnabled(false);
        receiptButton.setEnabled(false);
        joinButton.setEnabled(true);
        discoverButton.setEnabled(true);
        nameField.setEditable(true);
        ipField.setEditable(true);
        statusLabel.setText("Status: " + reason);
    }

    private static String escapeHtml(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;");
    }

    public static void main(String[] args) {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignored) {
        }
        SwingUtilities.invokeLater(() -> {
            PlayerApp app = new PlayerApp();
            app.setVisible(true);
        });
    }
}
