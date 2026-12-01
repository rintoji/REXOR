import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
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
    /** One colour set for the whole window. */
    private record Palette(Color bg, Color chat, Color input, Color text, Color muted,
                           Color accent, Color popup, Color border) { }

    private static final Palette DARK = new Palette(
            new Color(0x1F1F21), new Color(0x38383A), new Color(0x262728),
            new Color(0xFFFFFF), new Color(0x858585), new Color(0xE2F2FC),
            new Color(0x242426), new Color(70, 70, 78));

    private static final Palette LIGHT = new Palette(
            new Color(0xF3F3F4), new Color(0xFFFFFF), new Color(0xF0F0F2),
            new Color(0x1B1B1D), new Color(0x6E6E73), new Color(0x1F5F8B),
            new Color(0xFFFFFF), new Color(0xC9C9CF));

    private static final int   LOGO_SIZE = 110;
    private static final int   SUGGEST_ROW = 28;

    /** Commands offered while typing. Arguments are hints, not required. */
    private static final String[] COMMAND_USAGE = {
            "clear", "dark", "files", "help", "key", "light", "logo", "quit",
            "read <file>", "research", "save [file]", "work [request]"
    };

    private static final String WELCOME = """
            Welcome to REXOR.

            Ask a question and press Enter — a Researcher drafts the answer,
            a Reviewer challenges it, and they refine it together.

            Type "work" to switch to the File agent and edit files inside
            rexor-workspace/. Press Ctrl+/ for commands, with autocomplete.""";

    private static final String HELP = """

            Commands
              work            switch input to the file agent
              work <request>  ask the file agent once
              research        switch back to questions
              files           list the workspace
              read <file>     show a file and let the agent see it
              save [file]     save the last answer (default: answer.txt)
              key             save your OpenRouter key
              light           switch to light mode
              dark            switch back to dark mode
              logo            show or hide the animated logo
              clear           clear the chat
              quit            close REXOR
              help            show this list""";

    private final JFrame frame;
    private final JPanel basePanel;
    private final JLayeredPane layeredPane;
    private final JTextArea chat;
    private final JScrollPane chatScroll;
    private final JTextField input;
    private final JLabel title;
    private final JPasswordField commandField;
    private final JList<String> suggestions;
    private final DefaultListModel<String> suggestionModel;
    private final JLabel status;
    private final Logo logo;
    private final Timer thinkingTimer;

    private final CollaborationManager manager;
    private Palette palette = DARK;
    private boolean busy;
    private boolean keyMode;
    private boolean fileMode;
    private boolean pendingFileMode;
    private boolean choosing;
    private boolean logoVisible = true;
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
        layeredPane.setBackground(palette.bg());

        basePanel = new JPanel(new BorderLayout());
        basePanel.setOpaque(true);
        basePanel.setBackground(palette.bg());
        basePanel.setBorder(new EmptyBorder(0, 50, 24, 50));

        title = new JLabel("REXOR", SwingConstants.CENTER);
        title.setFont(new Font("SansSerif", Font.BOLD, 40));
        title.setForeground(palette.muted());
        title.setBorder(new EmptyBorder(10, 0, 10, 0));

        chat = new JTextArea(WELCOME);
        chat.setEditable(false);
        chat.setLineWrap(true);          // long answers must wrap, not run off-screen
        chat.setWrapStyleWord(true);
        chat.setFont(new Font("SansSerif", Font.PLAIN, 15));
        chat.setForeground(palette.text());
        chat.setBackground(palette.chat());
        chat.setCaretColor(palette.text());
        chat.setBorder(new EmptyBorder(12, 14, 12, 14));

        chatScroll = new JScrollPane(chat);
        chatScroll.setBorder(new EmptyBorder(0, 0, 12, 0));
        chatScroll.getViewport().setBackground(palette.chat());
        chatScroll.setBackground(palette.chat());
        chatScroll.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_NEVER);
        chatScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);

        input = new JTextField();
        input.setFont(new Font("SansSerif", Font.BOLD, 15));
        input.setBackground(palette.input());
        input.setForeground(palette.text());
        input.setCaretColor(palette.text());
        input.setPreferredSize(new Dimension(100, 48));
        input.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(palette.border(), 1, true),
                new EmptyBorder(6, 10, 6, 10) // top, left, bottom, right space inside box
        ));
        input.addActionListener(e -> submit());

        status = new JLabel("Ready", SwingConstants.LEFT);
        status.setFont(new Font("SansSerif", Font.PLAIN, 12));
        status.setForeground(palette.muted());
        status.setBorder(new EmptyBorder(6, 2, 0, 0));

        JPanel south = new JPanel(new BorderLayout());
        south.setOpaque(false);
        south.add(input, BorderLayout.NORTH);
        south.add(status, BorderLayout.SOUTH);

        basePanel.add(title, BorderLayout.NORTH);
        basePanel.add(chatScroll, BorderLayout.CENTER);
        basePanel.add(south, BorderLayout.SOUTH);

        List<ImageIcon> logos = loadLogos();
        logo = logos.isEmpty() ? null : new Logo(logos);
        if (logo != null) {
            frame.setIconImage(logos.get(0).getImage());
            basePanel.add(logo, BorderLayout.EAST);
        }

        // Command field: one component, centred over the chat when it is needed.
        commandField = new JPasswordField();
        commandField.setFont(new Font("SansSerif", Font.PLAIN, 18));
        commandField.setForeground(palette.accent());
        commandField.setBackground(palette.popup());
        commandField.setCaretColor(palette.accent());
        commandField.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(palette.border(), 1, true),
                new EmptyBorder(8, 12, 8, 12)
        ));
        commandField.setVisible(false);
        commandField.setFocusTraversalKeysEnabled(false);  // Tab belongs to the suggestions
        commandField.addActionListener(e -> onBarSubmit());
        commandField.getInputMap(JComponent.WHEN_FOCUSED)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "cancelBar");
        commandField.getActionMap().put("cancelBar", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                cancelBar();
            }
        });

        // Suggestions: a small themed list under the field, only while typing.
        suggestionModel = new DefaultListModel<>();
        suggestions = new JList<>(suggestionModel);
        suggestions.setFont(new Font("SansSerif", Font.PLAIN, 15));
        suggestions.setBackground(palette.popup());
        suggestions.setForeground(palette.accent());
        suggestions.setSelectionBackground(palette.border());
        suggestions.setSelectionForeground(palette.text());
        suggestions.setFocusable(false);
        suggestions.setFixedCellHeight(SUGGEST_ROW);
        suggestions.setBorder(BorderFactory.createLineBorder(palette.border(), 1, true));
        suggestions.setVisible(false);
        suggestions.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value,
                    int index, boolean selected, boolean focus) {
                JLabel label = (JLabel) super.getListCellRendererComponent(
                        list, value, index, selected, focus);
                label.setBorder(new EmptyBorder(3, 12, 3, 12));
                return label;
            }
        });
        suggestions.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                int index = suggestions.locationToIndex(e.getPoint());
                if (index < 0) return;
                suggestions.setSelectedIndex(index);
                completeSuggestion(index);
            }
        });

        commandField.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { updateSuggestions(); }
            @Override public void removeUpdate(DocumentEvent e) { updateSuggestions(); }
            @Override public void changedUpdate(DocumentEvent e) { updateSuggestions(); }
        });
        commandField.getInputMap(JComponent.WHEN_FOCUSED)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_DOWN, 0), "nextSuggestion");
        commandField.getActionMap().put("nextSuggestion", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) { moveSuggestion(1); }
        });
        commandField.getInputMap(JComponent.WHEN_FOCUSED)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_UP, 0), "previousSuggestion");
        commandField.getActionMap().put("previousSuggestion", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) { moveSuggestion(-1); }
        });
        commandField.getInputMap(JComponent.WHEN_FOCUSED)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_TAB, 0), "completeSuggestion");
        commandField.getActionMap().put("completeSuggestion", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) { completeSuggestion(0); }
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
        layeredPane.add(suggestions, JLayeredPane.POPUP_LAYER);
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
        setStatus("Commands: work · research · files · read · save · key · light · dark · logo · help");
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
        hideSuggestions();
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
        hideSuggestions();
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

        if (!keyMode && suggestions.isVisible() && !text.isEmpty() && !isCommandName(text)) {
            completeSuggestion(-1);      // "re" + Enter becomes "read "
            return;
        }
        runCommand(text);
    }

    // ------------------------------------------------------------- suggestions

    /** Shows every command that starts with what is typed, under the field. */
    private void updateSuggestions() {
        if (keyMode || choosing || !commandField.isVisible()) return;

        String raw = new String(commandField.getPassword());
        String prefix = raw.trim();
        if (prefix.isEmpty() || raw.endsWith(" ") || prefix.indexOf(' ') >= 0) {
            hideSuggestions();
            return;
        }

        List<String> matches = new ArrayList<>();
        for (String usage : COMMAND_USAGE) {
            String name = usage.split(" ")[0];
            if (name.regionMatches(true, 0, prefix, 0, prefix.length())) matches.add(usage);
        }
        if (matches.isEmpty()) {
            hideSuggestions();
            return;
        }

        suggestionModel.clear();
        for (String match : matches) suggestionModel.addElement(match);
        suggestions.setSelectedIndex(0);
        suggestions.setVisible(true);
        updateBounds();
        layeredPane.repaint();
    }

    private void hideSuggestions() {
        suggestionModel.clear();
        suggestions.setVisible(false);
    }

    /**
     * Puts a suggestion in the field, with a space when it takes an argument.
     * A negative index means "the highlighted one"; Tab passes 0.
     */
    private void completeSuggestion(int index) {
        if (!suggestions.isVisible() || suggestionModel.isEmpty()) return;

        if (index < 0) index = Math.max(0, suggestions.getSelectedIndex());
        index = Math.min(index, suggestionModel.size() - 1);
        String usage = suggestionModel.get(index);
        String name = usage.split(" ")[0];
        String text = usage.contains(" ") ? name + " " : name;

        choosing = true;
        try {
            commandField.setText(text);
        } finally {
            choosing = false;
        }
        commandField.setCaretPosition(text.length());
        hideSuggestions();
        commandField.requestFocusInWindow();
    }

    private void moveSuggestion(int step) {
        if (!suggestions.isVisible() || suggestionModel.isEmpty()) return;
        int index = suggestions.getSelectedIndex() + step;
        index = Math.max(0, Math.min(suggestionModel.size() - 1, index));
        suggestions.setSelectedIndex(index);
    }

    private boolean isCommandName(String text) {
        for (String usage : COMMAND_USAGE) {
            if (usage.split(" ")[0].equalsIgnoreCase(text)) return true;
        }
        return false;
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
        if (text.equalsIgnoreCase("light")) {
            applyTheme(LIGHT);
            setStatus("Light mode.");
            return;
        }
        if (text.equalsIgnoreCase("dark")) {
            applyTheme(DARK);
            setStatus("Dark mode.");
            return;
        }
        if (text.equalsIgnoreCase("logo")) {
            toggleLogo();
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

    private void toggleLogo() {
        if (logo == null) {
            setStatus("No logo found.");
            return;
        }
        logoVisible = !logoVisible;
        logo.setVisible(logoVisible);
        basePanel.revalidate();
        basePanel.repaint();
        setStatus(logoVisible ? "Logo shown." : "Logo hidden.");
    }

    // ---------------------------------------------------------------- drawing

    /** Paints every part of the window in one palette. */
    private void applyTheme(Palette next) {
        palette = next;
        Color bg = next.bg();
        Color border = next.border();

        layeredPane.setBackground(bg);
        basePanel.setBackground(bg);
        title.setForeground(next.muted());

        chat.setBackground(next.chat());
        chat.setForeground(next.text());
        chat.setCaretColor(next.text());
        chatScroll.getViewport().setBackground(next.chat());
        chatScroll.setBackground(next.chat());

        input.setBackground(next.input());
        input.setForeground(next.text());
        input.setCaretColor(next.text());
        input.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(border, 1, true),
                new EmptyBorder(6, 10, 6, 10)));

        status.setForeground(next.muted());

        commandField.setBackground(next.popup());
        commandField.setForeground(next.accent());
        commandField.setCaretColor(next.accent());
        commandField.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(border, 1, true),
                new EmptyBorder(8, 12, 8, 12)));

        suggestions.setBackground(next.popup());
        suggestions.setForeground(next.accent());
        suggestions.setSelectionBackground(border);
        suggestions.setSelectionForeground(next.text());
        suggestions.setBorder(BorderFactory.createLineBorder(border, 1, true));

        layeredPane.repaint();
    }

    private void updateBounds() {
        int w = layeredPane.getWidth();
        int h = layeredPane.getHeight();
        if (w <= 0 || h <= 0) return;
        basePanel.setBounds(0, 0, w, h);

        int cmdW = Math.min(520, Math.max(220, w - 80));
        int cmdH = 48;
        int cmdX = (w - cmdW) / 2;
        int cmdY = (h - cmdH) / 2;
        commandField.setBounds(cmdX, cmdY, cmdW, cmdH);

        if (!suggestionModel.isEmpty()) {
            int listH = suggestionModel.size() * SUGGEST_ROW + 2;
            suggestions.setBounds(cmdX, cmdY + cmdH + 4, cmdW, listH);
        }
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

    /** Every PNG in docs/ (next to the app/jar, or bundled inside the jar). */
    private static List<ImageIcon> loadLogos() {
        List<File> folders = new ArrayList<>();
        folders.add(new File("docs"));
        try {
            File src = new File(Graphics.class.getProtectionDomain()
                    .getCodeSource().getLocation().toURI());
            File home = src.isFile() ? src.getParentFile() : src;
            folders.add(new File(home, "docs"));          // next to jar / app-image lib
            folders.add(new File(home, "../docs"));       // jpackage: lib/app -> lib/docs
            folders.add(new File(home, "../../docs"));    // jpackage: lib/app -> app/docs
        } catch (Exception ignored) {
            // No code source (e.g. some launchers) — just use the folders we have.
        }

        for (File folder : folders) {
            List<ImageIcon> logos = loadLogosFromFolder(folder);
            if (!logos.isEmpty()) return logos;
        }
        return loadLogosFromResource();
    }

    private static List<ImageIcon> loadLogosFromFolder(File folder) {
        File[] files = folder.listFiles((dir, name) -> name.toLowerCase().endsWith(".png"));
        if (files == null || files.length == 0) return new ArrayList<>();

        java.util.Arrays.sort(files);
        List<ImageIcon> logos = new ArrayList<>();
        for (File file : files) {
            ImageIcon raw = new ImageIcon(file.getAbsolutePath());
            if (raw.getIconWidth() > 0) logos.add(scale(raw));
        }
        return logos;
    }

    /** Fallback for releases where docs/ is bundled inside the jar. */
    private static List<ImageIcon> loadLogosFromResource() {
        List<ImageIcon> logos = new ArrayList<>();
        try {
            java.net.URL code = Graphics.class.getProtectionDomain()
                    .getCodeSource().getLocation();
            File src = new File(code.toURI());
            if (!src.isFile() || !src.getName().endsWith(".jar")) return logos;

            try (java.util.jar.JarFile jar = new java.util.jar.JarFile(src)) {
                List<String> names = new ArrayList<>();
                java.util.Enumeration<java.util.jar.JarEntry> entries = jar.entries();
                while (entries.hasMoreElements()) {
                    String name = entries.nextElement().getName();
                    if (name.startsWith("docs/") && name.toLowerCase().endsWith(".png")) {
                        names.add(name);
                    }
                }
                java.util.Collections.sort(names);
                for (String name : names) {
                    java.net.URL url = Graphics.class.getResource("/" + name);
                    if (url == null) continue;
                    ImageIcon raw = new ImageIcon(url);
                    if (raw.getIconWidth() > 0) logos.add(scale(raw));
                }
            }
        } catch (Exception ignored) {
            // No bundled logos — the window still works without the corner image.
        }
        return logos;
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
            if (!isShowing()) return;  // pause the animation when hidden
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
