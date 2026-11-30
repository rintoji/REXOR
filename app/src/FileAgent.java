import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * The third REXOR agent: it can look around, read, and write files, but only
 * inside one small workspace folder. Everything is resolved and checked before
 * it touches the disk, so a path like "../secret" is refused.
 */
public class FileAgent extends Agent {
    private static final int LIST_LIMIT = 200;
    private static final int FILE_LIMIT = 200_000;
    private static final int SNAPSHOT_CHARS = 12_000;
    private static final int SNAPSHOT_FILE_CHARS = 4_000;
    private static final String OPEN = "@@FILE ";
    private static final String CLOSE = "@@END";

    private final Path root;
    private String focus;   // file the user asked the agent to look at

    FileAgent(AIService service, Path root) {
        super(service, """
                You are REXOR's file agent. You work only inside the small workspace
                folder you are shown (never outside it).
                You can read the folder snapshot you are given and you may create or
                overwrite files.
                To create or change a file, write one block per file, exactly:

                @@FILE relative/path
                the complete new content
                @@END

                You may use several blocks. Use relative paths only, never absolute
                paths and never "..". After the blocks, add one short sentence saying
                what you did. If no file change is needed, just answer normally.""");
        this.root = root.normalize();
    }

    /** The folder this agent is allowed to touch. Created on first use. */
    public Path root() {
        ensureRoot();
        return root;
    }

    /** Flat list of the workspace, for the "files" command. */
    public String list() {
        ensureRoot();
        try (Stream<Path> walk = Files.walk(root, 4)) {
            List<String> lines = walk
                    .filter(path -> !path.equals(root))
                    .sorted()
                    .limit(LIST_LIMIT)
                    .map(path -> {
                        String name = root.relativize(path).toString().replace('\\', '/');
                        return Files.isDirectory(path) ? name + "/" : name;
                    })
                    .toList();

            if (lines.isEmpty()) return "Workspace \"" + root + "\" is empty.";
            return "Workspace \"" + root + "\":\n" + String.join("\n", lines);
        } catch (IOException e) {
            throw new IllegalStateException("Could not list the workspace: " + e.getMessage(), e);
        }
    }

    /** Shows one file, for the "read" command. */
    public String read(String name) {
        ensureRoot();
        Path file = resolve(name);
        if (!Files.exists(file)) return "No such file in the workspace: " + name;
        if (Files.isDirectory(file)) return list();

        try {
            long size = Files.size(file);
            if (size > FILE_LIMIT) {
                return "File is too big to show (" + size + " bytes): " + name;
            }
            return "--- " + name + " ---\n" + Files.readString(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("Could not read " + name + ": " + e.getMessage(), e);
        }
    }

    /** Writes a file inside the workspace, creating folders as needed. */
    public Path write(String name, String content) {
        ensureRoot();
        Path file = resolve(name);
        try {
            if (file.getParent() != null) Files.createDirectories(file.getParent());
            Files.writeString(file, content, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
            return file;
        } catch (IOException e) {
            throw new IllegalStateException("Could not write " + name + ": " + e.getMessage(), e);
        }
    }

    /** Remembers a file so the next "work" request includes it in full. */
    public boolean focus(String name) {
        ensureRoot();
        try {
            Path file = resolve(name);
            if (!Files.isRegularFile(file)) return false;
            focus = root.relativize(file).toString().replace('\\', '/');
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * Asks the AI to do something with the workspace and applies any @@FILE
     * blocks it returns.
     */
    public String work(String instruction, CollaborationManager.Progress progress) {
        ensureRoot();

        progress.report("Reading the workspace");
        String snapshot = snapshot();

        StringBuilder prompt = new StringBuilder();
        prompt.append("Request: ").append(instruction).append('\n');
        if (focus != null) {
            try {
                prompt.append("\nThe user asked you to look at \"")
                        .append(focus).append("\". Its current content:\n")
                        .append(read(focus)).append('\n');
            } catch (RuntimeException ignored) {
                // The focused file may have been removed; the snapshot still helps.
            }
        }
        prompt.append("\nWorkspace \"").append(root).append("\" contents:\n").append(snapshot)
                .append("\nReply now. Use @@FILE blocks only for files you want to create or change.");

        progress.report("Asking the file agent");
        String reply = ask(prompt.toString());

        progress.report("Applying changes");
        return apply(reply);
    }

    /** Turns the reply's @@FILE blocks into real files and returns a summary. */
    private String apply(String reply) {
        List<String> written = new ArrayList<>();
        int position = 0;

        while (true) {
            int start = reply.indexOf(OPEN, position);
            if (start < 0) break;

            int lineEnd = reply.indexOf('\n', start);
            if (lineEnd < 0) break;

            String name = reply.substring(start + OPEN.length(), lineEnd).trim();
            if (name.startsWith(":")) name = name.substring(1).trim();
            name = name.replace("`", "").trim();   // models like to add backticks
            int end = reply.indexOf(CLOSE, lineEnd);
            if (end < 0) break;

            String content = reply.substring(lineEnd + 1, end);
            try {
                Path file = write(name, content);
                written.add(root.relativize(file).toString().replace('\\', '/'));
            } catch (RuntimeException e) {
                written.add("! " + name + " (" + e.getMessage() + ")");
            }
            position = end + CLOSE.length();
        }

        String text = reply.replaceAll("(?s)@@FILE .*?@@END", "").trim();
        if (written.isEmpty()) {
            return text.isEmpty() ? "No files changed." : text + "\n\n(No files changed.)";
        }
        return "Wrote " + String.join(", ", written) + ".\n\n" + text;
    }

    /** What the model gets to see: the file list plus a little of each text file. */
    private String snapshot() {
        List<Path> files;
        try (Stream<Path> walk = Files.walk(root)) {
            files = walk.filter(Files::isRegularFile).sorted().limit(50).toList();
        } catch (IOException e) {
            return "(could not list: " + e.getMessage() + ")";
        }
        if (files.isEmpty()) return "(empty)";

        StringBuilder out = new StringBuilder();
        int budget = SNAPSHOT_CHARS;
        for (Path file : files) {
            String name = root.relativize(file).toString().replace('\\', '/');
            long size;
            try {
                size = Files.size(file);
            } catch (IOException e) {
                size = -1;
            }
            out.append("- ").append(name).append(" (").append(size).append(" bytes)\n");

            if (budget > 0 && size >= 0 && size <= SNAPSHOT_FILE_CHARS && looksText(file)) {
                try {
                    String text = Files.readString(file, StandardCharsets.UTF_8);
                    out.append("```\n").append(text).append("\n```\n");
                    budget -= text.length();
                } catch (IOException | RuntimeException ignored) {
                    // Binary or unreadable: the listing is still useful.
                }
            }
        }
        return out.toString();
    }

    private static boolean looksText(Path file) {
        String name = file.getFileName().toString().toLowerCase();
        return !name.matches(".*\\.(png|jpg|jpeg|gif|webp|bmp|ico|pdf|zip|jar|class|"
                + "mp3|mp4|wav|ogg|bin|exe|dll|so)$");
    }

    /** Resolves a relative name and refuses anything outside the workspace. */
    private Path resolve(String name) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Empty file name.");
        }
        Path target = root.resolve(name).normalize();
        if (!target.startsWith(root)) {
            throw new IllegalArgumentException("Outside the workspace: " + name);
        }
        try {
            if (Files.exists(target) && !target.toRealPath().startsWith(root.toRealPath())) {
                throw new IllegalArgumentException("Outside the workspace: " + name);
            }
        } catch (IOException e) {
            throw new IllegalStateException("Could not check " + name + ": " + e.getMessage(), e);
        }
        return target;
    }

    private void ensureRoot() {
        try {
            Files.createDirectories(root);
        } catch (IOException e) {
            throw new IllegalStateException("Could not create the workspace: " + e.getMessage(), e);
        }
    }
}
