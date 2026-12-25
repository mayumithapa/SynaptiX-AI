import javax.swing.*;
import javax.swing.border.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.RoundRectangle2D;
import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class SynaptixAgent extends JFrame {

    private static final Color BG            = new Color(0x1F, 0x1F, 0x1F);
    private static final Color SIDEBAR_BG    = new Color(0x17, 0x17, 0x17);
    private static final Color INPUT_BG      = new Color(0x2F, 0x2F, 0x2F);
    private static final Color USER_BUBBLE   = new Color(0x2F, 0x2F, 0x2F);
    private static final Color AGENT_BUBBLE  = new Color(0x1F, 0x1F, 0x1F);
    private static final Color ACCENT        = new Color(0x10, 0xA3, 0x7F);
    private static final Color TEXT_PRIMARY  = new Color(0xEC, 0xEC, 0xEC);
    private static final Color TEXT_SUBTLE   = new Color(0x9A, 0x9A, 0x9A);
    private static final Color BORDER_SOFT   = new Color(0x3A, 0x3A, 0x3A);

    private static final Font FONT_BODY   = new Font("Segoe UI", Font.PLAIN, 14);
    private static final Font FONT_TITLE  = new Font("Segoe UI", Font.BOLD,  16);
    private static final Font FONT_SMALL  = new Font("Segoe UI", Font.PLAIN, 12);

    private final JPanel chatPanel = new JPanel();
    private final JScrollPane chatScroll;
    private final JTextArea input = new JTextArea(1, 40);

    public SynaptixAgent() {
        super("SynaptiX AI");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setSize(980, 720);
        setMinimumSize(new Dimension(760, 520));
        setLocationRelativeTo(null);
        getContentPane().setBackground(BG);
        setLayout(new BorderLayout());

        add(buildSidebar(), BorderLayout.WEST);

        JPanel main = new JPanel(new BorderLayout());
        main.setBackground(BG);
        main.add(buildHeader(), BorderLayout.NORTH);

        chatPanel.setLayout(new BoxLayout(chatPanel, BoxLayout.Y_AXIS));
        chatPanel.setBackground(BG);
        chatPanel.setBorder(new EmptyBorder(16, 24, 16, 24));

        chatScroll = new JScrollPane(chatPanel);
        chatScroll.setBorder(null);
        chatScroll.getViewport().setBackground(BG);
        chatScroll.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED);
        chatScroll.getVerticalScrollBar().setUnitIncrement(18);

        main.add(chatScroll, BorderLayout.CENTER);
        main.add(buildInputBar(), BorderLayout.SOUTH);

        add(main, BorderLayout.CENTER);

        appendAgent("Hi, I'm SynaptiX. Tell me what you want to do — try 'open chrome', "
                + "'search cats on google', 'go to github.com', or type 'help' for more.");
    }

    // --- Sidebar ---------------------------------------------------------

    private JComponent buildSidebar() {
        JPanel side = new JPanel();
        side.setPreferredSize(new Dimension(230, 0));
        side.setBackground(SIDEBAR_BG);
        side.setLayout(new BoxLayout(side, BoxLayout.Y_AXIS));
        side.setBorder(new EmptyBorder(16, 14, 16, 14));

        JLabel brand = new JLabel("SynaptiX AI");
        brand.setForeground(TEXT_PRIMARY);
        brand.setFont(new Font("Segoe UI", Font.BOLD, 18));
        brand.setAlignmentX(Component.LEFT_ALIGNMENT);
        side.add(brand);
        side.add(Box.createVerticalStrut(18));

        JButton newChat = pillButton("+  New chat");
        newChat.addActionListener(e -> {
            chatPanel.removeAll();
            chatPanel.revalidate();
            chatPanel.repaint();
            appendAgent("New session. What should I do?");
        });
        side.add(newChat);
        side.add(Box.createVerticalStrut(24));

        JLabel history = new JLabel("Recent");
        history.setForeground(TEXT_SUBTLE);
        history.setFont(FONT_SMALL);
        history.setAlignmentX(Component.LEFT_ALIGNMENT);
        side.add(history);
        side.add(Box.createVerticalStrut(8));

        for (String s : List.of("Open Chrome", "Search Google", "Open Notepad")) {
            JLabel l = new JLabel(s);
            l.setForeground(TEXT_PRIMARY);
            l.setFont(FONT_BODY);
            l.setBorder(new EmptyBorder(8, 10, 8, 10));
            l.setAlignmentX(Component.LEFT_ALIGNMENT);
            side.add(l);
        }

        side.add(Box.createVerticalGlue());

        JLabel footer = new JLabel("Local agent · Java");
        footer.setForeground(TEXT_SUBTLE);
        footer.setFont(FONT_SMALL);
        footer.setAlignmentX(Component.LEFT_ALIGNMENT);
        side.add(footer);

        return side;
    }

    private JButton pillButton(String text) {
        JButton b = new JButton(text);
        b.setForeground(TEXT_PRIMARY);
        b.setBackground(INPUT_BG);
        b.setFont(FONT_BODY);
        b.setFocusPainted(false);
        b.setBorderPainted(false);
        b.setContentAreaFilled(true);
        b.setOpaque(true);
        b.setHorizontalAlignment(SwingConstants.LEFT);
        b.setBorder(new EmptyBorder(10, 14, 10, 14));
        b.setAlignmentX(Component.LEFT_ALIGNMENT);
        b.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return b;
    }

    // --- Header ----------------------------------------------------------

    private JComponent buildHeader() {
        JPanel p = new JPanel(new BorderLayout());
        p.setBackground(BG);
        p.setBorder(new CompoundBorder(
                new MatteBorder(0, 0, 1, 0, BORDER_SOFT),
                new EmptyBorder(14, 24, 14, 24)));
        JLabel title = new JLabel("Agent");
        title.setFont(FONT_TITLE);
        title.setForeground(TEXT_PRIMARY);
        p.add(title, BorderLayout.WEST);

        JLabel status = new JLabel("● online");
        status.setFont(FONT_SMALL);
        status.setForeground(ACCENT);
        p.add(status, BorderLayout.EAST);
        return p;
    }

    // --- Input bar -------------------------------------------------------

    private JComponent buildInputBar() {
        JPanel wrap = new JPanel(new BorderLayout());
        wrap.setBackground(BG);
        wrap.setBorder(new EmptyBorder(10, 24, 18, 24));

        JPanel bar = new RoundedPanel(22, INPUT_BG);
        bar.setLayout(new BorderLayout(10, 0));
        bar.setBorder(new EmptyBorder(8, 16, 8, 8));

        input.setFont(FONT_BODY);
        input.setBackground(INPUT_BG);
        input.setForeground(TEXT_PRIMARY);
        input.setCaretColor(TEXT_PRIMARY);
        input.setBorder(new EmptyBorder(6, 2, 6, 2));
        input.setLineWrap(true);
        input.setWrapStyleWord(true);

        // Enter sends, Shift+Enter inserts newline.
        input.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "send");
        input.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, InputEvent.SHIFT_DOWN_MASK), "newline");
        input.getActionMap().put("send", new AbstractAction() {
            public void actionPerformed(ActionEvent e) { submit(); }
        });
        input.getActionMap().put("newline", new AbstractAction() {
            public void actionPerformed(ActionEvent e) { input.append("\n"); }
        });

        bar.add(input, BorderLayout.CENTER);

        JButton send = new RoundButton("Send", ACCENT);
        send.addActionListener(e -> submit());
        bar.add(send, BorderLayout.EAST);

        wrap.add(bar, BorderLayout.CENTER);

        JLabel hint = new JLabel("Enter to send · Shift+Enter for a new line");
        hint.setForeground(TEXT_SUBTLE);
        hint.setFont(FONT_SMALL);
        hint.setHorizontalAlignment(SwingConstants.CENTER);
        hint.setBorder(new EmptyBorder(8, 0, 0, 0));
        wrap.add(hint, BorderLayout.SOUTH);

        return wrap;
    }

    // --- Chat flow -------------------------------------------------------

    private void submit() {
        String text = input.getText().trim();
        if (text.isEmpty()) return;
        input.setText("");
        appendUser(text);
        SwingUtilities.invokeLater(() -> {
            String reply = Agent.handle(text);
            appendAgent(reply);
        });
    }

    private void appendUser(String text) {
        chatPanel.add(messageRow(text, true));
        chatPanel.add(Box.createVerticalStrut(6));
        scrollToBottom();
    }

    private void appendAgent(String text) {
        chatPanel.add(messageRow(text, false));
        chatPanel.add(Box.createVerticalStrut(6));
        scrollToBottom();
    }

    private JComponent messageRow(String text, boolean fromUser) {
        JPanel row = new JPanel();
        row.setOpaque(false);
        row.setLayout(new BoxLayout(row, BoxLayout.X_AXIS));
        row.setBorder(new EmptyBorder(6, 0, 6, 0));
        row.setAlignmentX(Component.LEFT_ALIGNMENT);

        JComponent avatar = avatar(fromUser);
        JComponent bubble = bubble(text, fromUser);

        if (fromUser) {
            row.add(Box.createHorizontalGlue());
            row.add(bubble);
            row.add(Box.createHorizontalStrut(10));
            row.add(avatar);
        } else {
            row.add(avatar);
            row.add(Box.createHorizontalStrut(10));
            row.add(bubble);
            row.add(Box.createHorizontalGlue());
        }
        return row;
    }

    private JComponent avatar(boolean fromUser) {
        JLabel a = new JLabel(fromUser ? "You" : "AI", SwingConstants.CENTER) {
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(fromUser ? new Color(0x4B, 0x4B, 0x4B) : ACCENT);
                g2.fillOval(0, 0, getWidth(), getHeight());
                g2.dispose();
                super.paintComponent(g);
            }
        };
        a.setPreferredSize(new Dimension(34, 34));
        a.setMaximumSize(new Dimension(34, 34));
        a.setMinimumSize(new Dimension(34, 34));
        a.setForeground(Color.WHITE);
        a.setFont(new Font("Segoe UI", Font.BOLD, 11));
        a.setOpaque(false);
        return a;
    }

    private JComponent bubble(String text, boolean fromUser) {
        JTextArea ta = new JTextArea(text);
        ta.setFont(FONT_BODY);
        ta.setEditable(false);
        ta.setLineWrap(true);
        ta.setWrapStyleWord(true);
        ta.setForeground(TEXT_PRIMARY);
        ta.setBackground(fromUser ? USER_BUBBLE : AGENT_BUBBLE);
        ta.setBorder(new EmptyBorder(12, 14, 12, 14));

        RoundedPanel p = new RoundedPanel(16, fromUser ? USER_BUBBLE : AGENT_BUBBLE);
        p.setLayout(new BorderLayout());
        p.add(ta, BorderLayout.CENTER);
        p.setMaximumSize(new Dimension(640, Integer.MAX_VALUE));
        return p;
    }

    private void scrollToBottom() {
        chatPanel.revalidate();
        chatPanel.repaint();
        SwingUtilities.invokeLater(() -> {
            JScrollBar v = chatScroll.getVerticalScrollBar();
            v.setValue(v.getMaximum());
        });
    }

    // --- Rounded components ---------------------------------------------

    static class RoundedPanel extends JPanel {
        final int radius; final Color fill;
        RoundedPanel(int r, Color c) { this.radius = r; this.fill = c; setOpaque(false); }
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(fill);
            g2.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), radius, radius));
            g2.dispose();
            super.paintComponent(g);
        }
    }

    static class RoundButton extends JButton {
        private final Color base;
        RoundButton(String text, Color base) {
            super(text);
            this.base = base;
            setForeground(Color.WHITE);
            setFont(new Font("Segoe UI", Font.BOLD, 13));
            setFocusPainted(false);
            setBorderPainted(false);
            setContentAreaFilled(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setBorder(new EmptyBorder(8, 18, 8, 18));
        }
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Color c = getModel().isPressed() ? base.darker()
                    : getModel().isRollover() ? base.brighter() : base;
            g2.setColor(c);
            g2.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), 18, 18));
            g2.dispose();
            super.paintComponent(g);
        }
    }

    // ========== Agent: parses a natural-language task and runs it =========

    static class Agent {
        private static final boolean WINDOWS =
                System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
        private static final boolean MAC =
                System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("mac");

        static String handle(String raw) {
            String q = raw.trim().toLowerCase(Locale.ROOT);

            if (q.equals("help") || q.equals("?")) return helpText();
            if (q.matches("(hi|hello|hey|yo)\\b.*")) return "Hey — what should I do? Try 'open chrome'.";
            if (q.contains("time")) return "It's " + LocalTime.now().format(DateTimeFormatter.ofPattern("h:mm a")) + ".";
            if (q.contains("date") || q.contains("today")) return "Today is " + LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, MMMM d, yyyy")) + ".";

            // "search X on google" / "google X" / "search X"
            Matcher m;
            if ((m = Pattern.compile("^(?:search|google|look up)\\s+(.+?)(?:\\s+on\\s+google)?$").matcher(q)).matches()) {
                return browse("https://www.google.com/search?q=" + enc(m.group(1)), "Searching Google for \"" + m.group(1) + "\"");
            }
            if ((m = Pattern.compile("^(?:search|find|play)\\s+(.+?)\\s+on\\s+youtube$").matcher(q)).matches()) {
                return browse("https://www.youtube.com/results?search_query=" + enc(m.group(1)), "Searching YouTube for \"" + m.group(1) + "\"");
            }

            // "go to X" / "open website X" / bare URL / bare domain
            if ((m = Pattern.compile("^(?:go to|open website|open url|visit|navigate to)\\s+(.+)$").matcher(q)).matches()) {
                return openUrl(m.group(1));
            }
            if (q.matches("^https?://\\S+$") || q.matches("^[\\w-]+\\.[a-z]{2,}(/\\S*)?$")) {
                return openUrl(q);
            }

            // "open <app>" / "launch <app>" / "start <app>"
            if ((m = Pattern.compile("^(?:open|launch|start|run)\\s+(.+)$").matcher(q)).matches()) {
                return openApp(m.group(1).trim());
            }

            // single-word app names
            if (APP_MAP_WINDOWS.keySet().stream().anyMatch(q::equals)) {
                return openApp(q);
            }

            return "I didn't catch an action in that. Try something like:\n"
                    + "• open chrome\n"
                    + "• search cats on google\n"
                    + "• go to github.com\n"
                    + "• what time is it\n"
                    + "Type 'help' for the full list.";
        }

        private static String helpText() {
            return "Here's what I can do:\n"
                    + "• open <app> — chrome, firefox, edge, notepad, calculator, explorer, cmd, word, excel\n"
                    + "• search <query> on google — opens the results page\n"
                    + "• play <query> on youtube\n"
                    + "• go to <url> — opens the site in your default browser\n"
                    + "• what time is it / what is today's date\n"
                    + "• help";
        }

        // App name → executable lookup.
        private static final java.util.Map<String, String[]> APP_MAP_WINDOWS = java.util.Map.ofEntries(
                java.util.Map.entry("chrome",      new String[]{"chrome.exe"}),
                java.util.Map.entry("google chrome", new String[]{"chrome.exe"}),
                java.util.Map.entry("firefox",     new String[]{"firefox.exe"}),
                java.util.Map.entry("edge",        new String[]{"msedge.exe"}),
                java.util.Map.entry("microsoft edge", new String[]{"msedge.exe"}),
                java.util.Map.entry("notepad",     new String[]{"notepad.exe"}),
                java.util.Map.entry("calculator",  new String[]{"calc.exe"}),
                java.util.Map.entry("calc",        new String[]{"calc.exe"}),
                java.util.Map.entry("paint",       new String[]{"mspaint.exe"}),
                java.util.Map.entry("explorer",    new String[]{"explorer.exe"}),
                java.util.Map.entry("file explorer", new String[]{"explorer.exe"}),
                java.util.Map.entry("cmd",         new String[]{"cmd.exe"}),
                java.util.Map.entry("command prompt", new String[]{"cmd.exe"}),
                java.util.Map.entry("powershell",  new String[]{"powershell.exe"}),
                java.util.Map.entry("task manager",new String[]{"taskmgr.exe"}),
                java.util.Map.entry("word",        new String[]{"winword.exe"}),
                java.util.Map.entry("excel",       new String[]{"excel.exe"}),
                java.util.Map.entry("powerpoint",  new String[]{"powerpnt.exe"}),
                java.util.Map.entry("outlook",     new String[]{"outlook.exe"}),
                java.util.Map.entry("spotify",     new String[]{"spotify.exe"}),
                java.util.Map.entry("vscode",      new String[]{"code.cmd", "code.exe"}),
                java.util.Map.entry("vs code",     new String[]{"code.cmd", "code.exe"}),
                java.util.Map.entry("visual studio code", new String[]{"code.cmd", "code.exe"})
        );

        private static String openApp(String name) {
            String key = name.toLowerCase(Locale.ROOT).trim();

            if (WINDOWS) {
                String[] execs = APP_MAP_WINDOWS.getOrDefault(key, new String[]{key});
                for (String exe : execs) {
                    if (tryStart(new ProcessBuilder("cmd.exe", "/c", "start", "", exe))) {
                        return "Opening " + pretty(key) + ".";
                    }
                }
                return "I couldn't launch \"" + name + "\". Make sure it's installed and on your PATH.";
            }
            if (MAC) {
                if (tryStart(new ProcessBuilder("open", "-a", pretty(key)))) return "Opening " + pretty(key) + ".";
                return "I couldn't launch \"" + name + "\" on macOS.";
            }
            // Linux
            if (tryStart(new ProcessBuilder("xdg-open", key))) return "Opening " + pretty(key) + ".";
            if (tryStart(new ProcessBuilder(key)))              return "Opening " + pretty(key) + ".";
            return "I couldn't launch \"" + name + "\".";
        }

        private static String openUrl(String raw) {
            String url = raw.trim();
            if (!url.startsWith("http://") && !url.startsWith("https://")) url = "https://" + url;
            return browse(url, "Opening " + url);
        }

        private static String browse(String url, String reply) {
            try {
                if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                    Desktop.getDesktop().browse(new URI(url));
                    return reply + ".";
                }
            } catch (Exception ignored) {}
            if (WINDOWS && tryStart(new ProcessBuilder("cmd.exe", "/c", "start", "", url))) return reply + ".";
            if (MAC && tryStart(new ProcessBuilder("open", url)))                           return reply + ".";
            if (tryStart(new ProcessBuilder("xdg-open", url)))                              return reply + ".";
            return "I couldn't open the browser. URL: " + url;
        }

        private static boolean tryStart(ProcessBuilder pb) {
            try {
                pb.redirectErrorStream(true);
                pb.redirectOutput(new File(System.getProperty("os.name").toLowerCase().contains("win")
                        ? "NUL" : "/dev/null"));
                pb.start();
                return true;
            } catch (IOException e) {
                return false;
            }
        }

        private static String enc(String s) {
            return java.net.URLEncoder.encode(s, java.nio.charset.StandardCharsets.UTF_8);
        }

        private static String pretty(String s) {
            if (s.isEmpty()) return s;
            String[] parts = s.split("\\s+");
            StringBuilder b = new StringBuilder();
            for (String p : parts) {
                if (p.isEmpty()) continue;
                if (b.length() > 0) b.append(' ');
                b.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1));
            }
            return b.toString();
        }
    }

    // --- Main ------------------------------------------------------------

    public static void main(String[] args) {
        try { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()); }
        catch (Exception ignored) {}
        SwingUtilities.invokeLater(() -> new SynaptixAgent().setVisible(true));
    }
}
