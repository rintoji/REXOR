import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.*;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;

/**
 * The REXOR window: a dark chat screen with an input box, a status line and a
 * command field that appears in the centre on Ctrl+/.
 *
 * <p>Heads up: because this class is named Graphics, the name refers to this
 * class inside this file, not java.awt.Graphics. If you ever need to paint,
 * write {@code java.awt.Graphics} in full.
 */
@SuppressWarnings("serial")
public class Graphics extends JPanel {
    private static final Color BG       = new Color(0x1F1F21);
    private static final Color CHAT_BG  = new Color(0x38383A);
    private static final Color INPUT_BG = new Color(0x262728);
    private static final Color TEXT     = new Color(0xFFFFFF);
    private static final Color MUTED    = new Color(0x858585);
    private static final Color ACCENT   = new Color(0xE2F2FC);
    private static final Color POPUP_BG = new Color(0x242426);
    private static final Color BORDER   = new Color(70, 70, 78);
    private static final int   LOGO_SIZE = 110;

    private static final String WELCOME = """
            Welcome to REXOR.

            Type a task below and press Enter. Two agents will work on it:
            one writes an answer, the other reviews it until it is good enough.

            Type "work" to switch to the file agent and edit files inside
            rexor-workspace/. Ctrl+/ opens commands: work, research, files,
            read, key, clear, help, quit.""";

    private static final String HELP = """

            Commands
              work            switch input to the file agent
              work <request>  ask the file agent once
              research        switch back to questions
              files           list the workspace
              read <file>     show a file and let the agent see it
              save [file]     save the last answer (default: answer.txt)
              key             save your OpenRouter key
              clear           clear the chat
              quit            close REXOR
              help            show this list""";

    private final JFrame frame;
    private final JPanel basePanel;
    private final JLayeredPane layeredPane;
    private final JTextArea chat;
    private final JTextField input;
    private final JPasswordField commandField;
    private final JLabel status;
    private final Timer thinkingTimer;

    private final CollaborationManager manager;
    private boolean busy;
    private boolean keyMode;
    private boolean fileMode;
    private boolean pendingFileMode;
    private String pendingTask;
    private int dots;
    private String statusPrefix = "";

    public Graphics(CollaborationManager manager) {
        this.manager = manager;

        frame = new JFrame("REXOR");
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.setSize(820, 540);
        frame.setMinimumSize(new Dimension(560, 380));
        frame.setLocationRelativeTo(null);

        layeredPane = new JLayeredPane();
        layeredPane.setOpaque(true);
        layeredPane.setBackground(BG);

        basePanel = new JPanel(new BorderLayout());
        basePanel.setOpaque(true);
        basePanel.setBackground(BG);
        basePanel.setBorder(new EmptyBorder(0, 50, 24, 50));

        JLabel title = new JLabel("REXOR", SwingConstants.CENTER);
        title.setFont(new Font("SansSerif", Font.BOLD, 40));
        title.setForeground(MUTED);
        title.setBorder(new EmptyBorder(10, 0, 10, 0));

        chat = new JTextArea(WELCOME);
        chat.setEditable(false);
        chat.setLineWrap(true);          // long answers must wrap, not run off-screen
        chat.setWrapStyleWord(true);
        chat.setFont(new Font("SansSerif", Font.PLAIN, 15));
        chat.setForeground(TEXT);
        chat.setBackground(CHAT_BG);
        chat.setCaretColor(TEXT);
        chat.setBorder(new EmptyBorder(12, 14, 12, 14));

        JScrollPane chatScroll = new JScrollPane(chat);
        chatScroll.setBorder(new EmptyBorder(0, 0, 12, 0));
        chatScroll.getViewport().setBackground(CHAT_BG);
        chatScroll.setBackground(CHAT_BG);
        chatScroll.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_NEVER);
        chatScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);

        input = new JTextField();
        input.setFont(new Font("SansSerif", Font.BOLD, 15));
        input.setBackground(INPUT_BG);
        input.setForeground(TEXT);
        input.setCaretColor(TEXT);
        input.setPreferredSize(new Dimension(100, 48));
        input.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER, 1, true),
                new EmptyBorder(6, 10, 6, 10) // top, left, bottom, right space inside box
        ));
        input.addActionListener(e -> submit());

        status = new JLabel("Ready", SwingConstants.LEFT);
        status.setFont(new Font("SansSerif", Font.PLAIN, 12));
        status.setForeground(MUTED);
        status.setBorder(new EmptyBorder(6, 2, 0, 0));

        JPanel south = new JPanel(new BorderLayout());
        south.setOpaque(false);
        south.add(input, BorderLayout.NORTH);
        south.add(status, BorderLayout.SOUTH);

        basePanel.add(title, BorderLayout.NORTH);
        basePanel.add(chatScroll, BorderLayout.CENTER);
        basePanel.add(south, BorderLayout.SOUTH);

        List<ImageIcon> logos = loadLogos();
        if (!logos.isEmpty()) {
            frame.setIconImage(logos.get(0).getImage());
            basePanel.add(new Logo(logos), BorderLayout.EAST);
        }

        // Command field: one component, centred over the chat when it is needed.
        commandField = new JPasswordField();
        commandField.setFont(new Font("SansSerif", Font.PLAIN, 18));
        commandField.setForeground(ACCENT);
        commandField.setBackground(POPUP_BG);
        commandField.setCaretColor(ACCENT);
        commandField.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER, 1, true),
                new EmptyBorder(8, 12, 8, 12)
        ));
        commandField.setVisible(false);
        commandField.addActionListener(e -> onBarSubmit());
        commandField.getInputMap(JComponent.WHEN_FOCUSED)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "cancelBar");
        commandField.getActionMap().put("cancelBar", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                cancelBar();
            }
        });

        basePanel.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_SLASH, InputEvent.CTRL_DOWN_MASK),
                        "openCommandBar");
        basePanel.getActionMap().put("openCommandBar", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                openCommandBar();
            }
        });

        // Esc anywhere closes the field (only when it is showing).
        basePanel.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "cancelBarAnywhere");
        basePanel.getActionMap().put("cancelBarAnywhere", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (commandField.isVisible()) cancelBar();
            }
        });

        thinkingTimer = new Timer(350, e -> animateStatus());

        layeredPane.add(basePanel, JLayeredPane.DEFAULT_LAYER);
        layeredPane.add(commandField, JLayeredPane.POPUP_LAYER);
        frame.setContentPane(layeredPane);
        frame.setVisible(true);

        updateBounds();
        layeredPane.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                updateBounds();
            }
        });
        input.requestFocusInWindow();
    }

    // ---------------------------------------------------------------- sending

    private void submit() {
        String text = input.getText().trim();
        if (text.isEmpty()) return;
        if (busy) {
            setStatus("Still working — wait for the current answer.");
            return;
        }
        input.setText("");

        if (!manager.hasApiKey()) {
            pendingFileMode = fileMode;
            showKeyBar(text);       // ask inside the window, then run this task
            return;
        }
        if (fileMode) startFileWork(text);
        else startProcess(text);
    }

    private void startProcess(String task) {
        startWork(task, "Round 1 — researching",
                progress -> manager.startProcess(new Task(task), progress));
    }

    private void startFileWork(String task) {
        startWork(task, "Working in " + CollaborationManager.WORKSPACE,
                progress -> manager.workInFiles(task, progress));
    }

    /** One background job for both modes: no Swing work off the event thread. */
    private void startWork(String task, String thinking, Work work) {
        busy = true;
        input.setEnabled(false);
        chat.setText("You:\n" + task + "\n\n");
        startThinking(thinking);

        new SwingWorker<String, String>() {
            @Override
            protected String doInBackground() {
                return work.run(this::publish);
            }

            @Override
            protected void process(List<String> chunks) {
                if (!chunks.isEmpty()) setStatus(chunks.get(chunks.size() - 1));
            }

            @Override
            protected void done() {
                thinkingTimer.stop();
                try {
                    append("\nREXOR:\n" + get());
                    setStatus(fileMode ? "Done — file mode. Type another request."
                            : "Done — ask another question.");
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    append("\nError: interrupted.");
                    setStatus("Interrupted.");
                } catch (ExecutionException e) {
                    Throwable cause = e.getCause() == null ? e : e.getCause();
                    String message = cause.getMessage() == null ? cause.toString() : cause.getMessage();
                    append("\nError: " + message);
                    setStatus("Something went wrong.");
                } finally {
                    busy = false;
                    input.setEnabled(true);
                    input.requestFocusInWindow();
                }
            }
        }.execute();
    }

    @FunctionalInterface
    private interface Work {
        String run(CollaborationManager.Progress progress);
    }

    // ------------------------------------------------------- command/key field

    private void openCommandBar() {
        if (commandField.isVisible() && keyMode) {
            commandField.requestFocusInWindow();
            return;
        }
        keyMode = false;
        pendingTask = null;
        commandField.setEchoChar((char) 0);      // plain text for commands
        commandField.setText("");
        setStatus("Commands: work · research · files · read · save · key · help");
        showBar();
    }

    /** Shows the same field in key mode. A pending task runs once the key is saved. */
    private void showKeyBar(String pending) {
        keyMode = true;
        pendingTask = pending;
        commandField.setEchoChar('\u2022');      // mask the key
        commandField.setText("");
        setStatus("Paste your key, then press Enter. Esc cancels.");
        showBar();
    }

    private void showBar() {
        updateBounds();
        commandField.setVisible(true);
        layeredPane.repaint();
        SwingUtilities.invokeLater(commandField::requestFocusInWindow);
    }

    private void cancelBar() {
        String task = pendingTask;
        boolean wasKey = keyMode;
        hideBar();
        if (task != null) {
            input.setText(task);                // give the task back, do not lose it
            setStatus("A key is needed to run that task.");
        } else if (wasKey) {
            setStatus("No key — nothing saved.");
        } else {
            setStatus("Ready.");
        }
    }

    private void hideBar() {
        commandField.setVisible(false);
        commandField.setText("");
        pendingTask = null;
        pendingFileMode = false;
        keyMode = false;
        layeredPane.repaint();
        input.requestFocusInWindow();
    }

    private void onBarSubmit() {
        char[] chars = commandField.getPassword();
        String text = new String(chars).trim();
        java.util.Arrays.fill(chars, '\0');     // do not keep the raw key in memory

        if (keyMode) {
            if (text.isEmpty()) {
                setStatus("Paste a key first.");
                return;
            }
            try {
                AIService.saveKey(text);
                manager.setApiKey(text);
                String task = pendingTask;
                boolean files = pendingFileMode;
                hideBar();
                setStatus("API key saved to " + AIService.KEY_FILE + ".");
                if (task != null) {
                    if (files) startFileWork(task);
                    else startProcess(task);   // continue the interrupted task
                }
            } catch (IOException e) {
                setStatus("Could not save the key: " + e.getMessage());
            }
            return;
        }

        runCommand(text);
    }

    // --------------------------------------------------------------- commands

    private void runCommand(String raw) {
        hideBar();
        String text = raw == null ? "" : raw.trim();
        if (text.startsWith("/")) text = text.substring(1).trim();  // tolerate /key etc.
        if (text.isEmpty()) return;

        if (text.equalsIgnoreCase("clear")) {
            chat.setText("");
            setStatus("Cleared.");
            return;
        }
        if (text.equalsIgnoreCase("help") || text.equals("?")) {
            append(HELP);
            setStatus("Commands shown.");
            return;
        }
        if (text.equalsIgnoreCase("quit") || text.equalsIgnoreCase("exit")) {
            frame.dispose();
            System.exit(0);
            return;
        }
        if (text.regionMatches(true, 0, "work ", 0, 5)) {
            enterFileMode(text.substring(5).trim());
            return;
        }
        if (text.equalsIgnoreCase("work")) {
            enterFileMode(null);
            return;
        }
        if (text.equalsIgnoreCase("research") || text.equalsIgnoreCase("ask")) {
            enterResearchMode();
            return;
        }
        if (text.equalsIgnoreCase("files") || text.equalsIgnoreCase("ls")) {
            showFiles();
            return;
        }
        if (text.regionMatches(true, 0, "read ", 0, 5)) {
            showFile(text.substring(5).trim());
            return;
        }
        if (text.equalsIgnoreCase("save")) {
            showSave("");                       // bare save: use the default name
            return;
        }
        if (text.regionMatches(true, 0, "save ", 0, 5)) {
            showSave(text.substring(5).trim());
            return;
        }
        if (text.equalsIgnoreCase("key")) {
            showKeyBar(null);
            return;
        }
        if (text.regionMatches(true, 0, "key ", 0, 4)) {
            saveKey(text.substring(4));
            return;
        }

        // Commands only: never silently turn text into a task.
        setStatus("Unknown command " + text + " — try help.");
    }

    private void saveKey(String key) {
        key = key.trim();
        if (key.isEmpty()) {
            showKeyBar(null);
            return;
        }
        try {
            AIService.saveKey(key);
            manager.setApiKey(key);
            setStatus("API key saved to " + AIService.KEY_FILE + ".");
        } catch (IOException e) {
            setStatus("Could not save the key: " + e.getMessage());
        }
    }

    // -------------------------------------------------------------- file mode

    private void enterFileMode(String task) {
        fileMode = true;
        setStatus("File mode — working in " + CollaborationManager.WORKSPACE
                + ". Type a request.");

        if (task == null || task.isBlank()) return;
        if (busy) {
            setStatus("Still working — wait for the current answer.");
            return;
        }
        if (!manager.hasApiKey()) {
            pendingFileMode = true;
            showKeyBar(task);
        } else {
            startFileWork(task);
        }
    }

    private void enterResearchMode() {
        fileMode = false;
        setStatus("Research mode — ask a question.");
    }

    private void showFiles() {
        try {
            append("\n" + manager.listFiles() + "\n");
            setStatus("Workspace: " + manager.workspacePath());
        } catch (RuntimeException e) {
            setStatus(e.getMessage());
        }
    }

    private void showFile(String name) {
        if (name.isEmpty()) {
            setStatus("Usage: read <file>");
            return;
        }
        try {
            String content = manager.readFile(name);
            append("\n" + content + "\n");
            if (content.startsWith("No such file")) {
                setStatus(content);
                return;
            }
            boolean focused = manager.focusFile(name);
            setStatus(focused ? "REXOR can see " + name + " — ask in file mode."
                    : "Shown: " + name);
        } catch (RuntimeException e) {
            setStatus(e.getMessage());
        }
    }

    private void showSave(String name) {
        if (name.isEmpty()) name = "answer.txt";   // plain save: one predictable file
        try {
            String saved = manager.saveAnswer(name);
            append("\n" + saved + "\n");
            setStatus(saved);
        } catch (RuntimeException e) {
            setStatus(e.getMessage());
        }
    }

    // ---------------------------------------------------------------- drawing

    private void updateBounds() {
        int w = layeredPane.getWidth();
        int h = layeredPane.getHeight();
        if (w <= 0 || h <= 0) return;
        basePanel.setBounds(0, 0, w, h);

        int cmdW = Math.min(520, Math.max(220, w - 80));
        int cmdH = 48;
        commandField.setBounds((w - cmdW) / 2, (h - cmdH) / 2, cmdW, cmdH);
    }

    private void startThinking(String prefix) {
        statusPrefix = prefix;
        dots = 0;
        status.setText(prefix + ".");
        thinkingTimer.start();
    }

    private void animateStatus() {
        dots = (dots % 3) + 1;
        status.setText(statusPrefix + ".".repeat(dots));
    }

    private void setStatus(String text) {
        statusPrefix = text;
        dots = 0;
        status.setText(text);
    }

    private void append(String text) {
        chat.append(text);
        chat.setCaretPosition(chat.getDocument().getLength());
    }

    /** Every PNG in docs/ (or next to the jar), scaled down for the corner. */
    private static List<ImageIcon> loadLogos() {
        List<File> folders = new ArrayList<>();
        folders.add(new File("docs"));
        try {
            File jar = new File(Graphics.class.getProtectionDomain()
                    .getCodeSource().getLocation().toURI());
            folders.add(new File(jar.isFile() ? jar.getParentFile() : jar, "docs"));
        } catch (Exception ignored) {
            // No code source (e.g. some launchers) — just use the folders we have.
        }

        for (File folder : folders) {
            File[] files = folder.listFiles((dir, name) -> name.toLowerCase().endsWith(".png"));
            if (files == null || files.length == 0) continue;

            java.util.Arrays.sort(files);
            List<ImageIcon> logos = new ArrayList<>();
            for (File file : files) {
                ImageIcon raw = new ImageIcon(file.getAbsolutePath());
                if (raw.getIconWidth() > 0) logos.add(scale(raw));
            }
            if (!logos.isEmpty()) return logos;
        }
        return new ArrayList<>();
    }

    /** Fits a logo inside LOGO_SIZE without stretching it. */
    private static ImageIcon scale(ImageIcon raw) {
        int w = raw.getIconWidth();
        int h = raw.getIconHeight();
        double factor = (double) LOGO_SIZE / Math.max(w, h);
        int nw = Math.max(1, (int) Math.round(w * factor));
        int nh = Math.max(1, (int) Math.round(h * factor));
        return new ImageIcon(raw.getImage().getScaledInstance(nw, nh, Image.SCALE_SMOOTH));
    }

    /** A logo that fades out, swaps, and fades back in every few seconds. */
    private static final class Logo extends JLabel {
        private static final int HOLD = 125;      // 125 * 40ms = 5s on screen
        private static final float STEP = 0.08f;  // ~0.5s to fade

        private final List<ImageIcon> icons;
        private int index;
        private float alpha = 1f;
        private int hold = HOLD;
        private int direction;                    // 0 = hold, -1 = out, 1 = in

        Logo(List<ImageIcon> icons) {
            this.icons = icons;
            setIcon(icons.get(0));
            setHorizontalAlignment(SwingConstants.CENTER);
            setPreferredSize(new Dimension(LOGO_SIZE + 12, LOGO_SIZE));
            setBorder(new EmptyBorder(0, 12, 0, 0));
            if (icons.size() > 1) new Timer(40, e -> tick()).start();
        }

        private void tick() {
            if (hold > 0) {
                hold--;
                return;
            }
            if (direction == 0) direction = -1;
            alpha += direction * STEP;
            if (alpha <= 0f) {
                alpha = 0f;
                index = (index + 1) % icons.size();
                setIcon(icons.get(index));
                direction = 1;
            } else if (alpha >= 1f) {
                alpha = 1f;
                direction = 0;
                hold = HOLD;
            }
            repaint();
        }

        @Override
        protected void paintComponent(java.awt.Graphics g) {
            java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
            g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
            super.paintComponent(g2);
            g2.dispose();
        }
    }
}
