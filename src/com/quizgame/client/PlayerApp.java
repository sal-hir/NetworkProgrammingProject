package com.quizgame.client;

import com.quizgame.common.Protocol;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JDialog;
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
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.net.URI;
import java.util.List;

/**
 * Java Swing GUI client application for the Real-Time Multiplayer Quiz Game.
 */
public class PlayerApp extends JFrame implements QuizClientController.QuizListener {

    private static final Color BG_DARK = new Color(15, 23, 42);
    private static final Color CARD_BG = new Color(30, 41, 59);
    private static final Color SURFACE_BG = new Color(51, 65, 85);
    private static final Color INPUT_BG = new Color(15, 23, 42);
    private static final Color BORDER_COLOR = new Color(71, 85, 105);

    private static final Color TEXT_PRIMARY = new Color(248, 250, 252);
    private static final Color TEXT_MUTED = new Color(148, 163, 184);
    private static final Color ACCENT_SKY = new Color(56, 189, 248);

    private static final Color PRIMARY_BTN_BG = new Color(14, 165, 233);
    private static final Color SECONDARY_BTN_BG = new Color(51, 65, 85);
    private static final Color START_BTN_BG = new Color(16, 185, 129);
    private static final Color RECEIPT_BTN_BG = new Color(99, 102, 241);

    private static final Color DEFAULT_OPT_BG = new Color(30, 41, 59);
    private static final Color SELECTED_OPT_BG = new Color(2, 132, 199);
    private static final Color CORRECT_OPT_BG = new Color(22, 163, 74);

    private static final Color TIMER_NORMAL_BG = new Color(30, 58, 138);
    private static final Color TIMER_URGENT_BG = new Color(153, 27, 27);

    private final QuizClientController controller;

    private final JTextField nameField;
    private final JTextField ipField;
    private final StyledButton discoverButton;
    private final StyledButton joinButton;

    private final JLabel roundLabel;
    private final RoundedPanel timerBadge;
    private final JLabel timerLabel;
    private final JLabel statusLabel;
    private final JTextArea questionArea;

    private final StyledButton optAButton;
    private final StyledButton optBButton;
    private final StyledButton optCButton;
    private final StyledButton optDButton;

    private final StyledButton startGameButton;
    private final StyledButton receiptButton;

    private final JTextArea scoreboardArea;
    private final JLabel webBoardLabel;
    private String webBoardUrl = "http://127.0.0.1:" + Protocol.HTTP_WEB_PORT;
    private boolean optionsActive = false;

    public PlayerApp() {
        super("Java Network Quiz - Player Client");
        this.controller = new QuizClientController(this);

        setSize(760, 620);
        setMinimumSize(new Dimension(660, 540));
        setLocationRelativeTo(null);
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

        JPanel root = new JPanel(new BorderLayout(12, 12));
        root.setBackground(BG_DARK);
        root.setBorder(new EmptyBorder(12, 14, 14, 14));
        setContentPane(root);

        // 1. Top Connection Bar (2 clean rows so controls never overlap on narrow windows)
        RoundedPanel topBar = new RoundedPanel(14, CARD_BG, BORDER_COLOR);
        topBar.setLayout(new BorderLayout(0, 8));
        topBar.setBorder(new EmptyBorder(10, 14, 10, 14));

        JLabel appTitle = new JLabel("JAVA NETWORK QUIZ");
        appTitle.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 13));
        appTitle.setForeground(ACCENT_SKY);
        topBar.add(appTitle, BorderLayout.NORTH);

        JPanel connectControls = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        connectControls.setOpaque(false);

        String defaultName = "Player_" + (int) (Math.random() * 900 + 100);
        nameField = createStyledTextField(defaultName, 10);
        ipField = createStyledTextField("127.0.0.1", 11);
        discoverButton = new StyledButton("Find LAN Server", SECONDARY_BTN_BG);
        joinButton = new StyledButton("Join Game", PRIMARY_BTN_BG);

        connectControls.add(createMutedLabel("Name:"));
        connectControls.add(nameField);
        connectControls.add(createMutedLabel("Server IP:"));
        connectControls.add(ipField);
        connectControls.add(discoverButton);
        connectControls.add(joinButton);
        topBar.add(connectControls, BorderLayout.CENTER);

        root.add(topBar, BorderLayout.NORTH);

        // 2. Center Arena Panel
        JPanel centerPanel = new JPanel(new BorderLayout(10, 10));
        centerPanel.setOpaque(false);

        // Header card: Round badge, UDP Timer badge, Status banner
        RoundedPanel headerCard = new RoundedPanel(14, CARD_BG, BORDER_COLOR);
        headerCard.setLayout(new BorderLayout(8, 8));
        headerCard.setBorder(new EmptyBorder(10, 14, 10, 14));

        JPanel topRowHeader = new JPanel(new BorderLayout(10, 0));
        topRowHeader.setOpaque(false);

        roundLabel = new JLabel("ROUND 0 / 6");
        roundLabel.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 15));
        roundLabel.setForeground(TEXT_PRIMARY);

        timerBadge = new RoundedPanel(10, TIMER_NORMAL_BG, ACCENT_SKY);
        timerBadge.setLayout(new FlowLayout(FlowLayout.CENTER, 10, 4));
        timerLabel = new JLabel("Time Left: --s", SwingConstants.CENTER);
        timerLabel.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 14));
        timerLabel.setForeground(TEXT_PRIMARY);
        timerBadge.add(timerLabel);

        topRowHeader.add(roundLabel, BorderLayout.WEST);
        topRowHeader.add(timerBadge, BorderLayout.EAST);

        statusLabel = new JLabel("Status: Not connected. Click 'Find LAN Server' or 'Join Game'.");
        statusLabel.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
        statusLabel.setForeground(ACCENT_SKY);

        headerCard.add(topRowHeader, BorderLayout.NORTH);
        headerCard.add(statusLabel, BorderLayout.SOUTH);
        centerPanel.add(headerCard, BorderLayout.NORTH);

        // Question & Options Area
        JPanel arenaBody = new JPanel(new BorderLayout(10, 10));
        arenaBody.setOpaque(false);

        RoundedPanel questionCard = new RoundedPanel(14, CARD_BG, BORDER_COLOR);
        questionCard.setLayout(new BorderLayout());
        questionCard.setBorder(new EmptyBorder(6, 6, 6, 6));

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
        questionArea.setForeground(TEXT_PRIMARY);
        questionArea.setBackground(CARD_BG);
        questionArea.setCaretColor(TEXT_PRIMARY);
        questionArea.setBorder(new EmptyBorder(12, 14, 12, 14));

        JScrollPane questionScroll = createDarkScrollPane(questionArea, CARD_BG);
        questionCard.add(questionScroll, BorderLayout.CENTER);
        arenaBody.add(questionCard, BorderLayout.CENTER);

        JPanel optionsGrid = new JPanel(new GridLayout(2, 2, 10, 10));
        optionsGrid.setOpaque(false);
        optionsGrid.setPreferredSize(new Dimension(0, 154));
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
        JPanel bottomActions = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 2));
        bottomActions.setOpaque(false);
        startGameButton = new StyledButton("Start Game", START_BTN_BG);
        startGameButton.setEnabled(false);
        receiptButton = new StyledButton("Download Match Receipt (TCP)", RECEIPT_BTN_BG);
        receiptButton.setEnabled(false);
        bottomActions.add(startGameButton);
        bottomActions.add(receiptButton);
        centerPanel.add(bottomActions, BorderLayout.SOUTH);

        root.add(centerPanel, BorderLayout.CENTER);

        // 3. Right Sidebar
        RoundedPanel rightSidebar = new RoundedPanel(14, CARD_BG, BORDER_COLOR);
        rightSidebar.setLayout(new BorderLayout(8, 10));
        rightSidebar.setPreferredSize(new Dimension(250, 0));
        rightSidebar.setBorder(new EmptyBorder(12, 12, 12, 12));

        JLabel sbTitle = new JLabel("LIVE SCOREBOARD");
        sbTitle.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 13));
        sbTitle.setForeground(ACCENT_SKY);
        rightSidebar.add(sbTitle, BorderLayout.NORTH);

        scoreboardArea = new JTextArea("No players yet.\n");
        scoreboardArea.setEditable(false);
        scoreboardArea.setLineWrap(true);
        scoreboardArea.setWrapStyleWord(true);
        scoreboardArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        scoreboardArea.setForeground(TEXT_PRIMARY);
        scoreboardArea.setBackground(INPUT_BG);
        scoreboardArea.setBorder(new EmptyBorder(10, 10, 10, 10));
        rightSidebar.add(createDarkScrollPane(scoreboardArea, INPUT_BG), BorderLayout.CENTER);

        JPanel sidebarFooter = new JPanel();
        sidebarFooter.setOpaque(false);
        sidebarFooter.setLayout(new BoxLayout(sidebarFooter, BoxLayout.Y_AXIS));
        webBoardLabel = new JLabel("<html>Web Leaderboard:<br><u>" + webBoardUrl + "</u></html>");
        webBoardLabel.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
        webBoardLabel.setForeground(ACCENT_SKY);
        webBoardLabel.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        webBoardLabel.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                openWebLeaderboard();
            }
        });
        sidebarFooter.add(webBoardLabel);
        rightSidebar.add(sidebarFooter, BorderLayout.SOUTH);

        root.add(rightSidebar, BorderLayout.EAST);

        wireEventHandlers();
    }

    private JLabel createMutedLabel(String text) {
        JLabel label = new JLabel(text);
        label.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
        label.setForeground(TEXT_MUTED);
        return label;
    }

    private JTextField createStyledTextField(String initialText, int columns) {
        JTextField field = new JTextField(initialText, columns);
        field.setUI(new javax.swing.plaf.basic.BasicTextFieldUI());
        field.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 13));
        field.setBackground(INPUT_BG);
        field.setForeground(TEXT_PRIMARY);
        field.setCaretColor(TEXT_PRIMARY);
        field.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER_COLOR, 1, true),
                new EmptyBorder(5, 8, 5, 8)
        ));
        return field;
    }

    private JScrollPane createDarkScrollPane(JTextArea area, Color bg) {
        JScrollPane scroll = new JScrollPane(area);
        scroll.setBorder(BorderFactory.createLineBorder(SURFACE_BG, 1, true));
        scroll.getViewport().setBackground(bg);
        scroll.setBackground(bg);
        return scroll;
    }

    private StyledButton createOptionButton(String letter) {
        StyledButton btn = new StyledButton(letter + ": ---", DEFAULT_OPT_BG, BORDER_COLOR);
        btn.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 13));
        btn.setHorizontalAlignment(SwingConstants.LEFT);
        btn.setBorder(new EmptyBorder(10, 14, 10, 14));
        btn.addActionListener(e -> submitChoice(letter, btn));
        return btn;
    }

    private void openWebLeaderboard() {
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(URI.create(webBoardUrl));
            }
        } catch (Exception ignored) {
        }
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
                        setTitle("Java Network Quiz - " + controller.getPlayerName());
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
                        showReceiptDialog(receiptText, fileName);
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

    private void showReceiptDialog(String receiptText, String fileName) {
        JDialog dialog = new JDialog(this, "Match Receipt - " + fileName, true);
        dialog.setSize(640, 520);
        dialog.setMinimumSize(new Dimension(560, 420));
        dialog.setLocationRelativeTo(this);

        JPanel panel = new JPanel(new BorderLayout(12, 12));
        panel.setBackground(BG_DARK);
        panel.setBorder(new EmptyBorder(14, 16, 14, 16));

        RoundedPanel header = new RoundedPanel(12, CARD_BG, BORDER_COLOR);
        header.setLayout(new BorderLayout(8, 4));
        header.setBorder(new EmptyBorder(10, 14, 10, 14));

        JLabel title = new JLabel("Match Receipt Saved");
        title.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 16));
        title.setForeground(ACCENT_SKY);

        JLabel subtitle = new JLabel("File: " + fileName + "  •  Downloaded via Blocking TCP Port " + Protocol.BLOCKING_RECEIPT_PORT);
        subtitle.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
        subtitle.setForeground(TEXT_MUTED);

        header.add(title, BorderLayout.NORTH);
        header.add(subtitle, BorderLayout.SOUTH);
        panel.add(header, BorderLayout.NORTH);

        RoundedPanel receiptCard = new RoundedPanel(12, CARD_BG, BORDER_COLOR);
        receiptCard.setLayout(new BorderLayout());
        receiptCard.setBorder(new EmptyBorder(6, 6, 6, 6));

        JTextArea area = new JTextArea(receiptText);
        area.setEditable(false);
        area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        area.setForeground(TEXT_PRIMARY);
        area.setBackground(INPUT_BG);
        area.setBorder(new EmptyBorder(12, 14, 12, 14));
        area.setCaretPosition(0);

        receiptCard.add(createDarkScrollPane(area, INPUT_BG), BorderLayout.CENTER);
        panel.add(receiptCard, BorderLayout.CENTER);

        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        footer.setOpaque(false);

        StyledButton copyBtn = new StyledButton("Copy Receipt", SECONDARY_BTN_BG);
        copyBtn.addActionListener(e -> {
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(receiptText), null);
            copyBtn.setText("Copied!");
        });

        StyledButton closeBtn = new StyledButton("Close", PRIMARY_BTN_BG);
        closeBtn.addActionListener(e -> dialog.dispose());

        footer.add(copyBtn);
        footer.add(Box.createHorizontalStrut(2));
        footer.add(closeBtn);
        panel.add(footer, BorderLayout.SOUTH);

        dialog.setContentPane(panel);
        dialog.setVisible(true);
    }

    private void submitChoice(String letter, StyledButton selectedButton) {
        if (!optionsActive) {
            return;
        }
        setOptionButtonsEnabled(false);
        selectedButton.setFillColor(SELECTED_OPT_BG);
        statusLabel.setText("Status: You selected " + letter + ". Waiting for other players / timer...");
        controller.sendAnswer(letter);
    }

    private void setOptionButtonsEnabled(boolean enabled) {
        optionsActive = enabled;
        optAButton.setLocked(!enabled);
        optBButton.setLocked(!enabled);
        optCButton.setLocked(!enabled);
        optDButton.setLocked(!enabled);
    }

    private void resetOptionButtonStyles() {
        optAButton.setFillColor(DEFAULT_OPT_BG);
        optBButton.setFillColor(DEFAULT_OPT_BG);
        optCButton.setFillColor(DEFAULT_OPT_BG);
        optDButton.setFillColor(DEFAULT_OPT_BG);
    }

    private void updateWebBoardLabel(String ip) {
        webBoardUrl = "http://" + ip + ":" + Protocol.HTTP_WEB_PORT;
        webBoardLabel.setText("<html>Web Leaderboard:<br><u>" + webBoardUrl + "</u></html>");
    }

    private void renderLeaderboardCsv(String csv) {
        if (csv == null || csv.isBlank()) {
            scoreboardArea.setText("No players yet.\n");
            return;
        }
        StringBuilder sb = new StringBuilder();
        String[] entries = csv.split(",");
        String myName = controller.getPlayerName();
        int rank = 1;
        for (String entry : entries) {
            String[] kv = entry.split(":", 2);
            if (kv.length == 2) {
                String displayName = kv[0].equalsIgnoreCase(myName) ? kv[0] + " (You)" : kv[0];
                sb.append(String.format("#%d %-13s %s pts%n", rank++, displayName, kv[1]));
            }
        }
        scoreboardArea.setText(sb.toString());
    }

    @Override
    public void onLobbyUpdate(int playerCount, List<String> playerNames) {
        String myName = controller.getPlayerName();
        StringBuilder sb = new StringBuilder("Players in Lobby (" + playerCount + "):\n\n");
        for (String p : playerNames) {
            String tag = p.equalsIgnoreCase(myName) ? " (You)" : "";
            sb.append(" • ").append(p).append(tag).append('\n');
        }
        scoreboardArea.setText(sb.toString());
        statusLabel.setText("Status: Lobby updated (" + playerCount + " player(s) connected).");
    }

    @Override
    public void onQuestionReceived(int round, int totalRounds, String prompt,
                                   String optA, String optB, String optC, String optD) {
        startGameButton.setEnabled(false);
        roundLabel.setText("ROUND " + round + " / " + totalRounds);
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
            case "A" -> optAButton.setFillColor(CORRECT_OPT_BG);
            case "B" -> optBButton.setFillColor(CORRECT_OPT_BG);
            case "C" -> optCButton.setFillColor(CORRECT_OPT_BG);
            case "D" -> optDButton.setFillColor(CORRECT_OPT_BG);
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
        timerBadge.setColors(TIMER_NORMAL_BG, ACCENT_SKY);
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
            timerBadge.setColors(TIMER_URGENT_BG, new Color(248, 113, 113));
        } else {
            timerBadge.setColors(TIMER_NORMAL_BG, ACCENT_SKY);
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
        setTitle("Java Network Quiz - Player Client");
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

    /**
     * Panel with anti-aliased rounded corners and optional 1px border.
     */
    private static class RoundedPanel extends JPanel {
        private final int radius;
        private Color fillColor;
        private Color strokeColor;

        RoundedPanel(int radius, Color fillColor, Color strokeColor) {
            this.radius = radius;
            this.fillColor = fillColor;
            this.strokeColor = strokeColor;
            setOpaque(false);
        }

        void setColors(Color fill, Color stroke) {
            this.fillColor = fill;
            this.strokeColor = stroke;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(fillColor);
            g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, radius, radius);
            if (strokeColor != null) {
                g2.setColor(strokeColor);
                g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, radius, radius);
            }
            g2.dispose();
            super.paintComponent(g);
        }
    }

    /**
     * Custom-painted rounded button that retains rich colors regardless of OS Look & Feel.
     */
    private static class StyledButton extends JButton {
        private Color fillColor;
        private final Color strokeColor;
        private boolean hovered = false;
        private boolean locked = false;

        StyledButton(String text, Color fillColor) {
            this(text, fillColor, null);
        }

        StyledButton(String text, Color fillColor, Color strokeColor) {
            super(text);
            this.fillColor = fillColor;
            this.strokeColor = strokeColor;
            setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
            setForeground(TEXT_PRIMARY);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setBorder(new EmptyBorder(8, 14, 8, 14));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseEntered(MouseEvent e) {
                    hovered = true;
                    repaint();
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    hovered = false;
                    repaint();
                }
            });
        }

        void setFillColor(Color fillColor) {
            this.fillColor = fillColor;
            setForeground(resolveForeground());
            repaint();
        }

        void setLocked(boolean locked) {
            this.locked = locked;
            setCursor(Cursor.getPredefinedCursor(locked ? Cursor.DEFAULT_CURSOR : Cursor.HAND_CURSOR));
            setForeground(resolveForeground());
            repaint();
        }

        private boolean isInteractive() {
            return isEnabled() && !locked;
        }

        private Color resolveForeground() {
            boolean highlighted = SELECTED_OPT_BG.equals(fillColor) || CORRECT_OPT_BG.equals(fillColor);
            return (isInteractive() || highlighted) ? TEXT_PRIMARY : TEXT_MUTED;
        }

        @Override
        public void setEnabled(boolean enabled) {
            super.setEnabled(enabled);
            setForeground(resolveForeground());
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

            boolean highlighted = SELECTED_OPT_BG.equals(fillColor) || CORRECT_OPT_BG.equals(fillColor);
            Color bg = fillColor;
            if (!isInteractive() && !highlighted) {
                bg = new Color(
                        Math.max(18, fillColor.getRed() / 2),
                        Math.max(25, fillColor.getGreen() / 2),
                        Math.max(38, fillColor.getBlue() / 2)
                );
            } else if (isInteractive() && hovered) {
                bg = new Color(
                        Math.min(255, fillColor.getRed() + 18),
                        Math.min(255, fillColor.getGreen() + 18),
                        Math.min(255, fillColor.getBlue() + 18)
                );
            }

            g2.setColor(bg);
            g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 12, 12);
            if (strokeColor != null) {
                g2.setColor((isInteractive() || highlighted) ? strokeColor : new Color(51, 65, 85));
                g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 12, 12);
            }
            g2.dispose();
            super.paintComponent(g);
        }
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
