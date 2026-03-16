import javax.swing.*;
import javax.swing.event.*;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.text.*;
import javax.swing.undo.*;
import java.awt.*;
import java.awt.event.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;

public class SlickEditor extends JFrame {

    // ── Theme ──────────────────────────────────────────────────────────────
    private static final Color BG_DARK = new Color(0x12, 0x12, 0x16);
    private static final Color BG_PANEL = new Color(0x1A, 0x1A, 0x22);
    private static final Color BG_GUTTER = new Color(0x16, 0x16, 0x1E);
    private static final Color BG_TOOLBAR = new Color(0x0E, 0x0E, 0x14);
    private static final Color BG_STATUS = new Color(0x0A, 0x0A, 0x0F);
    private static final Color BG_SELECTED = new Color(0x26, 0x4F, 0x78);
    private static final Color ACCENT = new Color(0x61, 0xAF, 0xEF);
    private static final Color ACCENT2 = new Color(0x98, 0xC3, 0x79);
    private static final Color ACCENT3 = new Color(0xE5, 0xC0, 0x7B);
    private static final Color FG_MAIN = new Color(0xAB, 0xB2, 0xBF);
    private static final Color FG_DIM = new Color(0x5C, 0x63, 0x70);
    private static final Color FG_BRIGHT = new Color(0xE0, 0xE4, 0xED);
    private static final Color BORDER_COLOR = new Color(0x28, 0x28, 0x38);
    private static final Color CARET_COLOR = new Color(0x52, 0x8B, 0xFF);

    // ── State ──────────────────────────────────────────────────────────────
    private File currentFile = null;
    private boolean modified = false;
    private int fontSize = 14;
    private boolean wordWrap = false;
    private boolean showLineNumbers = true;
    private boolean darkTheme = true;
    private int tabSize = 4;

    // ── Components ─────────────────────────────────────────────────────────
    private JTextArea textArea;
    private LineNumberPanel lineNumberPanel;
    private JScrollPane scrollPane;
    private JLabel statusLeft, statusRight, statusMid;
    private JPanel statusBar;
    private JToolBar toolBar;
    private UndoManager undoManager;
    private JPanel findPanel;
    private JTextField findField, replaceField;
    private boolean findVisible = false;

    // ── Font ───────────────────────────────────────────────────────────────
    private Font editorFont;

    // ══════════════════════════════════════════════════════════════════════
    public static void main(String[] args) {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignored) {
        }
        SwingUtilities.invokeLater(() -> new SlickEditor().setVisible(true));
    }

    public SlickEditor() {
        super("Slick Editor — Untitled");
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        setSize(1100, 720);
        setMinimumSize(new Dimension(640, 400));
        setLocationRelativeTo(null);

        loadEditorFont();
        buildUI();
        buildMenuBar();
        buildKeyBindings();
        applyGlobalStyle();

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                exitAction();
            }
        });

        textArea.requestFocusInWindow();
    }

    // ── Font loading ───────────────────────────────────────────────────────
    private void loadEditorFont() {
        // Try JetBrains Mono, then Consolas, then monospaced fallback
        String[] preferred = { "JetBrains Mono", "Cascadia Code", "Fira Code", "Consolas", "Menlo", "Courier New" };
        Font found = null;
        for (String name : preferred) {
            Font f = new Font(name, Font.PLAIN, fontSize);
            if (!f.getFamily().equals("Dialog")) {
                found = f;
                break;
            }
        }
        editorFont = (found != null) ? found : new Font(Font.MONOSPACED, Font.PLAIN, fontSize);
    }

    // ── Build UI ───────────────────────────────────────────────────────────
    private void buildUI() {
        setLayout(new BorderLayout(0, 0));
        getContentPane().setBackground(BG_DARK);

        // ── Text Area ──
        textArea = new JTextArea() {
            @Override
            public void paintComponent(Graphics g) {
                // Paint current-line highlight
                Graphics2D g2 = (Graphics2D) g;
                try {
                    int caretPos = getCaretPosition();
                    Rectangle r = modelToView(caretPos);
                    if (r != null) {
                        g2.setColor(new Color(0xFF, 0xFF, 0xFF, 8));
                        g2.fillRect(0, r.y, getWidth(), r.height);
                    }
                } catch (BadLocationException ignored) {
                }
                super.paintComponent(g);
            }
        };
        textArea.setFont(editorFont);
        textArea.setForeground(FG_MAIN);
        textArea.setBackground(BG_DARK);
        textArea.setCaretColor(CARET_COLOR);
        textArea.setSelectionColor(BG_SELECTED);
        textArea.setSelectedTextColor(FG_BRIGHT);
        textArea.setLineWrap(wordWrap);
        textArea.setWrapStyleWord(wordWrap);
        textArea.setTabSize(tabSize);
        textArea.setBorder(BorderFactory.createEmptyBorder(4, 12, 4, 12));
        textArea.setMargin(new Insets(4, 12, 4, 12));

        // Caret blink
        ((DefaultCaret) textArea.getCaret()).setBlinkRate(500);

        // Undo/Redo
        undoManager = new UndoManager();
        undoManager.setLimit(500);
        textArea.getDocument().addUndoableEditListener(undoManager);

        // Modified flag
        textArea.getDocument().addDocumentListener(new DocumentListener() {
            void update() {
                setModified(true);
                updateStatus();
            }

            @Override
            public void insertUpdate(DocumentEvent e) {
                update();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                update();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                update();
            }
        });

        // Caret listener → update status
        textArea.addCaretListener(e -> updateStatus());

        // Tab key → insert spaces
        textArea.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_TAB, 0), "insertTab");
        textArea.getActionMap().put("insertTab", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                textArea.insert(" ".repeat(tabSize), textArea.getCaretPosition());
            }
        });

        // Line numbers
        lineNumberPanel = new LineNumberPanel(textArea);

        // Scroll pane
        scrollPane = new JScrollPane(textArea);
        scrollPane.setRowHeaderView(lineNumberPanel);
        scrollPane.setBorder(BorderFactory.createEmptyBorder());
        scrollPane.setBackground(BG_DARK);
        scrollPane.getViewport().setBackground(BG_DARK);
        styleScrollBar(scrollPane.getVerticalScrollBar());
        styleScrollBar(scrollPane.getHorizontalScrollBar());

        // ── Toolbar ──
        toolBar = buildToolBar();

        // ── Find/Replace Panel ──
        findPanel = buildFindPanel();
        findPanel.setVisible(false);

        // ── Status Bar ──
        statusBar = buildStatusBar();

        // ── Layout ──
        JPanel centerPanel = new JPanel(new BorderLayout(0, 0));
        centerPanel.setBackground(BG_DARK);
        centerPanel.add(scrollPane, BorderLayout.CENTER);
        centerPanel.add(findPanel, BorderLayout.SOUTH);

        add(toolBar, BorderLayout.NORTH);
        add(centerPanel, BorderLayout.CENTER);
        add(statusBar, BorderLayout.SOUTH);

        updateStatus();
    }

    // ── Toolbar ────────────────────────────────────────────────────────────
    private JToolBar buildToolBar() {
        JToolBar tb = new JToolBar();
        tb.setFloatable(false);
        tb.setBackground(BG_TOOLBAR);
        tb.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, BORDER_COLOR));
        tb.setMargin(new Insets(4, 6, 4, 6));

        tb.add(toolBtn("New", "⬜", e -> newFile()));
        tb.add(toolBtn("Open", "📂", e -> openFile()));
        tb.add(toolBtn("Save", "💾", e -> saveFile()));
        tb.addSeparator(new Dimension(10, 0));
        tb.add(toolBtn("Undo", "↩", e -> undoAction()));
        tb.add(toolBtn("Redo", "↪", e -> redoAction()));
        tb.addSeparator(new Dimension(10, 0));
        tb.add(toolBtn("Cut", "✂", e -> textArea.cut()));
        tb.add(toolBtn("Copy", "⎘", e -> textArea.copy()));
        tb.add(toolBtn("Paste", "⎗", e -> textArea.paste()));
        tb.addSeparator(new Dimension(10, 0));
        tb.add(toolBtn("Find", "🔍", e -> toggleFind()));
        tb.add(toolBtn("Wrap", "⇌", e -> toggleWordWrap()));
        tb.addSeparator(new Dimension(10, 0));
        tb.add(toolBtn("A+", "A⁺", e -> changeFontSize(2)));
        tb.add(toolBtn("A-", "A⁻", e -> changeFontSize(-2)));
        tb.addSeparator(new Dimension(10, 0));
        tb.add(toolBtn("Select All", "⊡", e -> textArea.selectAll()));
        tb.add(toolBtn("Clear", "⌫", e -> clearAll()));

        return tb;
    }

    private JButton toolBtn(String tooltip, String label, ActionListener al) {
        JButton btn = new JButton(label) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                if (getModel().isPressed()) {
                    g2.setColor(new Color(0x30, 0x30, 0x44));
                } else if (getModel().isRollover()) {
                    g2.setColor(new Color(0x25, 0x25, 0x38));
                } else {
                    g2.setColor(BG_TOOLBAR);
                }
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 6, 6);
                g2.dispose();
                super.paintComponent(g);
            }
        };
        btn.setToolTipText(tooltip);
        btn.setFont(editorFont.deriveFont(Font.PLAIN, 13f));
        btn.setForeground(FG_MAIN);
        btn.setBackground(BG_TOOLBAR);
        btn.setOpaque(false);
        btn.setContentAreaFilled(false);
        btn.setBorderPainted(false);
        btn.setFocusPainted(false);
        btn.setPreferredSize(new Dimension(36, 30));
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btn.addActionListener(al);
        return btn;
    }

    // ── Find/Replace Panel ─────────────────────────────────────────────────
    private JPanel buildFindPanel() {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 5));
        p.setBackground(BG_PANEL);
        p.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, BORDER_COLOR));

        findField = styledField("Find…", 20);
        replaceField = styledField("Replace…", 20);

        JButton findNext = miniBtn("▼ Next", e -> findNext(true));
        JButton findPrev = miniBtn("▲ Prev", e -> findNext(false));
        JButton replaceOne = miniBtn("Replace", e -> replaceOne());
        JButton replaceAll = miniBtn("Replace All", e -> replaceAll());
        JButton closeFind = miniBtn("✕", e -> toggleFind());

        p.add(new JLabel("Find:") {
            {
                setForeground(FG_DIM);
                setFont(editorFont.deriveFont(11f));
            }
        });
        p.add(findField);
        p.add(findNext);
        p.add(findPrev);
        p.add(Box.createHorizontalStrut(8));
        p.add(new JLabel("Replace:") {
            {
                setForeground(FG_DIM);
                setFont(editorFont.deriveFont(11f));
            }
        });
        p.add(replaceField);
        p.add(replaceOne);
        p.add(replaceAll);
        p.add(Box.createHorizontalStrut(8));
        p.add(closeFind);

        // Enter key in find field
        findField.addActionListener(e -> findNext(true));

        return p;
    }

    private JTextField styledField(String placeholder, int cols) {
        JTextField f = new JTextField(cols) {
            @Override
            public void paintComponent(Graphics g) {
                super.paintComponent(g);
                if (getText().isEmpty()) {
                    g.setColor(FG_DIM);
                    g.setFont(getFont().deriveFont(Font.ITALIC));
                    g.drawString(placeholder, 6, getHeight() / 2 + g.getFontMetrics().getAscent() / 2 - 1);
                }
            }
        };
        f.setFont(editorFont.deriveFont(12f));
        f.setForeground(FG_MAIN);
        f.setBackground(BG_DARK);
        f.setCaretColor(CARET_COLOR);
        f.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER_COLOR, 1),
                BorderFactory.createEmptyBorder(3, 6, 3, 6)));
        return f;
    }

    private JButton miniBtn(String label, ActionListener al) {
        JButton b = new JButton(label);
        b.setFont(editorFont.deriveFont(Font.PLAIN, 11f));
        b.setForeground(FG_MAIN);
        b.setBackground(new Color(0x25, 0x25, 0x36));
        b.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER_COLOR, 1),
                BorderFactory.createEmptyBorder(3, 8, 3, 8)));
        b.setFocusPainted(false);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.addActionListener(al);
        b.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent e) {
                b.setBackground(new Color(0x35, 0x35, 0x50));
            }

            @Override
            public void mouseExited(MouseEvent e) {
                b.setBackground(new Color(0x25, 0x25, 0x36));
            }
        });
        return b;
    }

    // ── Status Bar ─────────────────────────────────────────────────────────
    private JPanel buildStatusBar() {
        JPanel p = new JPanel(new BorderLayout());
        p.setBackground(BG_STATUS);
        p.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, BORDER_COLOR));
        p.setPreferredSize(new Dimension(0, 24));

        statusLeft = statusLabel("Ln 1, Col 1");
        statusMid = statusLabel("");
        statusRight = statusLabel("UTF-8  |  Plain Text");

        statusLeft.setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 0));
        statusRight.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 12));

        p.add(statusLeft, BorderLayout.WEST);
        p.add(statusMid, BorderLayout.CENTER);
        p.add(statusRight, BorderLayout.EAST);
        return p;
    }

    private JLabel statusLabel(String text) {
        JLabel l = new JLabel(text);
        l.setFont(editorFont.deriveFont(Font.PLAIN, 11f));
        l.setForeground(FG_DIM);
        return l;
    }

    // ── Menu Bar ───────────────────────────────────────────────────────────
    private void buildMenuBar() {
        JMenuBar mb = new JMenuBar();
        mb.setBackground(BG_TOOLBAR);
        mb.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, BORDER_COLOR));

        mb.add(fileMenu());
        mb.add(editMenu());
        mb.add(viewMenu());
        mb.add(formatMenu());
        mb.add(helpMenu());

        setJMenuBar(mb);
    }

    private JMenu fileMenu() {
        JMenu m = menu("File");
        m.add(item("New", "Ctrl+N", e -> newFile()));
        m.add(item("Open…", "Ctrl+O", e -> openFile()));
        m.addSeparator();
        m.add(item("Save", "Ctrl+S", e -> saveFile()));
        m.add(item("Save As…", "Ctrl+Shift+S", e -> saveFileAs()));
        m.addSeparator();
        m.add(item("Print…", "Ctrl+P", e -> printFile()));
        m.addSeparator();
        m.add(item("Exit", "Alt+F4", e -> exitAction()));
        return m;
    }

    private JMenu editMenu() {
        JMenu m = menu("Edit");
        m.add(item("Undo", "Ctrl+Z", e -> undoAction()));
        m.add(item("Redo", "Ctrl+Y", e -> redoAction()));
        m.addSeparator();
        m.add(item("Cut", "Ctrl+X", e -> textArea.cut()));
        m.add(item("Copy", "Ctrl+C", e -> textArea.copy()));
        m.add(item("Paste", "Ctrl+V", e -> textArea.paste()));
        m.add(item("Delete", "Del", e -> deleteSelection()));
        m.addSeparator();
        m.add(item("Select All", "Ctrl+A", e -> textArea.selectAll()));
        m.addSeparator();
        m.add(item("Find/Replace…", "Ctrl+H", e -> toggleFind()));
        m.add(item("Go to Line…", "Ctrl+G", e -> goToLine()));
        m.addSeparator();
        m.add(item("Duplicate Line", "Ctrl+D", e -> duplicateLine()));
        m.add(item("Delete Line", "Ctrl+Shift+K", e -> deleteLine()));
        m.add(item("Move Line Up", "Alt+UP", e -> moveLine(-1)));
        m.add(item("Move Line Down", "Alt+DOWN", e -> moveLine(1)));
        m.addSeparator();
        m.add(item("UPPERCASE", "", e -> changeCase(true)));
        m.add(item("lowercase", "", e -> changeCase(false)));
        m.add(item("Insert Date/Time", "", e -> insertDateTime()));
        return m;
    }

    private JMenu viewMenu() {
        JMenu m = menu("View");
        JCheckBoxMenuItem wrapItem = new JCheckBoxMenuItem("Word Wrap");
        wrapItem.setSelected(wordWrap);
        wrapItem.setAccelerator(KeyStroke.getKeyStroke("ctrl W"));
        styleMenuItem(wrapItem);
        wrapItem.addActionListener(e -> toggleWordWrap());

        JCheckBoxMenuItem lineNumItem = new JCheckBoxMenuItem("Line Numbers");
        lineNumItem.setSelected(showLineNumbers);
        styleMenuItem(lineNumItem);
        lineNumItem.addActionListener(e -> {
            showLineNumbers = !showLineNumbers;
            scrollPane.setRowHeaderView(showLineNumbers ? lineNumberPanel : null);
        });

        m.add(wrapItem);
        m.add(lineNumItem);
        m.addSeparator();
        m.add(item("Zoom In", "Ctrl+PLUS", e -> changeFontSize(2)));
        m.add(item("Zoom Out", "Ctrl+MINUS", e -> changeFontSize(-2)));
        m.add(item("Reset Zoom", "Ctrl+0", e -> resetFontSize()));
        m.addSeparator();
        m.add(item("Toggle Theme", "", e -> toggleTheme()));
        return m;
    }

    private JMenu formatMenu() {
        JMenu m = menu("Format");
        m.add(item("Font…", "", e -> chooseFont()));
        m.addSeparator();
        JMenu tabMenu = menu("Tab Size");
        for (int ts : new int[] { 2, 4, 8 }) {
            final int t = ts;
            tabMenu.add(item(ts + " spaces", "", e -> {
                tabSize = t;
                textArea.setTabSize(t);
            }));
        }
        m.add(tabMenu);
        m.addSeparator();
        m.add(item("Trim Trailing Whitespace", "", e -> trimWhitespace()));
        m.add(item("Sort Lines A→Z", "", e -> sortLines(true)));
        m.add(item("Sort Lines Z→A", "", e -> sortLines(false)));
        return m;
    }

    private JMenu helpMenu() {
        JMenu m = menu("Help");
        m.add(item("Keyboard Shortcuts", "", e -> showShortcuts()));
        m.add(item("About Slick Editor", "", e -> showAbout()));
        return m;
    }

    private JMenu menu(String text) {
        JMenu m = new JMenu(text);
        m.setForeground(FG_MAIN);
        m.setFont(editorFont.deriveFont(Font.PLAIN, 12f));
        m.getPopupMenu().setBackground(BG_PANEL);
        m.getPopupMenu().setBorder(BorderFactory.createLineBorder(BORDER_COLOR));
        return m;
    }

    private JMenuItem item(String label, String accel, ActionListener al) {
        JMenuItem mi = new JMenuItem(label);
        styleMenuItem(mi);
        if (!accel.isEmpty())
            mi.setAccelerator(KeyStroke.getKeyStroke(accel.replace("+", " ")));
        mi.addActionListener(al);
        return mi;
    }

    private void styleMenuItem(JMenuItem mi) {
        mi.setForeground(FG_MAIN);
        mi.setBackground(BG_PANEL);
        mi.setFont(editorFont.deriveFont(Font.PLAIN, 12f));
        mi.setOpaque(true);
    }

    // ── Key Bindings ───────────────────────────────────────────────────────
    private void buildKeyBindings() {
        bind("ctrl N", e -> newFile());
        bind("ctrl O", e -> openFile());
        bind("ctrl S", e -> saveFile());
        bind("ctrl shift S", e -> saveFileAs());
        bind("ctrl Z", e -> undoAction());
        bind("ctrl Y", e -> redoAction());
        bind("ctrl shift Z", e -> redoAction());
        bind("ctrl H", e -> toggleFind());
        bind("ctrl F", e -> toggleFind());
        bind("ctrl G", e -> goToLine());
        bind("ctrl D", e -> duplicateLine());
        bind("ctrl shift K", e -> deleteLine());
        bind("alt UP", e -> moveLine(-1));
        bind("alt DOWN", e -> moveLine(1));
        bind("ctrl EQUALS", e -> changeFontSize(2));
        bind("ctrl MINUS", e -> changeFontSize(-2));
        bind("ctrl 0", e -> resetFontSize());
        bind("ESCAPE", e -> {
            if (findVisible)
                toggleFind();
        });
        bind("F3", e -> findNext(true));
    }

    private void bind(String ks, ActionListener al) {
        KeyStroke k = KeyStroke.getKeyStroke(ks);
        if (k == null)
            return;
        String name = "action_" + ks;
        textArea.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(k, name);
        textArea.getActionMap().put(name, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                al.actionPerformed(e);
            }
        });
    }

    // ── File Actions ───────────────────────────────────────────────────────
    private void newFile() {
        if (!confirmDiscard())
            return;
        textArea.setText("");
        currentFile = null;
        setModified(false);
        setTitle("Slick Editor — Untitled");
        updateStatus();
    }

    private void openFile() {
        if (!confirmDiscard())
            return;
        JFileChooser fc = styledChooser();
        fc.setFileFilter(new FileNameExtensionFilter("Text files (*.txt, *.md, *.csv, *.java, *.json, *.xml)", "txt",
                "md", "csv", "java", "json", "xml", "html", "css", "js", "py", "c", "cpp", "h"));
        if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            try {
                currentFile = fc.getSelectedFile();
                String content = Files.readString(currentFile.toPath());
                undoManager.discardAllEdits();
                textArea.setText(content);
                textArea.setCaretPosition(0);
                setModified(false);
                setTitle("Slick Editor — " + currentFile.getName());
                updateStatus();
            } catch (IOException ex) {
                error("Could not open file:\n" + ex.getMessage());
            }
        }
    }

    private boolean saveFile() {
        if (currentFile == null)
            return saveFileAs();
        return writeTo(currentFile);
    }

    private boolean saveFileAs() {
        JFileChooser fc = styledChooser();
        if (currentFile != null)
            fc.setSelectedFile(currentFile);
        if (fc.showSaveDialog(this) == JFileChooser.APPROVE_OPTION) {
            File f = fc.getSelectedFile();
            if (!f.getName().contains("."))
                f = new File(f.getAbsolutePath() + ".txt");
            return writeTo(f);
        }
        return false;
    }

    private boolean writeTo(File f) {
        try {
            Files.writeString(f.toPath(), textArea.getText());
            currentFile = f;
            setModified(false);
            setTitle("Slick Editor — " + f.getName());
            updateStatus();
            return true;
        } catch (IOException ex) {
            error("Could not save file:\n" + ex.getMessage());
            return false;
        }
    }

    private void printFile() {
        try {
            textArea.print();
        } catch (Exception ex) {
            error("Print failed:\n" + ex.getMessage());
        }
    }

    private void exitAction() {
        if (!confirmDiscard())
            return;
        System.exit(0);
    }

    private boolean confirmDiscard() {
        if (!modified)
            return true;
        int r = JOptionPane.showConfirmDialog(this,
                "You have unsaved changes. Save before closing?",
                "Unsaved Changes", JOptionPane.YES_NO_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE);
        if (r == JOptionPane.YES_OPTION)
            return saveFile();
        return r == JOptionPane.NO_OPTION;
    }

    // ── Edit Actions ───────────────────────────────────────────────────────
    private void undoAction() {
        if (undoManager.canUndo()) {
            undoManager.undo();
            updateStatus();
        }
    }

    private void redoAction() {
        if (undoManager.canRedo()) {
            undoManager.redo();
            updateStatus();
        }
    }

    private void deleteSelection() {
        String sel = textArea.getSelectedText();
        if (sel != null)
            textArea.replaceSelection("");
    }

    private void duplicateLine() {
        try {
            int pos = textArea.getCaretPosition();
            int start = getLineStart(pos);
            int end = getLineEnd(pos);
            String line = textArea.getText(start, end - start);
            textArea.insert("\n" + line, end);
        } catch (BadLocationException ignored) {
        }
    }

    private void deleteLine() {
        try {
            int pos = textArea.getCaretPosition();
            int start = getLineStart(pos);
            int end = getLineEnd(pos);
            if (end < textArea.getDocument().getLength())
                end++;
            textArea.getDocument().remove(start, end - start);
        } catch (BadLocationException ignored) {
        }
    }

    private void moveLine(int dir) {
        try {
            int pos = textArea.getCaretPosition();
            int start = getLineStart(pos);
            int end = getLineEnd(pos);
            String line = textArea.getText(start, end - start);

            if (dir < 0 && start == 0)
                return;
            if (dir > 0 && end == textArea.getDocument().getLength())
                return;

            textArea.getDocument().remove(start, end - start);
            if (dir < 0) {
                int prevEnd = getLineEnd(start - 1);
                int prevStart = getLineStart(prevEnd);
                textArea.insert(line, prevStart);
            } else {
                int nextStart = start; // after deletion
                int nextEnd = getLineEnd(nextStart + 1);
                textArea.insert(line, nextEnd + 1);
            }
        } catch (BadLocationException ignored) {
        }
    }

    private void goToLine() {
        String input = JOptionPane.showInputDialog(this, "Go to line number:", "Go to Line", JOptionPane.PLAIN_MESSAGE);
        if (input == null)
            return;
        try {
            int line = Integer.parseInt(input.trim()) - 1;
            int offset = textArea.getLineStartOffset(line);
            textArea.setCaretPosition(offset);
            textArea.requestFocusInWindow();
        } catch (Exception ex) {
            error("Invalid line number.");
        }
    }

    private void changeCase(boolean upper) {
        String sel = textArea.getSelectedText();
        if (sel == null)
            return;
        textArea.replaceSelection(upper ? sel.toUpperCase() : sel.toLowerCase());
    }

    private void insertDateTime() {
        textArea.insert(new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date()),
                textArea.getCaretPosition());
    }

    // ── Find/Replace ───────────────────────────────────────────────────────
    private void toggleFind() {
        findVisible = !findVisible;
        findPanel.setVisible(findVisible);
        if (findVisible) {
            findField.requestFocusInWindow();
            String sel = textArea.getSelectedText();
            if (sel != null && !sel.isEmpty())
                findField.setText(sel);
        } else {
            textArea.requestFocusInWindow();
        }
    }

    private void findNext(boolean forward) {
        String query = findField.getText();
        if (query.isEmpty())
            return;
        String text = textArea.getText();
        int from = textArea.getCaretPosition();
        if (forward) {
            int idx = text.indexOf(query, from);
            if (idx < 0)
                idx = text.indexOf(query, 0);
            if (idx >= 0) {
                textArea.setSelectionStart(idx);
                textArea.setSelectionEnd(idx + query.length());
                textArea.requestFocusInWindow();
            }
        } else {
            int idx = text.lastIndexOf(query, from - query.length() - 1);
            if (idx < 0)
                idx = text.lastIndexOf(query);
            if (idx >= 0) {
                textArea.setSelectionStart(idx);
                textArea.setSelectionEnd(idx + query.length());
                textArea.requestFocusInWindow();
            }
        }
    }

    private void replaceOne() {
        String q = findField.getText(), r = replaceField.getText();
        if (q.isEmpty())
            return;
        String sel = textArea.getSelectedText();
        if (q.equals(sel)) {
            textArea.replaceSelection(r);
            findNext(true);
        } else
            findNext(true);
    }

    private void replaceAll() {
        String q = findField.getText(), r = replaceField.getText();
        if (q.isEmpty())
            return;
        int count = 0;
        String text = textArea.getText();
        String newText = text.replace(q, r);
        count = (text.length() - newText.replace(r, "").length()) / (q.length() > 0 ? q.length() : 1);
        textArea.setText(newText);
        statusMid.setText("  " + (text.equals(newText) ? "No matches found." : count + " replacement(s) made."));
    }

    // ── Format Actions ─────────────────────────────────────────────────────
    private void toggleWordWrap() {
        wordWrap = !wordWrap;
        textArea.setLineWrap(wordWrap);
        textArea.setWrapStyleWord(wordWrap);
    }

    private void changeFontSize(int delta) {
        fontSize = Math.max(8, Math.min(48, fontSize + delta));
        editorFont = editorFont.deriveFont((float) fontSize);
        textArea.setFont(editorFont);
        lineNumberPanel.setFont(editorFont.deriveFont(Font.PLAIN, fontSize - 1f));
        lineNumberPanel.repaint();
    }

    private void resetFontSize() {
        fontSize = 14;
        editorFont = editorFont.deriveFont((float) fontSize);
        textArea.setFont(editorFont);
        lineNumberPanel.repaint();
    }

    private void chooseFont() {
        String[] fonts = GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames();
        String chosen = (String) JOptionPane.showInputDialog(this, "Select Font:", "Choose Font",
                JOptionPane.PLAIN_MESSAGE, null, fonts, editorFont.getFamily());
        if (chosen != null) {
            editorFont = new Font(chosen, Font.PLAIN, fontSize);
            textArea.setFont(editorFont);
            lineNumberPanel.setFont(editorFont.deriveFont(Font.PLAIN, fontSize - 1f));
            lineNumberPanel.repaint();
        }
    }

    private void trimWhitespace() {
        String[] lines = textArea.getText().split("\n", -1);
        StringBuilder sb = new StringBuilder();
        for (String l : lines)
            sb.append(l.stripTrailing()).append("\n");
        if (sb.length() > 0)
            sb.setLength(sb.length() - 1);
        textArea.setText(sb.toString());
    }

    private void sortLines(boolean asc) {
        String[] lines = textArea.getText().split("\n", -1);
        Arrays.sort(lines, asc ? Comparator.naturalOrder() : Comparator.reverseOrder());
        textArea.setText(String.join("\n", lines));
    }

    private void clearAll() {
        if (JOptionPane.showConfirmDialog(this, "Clear all text?", "Clear",
                JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION) {
            textArea.setText("");
        }
    }

    // ── Theme Toggle ───────────────────────────────────────────────────────
    private void toggleTheme() {
        darkTheme = !darkTheme;
        if (darkTheme) {
            textArea.setBackground(BG_DARK);
            textArea.setForeground(FG_MAIN);
            textArea.setCaretColor(CARET_COLOR);
            scrollPane.getViewport().setBackground(BG_DARK);
        } else {
            Color lb = new Color(0xFA, 0xFA, 0xFA);
            Color lf = new Color(0x24, 0x24, 0x24);
            textArea.setBackground(lb);
            textArea.setForeground(lf);
            textArea.setCaretColor(new Color(0x00, 0x70, 0xD0));
            scrollPane.getViewport().setBackground(lb);
        }
    }

    // ── Help ───────────────────────────────────────────────────────────────
    private void showShortcuts() {
        String[] shortcuts = {
                "Ctrl+N    New File",
                "Ctrl+O    Open File",
                "Ctrl+S    Save",
                "Ctrl+Shift+S  Save As",
                "Ctrl+Z    Undo",
                "Ctrl+Y    Redo",
                "Ctrl+F/H  Find & Replace",
                "Ctrl+G    Go to Line",
                "Ctrl+D    Duplicate Line",
                "Ctrl+Shift+K  Delete Line",
                "Alt+↑/↓   Move Line",
                "Ctrl++/-  Zoom In/Out",
                "Ctrl+0    Reset Zoom",
                "F3        Find Next",
                "ESC       Close Find Bar",
        };
        JTextArea ta = new JTextArea(String.join("\n", shortcuts));
        ta.setFont(editorFont.deriveFont(12f));
        ta.setEditable(false);
        ta.setBackground(BG_DARK);
        ta.setForeground(FG_MAIN);
        JOptionPane.showMessageDialog(this, new JScrollPane(ta), "Keyboard Shortcuts", JOptionPane.PLAIN_MESSAGE);
    }

    private void showAbout() {
        JOptionPane.showMessageDialog(this,
                "Slick Editor v1.0\n\nA sleek, distraction-free text editor\nbuilt with Java Swing.\n\n© 2026",
                "About Slick Editor", JOptionPane.INFORMATION_MESSAGE);
    }

    // ── Helpers ────────────────────────────────────────────────────────────
    private void setModified(boolean val) {
        modified = val;
        String title = "Slick Editor — " + (currentFile != null ? currentFile.getName() : "Untitled");
        setTitle(modified ? title + " •" : title);
    }

    private void updateStatus() {
        try {
            int pos = textArea.getCaretPosition();
            int line = textArea.getLineOfOffset(pos);
            int col = pos - textArea.getLineStartOffset(line);
            int total = textArea.getLineCount();
            int chars = textArea.getDocument().getLength();
            String wordCount = String
                    .valueOf(textArea.getText().trim().isEmpty() ? 0 : textArea.getText().trim().split("\\s+").length);
            statusLeft.setText("  Ln " + (line + 1) + ", Col " + (col + 1) + "  |  Lines: " + total);
            statusRight.setText("Words: " + wordCount + "  |  Chars: " + chars + "  |  UTF-8  ");
        } catch (BadLocationException ignored) {
        }
        lineNumberPanel.repaint();
    }

    private int getLineStart(int pos) throws BadLocationException {
        return textArea.getLineStartOffset(textArea.getLineOfOffset(pos));
    }

    private int getLineEnd(int pos) throws BadLocationException {
        return textArea.getLineEndOffset(textArea.getLineOfOffset(pos)) - 1;
    }

    private void error(String msg) {
        JOptionPane.showMessageDialog(this, msg, "Error", JOptionPane.ERROR_MESSAGE);
    }

    private JFileChooser styledChooser() {
        return new JFileChooser(currentFile != null ? currentFile.getParentFile() : null);
    }

    private void styleScrollBar(JScrollBar sb) {
        sb.setBackground(BG_DARK);
        sb.setForeground(FG_DIM);
        sb.setUI(new javax.swing.plaf.basic.BasicScrollBarUI() {
            @Override
            protected void configureScrollBarColors() {
                thumbColor = new Color(0x40, 0x40, 0x58);
                trackColor = BG_DARK;
                thumbHighlightColor = new Color(0x55, 0x55, 0x70);
            }

            @Override
            protected JButton createDecreaseButton(int o) {
                return zeroBtn();
            }

            @Override
            protected JButton createIncreaseButton(int o) {
                return zeroBtn();
            }

            private JButton zeroBtn() {
                JButton b = new JButton();
                b.setPreferredSize(new Dimension(0, 0));
                return b;
            }
        });
    }

    private void applyGlobalStyle() {
        UIManager.put("OptionPane.background", BG_PANEL);
        UIManager.put("Panel.background", BG_PANEL);
        UIManager.put("OptionPane.messageForeground", FG_MAIN);
        UIManager.put("Button.background", new Color(0x25, 0x25, 0x36));
        UIManager.put("Button.foreground", FG_MAIN);
        UIManager.put("TextField.background", BG_DARK);
        UIManager.put("TextField.foreground", FG_MAIN);
        UIManager.put("TextField.caretForeground", CARET_COLOR);
        UIManager.put("ComboBox.background", BG_DARK);
        UIManager.put("ComboBox.foreground", FG_MAIN);
        UIManager.put("List.background", BG_DARK);
        UIManager.put("List.foreground", FG_MAIN);
        UIManager.put("ScrollPane.background", BG_DARK);
        UIManager.put("FileChooser.background", BG_PANEL);
        UIManager.put("ToolTip.background", BG_PANEL);
        UIManager.put("ToolTip.foreground", FG_MAIN);
        UIManager.put("ToolTip.border", BorderFactory.createLineBorder(BORDER_COLOR));
    }

    // ══════════════════════════════════════════════════════════════════════
    // Line Number Panel
    // ══════════════════════════════════════════════════════════════════════
    static class LineNumberPanel extends JPanel implements DocumentListener, CaretListener {
        private final JTextArea editor;
        private static final int PADDING = 6;

        LineNumberPanel(JTextArea editor) {
            this.editor = editor;
            setOpaque(true);
            editor.getDocument().addDocumentListener(this);
            editor.addCaretListener(this);
        }

        @Override
        public Dimension getPreferredSize() {
            int lines = editor.getLineCount();
            String max = String.valueOf(Math.max(lines, 99));
            int w = getFontMetrics(getFont()).stringWidth(max) + PADDING * 2 + 4;
            return new Dimension(w, editor.getHeight());
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D g2 = (Graphics2D) g;
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_LCD_HRGB);
            g2.setColor(BG_GUTTER);
            g2.fillRect(0, 0, getWidth(), getHeight());
            g2.setColor(BORDER_COLOR);
            g2.drawLine(getWidth() - 1, 0, getWidth() - 1, getHeight());

            Font f = editor.getFont();
            if (f != null)
                setFont(f.deriveFont(Font.PLAIN, f.getSize() - 1f));

            FontMetrics fm = g2.getFontMetrics(getFont());
            int lineHeight = fm.getHeight();
            Rectangle clip = g2.getClipBounds();
            int firstLine = clip.y / lineHeight;
            int lastLine = (clip.y + clip.height) / lineHeight + 1;

            int totalLines = editor.getLineCount();
            int currentLine = 0;
            try {
                currentLine = editor.getLineOfOffset(editor.getCaretPosition());
            } catch (BadLocationException ignored) {
            }

            for (int i = firstLine; i < Math.min(lastLine, totalLines); i++) {
                boolean isCurrent = (i == currentLine);
                g2.setColor(isCurrent ? ACCENT : FG_DIM);
                if (isCurrent)
                    g2.setFont(getFont().deriveFont(Font.BOLD));
                else
                    g2.setFont(getFont());
                String num = String.valueOf(i + 1);
                int x = getWidth() - PADDING - fm.stringWidth(num) - 2;
                int y = i * lineHeight + fm.getAscent() + 4;
                g2.drawString(num, x, y);
            }
        }

        @Override
        public void insertUpdate(DocumentEvent e) {
            repaint();
        }

        @Override
        public void removeUpdate(DocumentEvent e) {
            repaint();
        }

        @Override
        public void changedUpdate(DocumentEvent e) {
            repaint();
        }

        @Override
        public void caretUpdate(CaretEvent e) {
            repaint();
        }
    }
}
