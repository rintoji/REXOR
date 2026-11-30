import java.nio.file.Path;

public class CollaborationManager {
    /** Lets the window show what the agents are doing while they work. */
    public interface Progress {
        void report(String message);
    }

    private static final int MAX_ROUNDS = 3;

    /** The only folder the file agent may touch. */
    public static final String WORKSPACE = "rexor-workspace";

    private final AIService ai;
    private final ResearcherAgent researcher;
    private final ReviewerAgent reviewer;
    private final FileAgent fileAgent;
    private String answer = "";

    public CollaborationManager() {
        this.ai = new AIService();
        this.researcher = new ResearcherAgent(ai);
        this.reviewer = new ReviewerAgent(ai);
        this.fileAgent = new FileAgent(ai, Path.of(WORKSPACE));
    }

    /** Used by the window after the user pastes a key with /key. */
    public void setApiKey(String key) {
        ai.setApiKey(key);
    }

    public boolean hasApiKey() {
        return ai.hasKey();
    }

    /** Research, review, refine — and return the best answer. */
    public String startProcess(Task task) {
        return startProcess(task, message -> { });
    }

    /** Same loop, but reports progress so a GUI can update itself. */
    public String startProcess(Task task, Progress progress) {
        if (task == null || task.text == null || task.text.isBlank()) {
            throw new IllegalArgumentException("The task is empty.");
        }
        Progress notes = progress == null ? message -> { } : progress;

        Review review = new Review();
        answer = "";

        for (int round = 1; round <= MAX_ROUNDS; round++) {
            System.out.println("\n--- Round " + round + " ---");

            notes.report("Round " + round + " — researching");
            answer = researcher.research(task, review);
            System.out.println("RESEARCHER:\n" + answer);

            notes.report("Round " + round + " — reviewing");
            reviewer.review(task, review, answer);
            System.out.println("REVIEW: " + review.score + "/100, approved=" + review.approved);

            if (review.approved) {
                notes.report("Approved (" + review.score + "/100)");
                return answer;
            }

            System.out.println("FEEDBACK:\n" + review.feedback);
            notes.report("Rejected (" + review.score + "/100) — improving");
        }

        notes.report("Stopped after " + MAX_ROUNDS + " rounds");
        return answer;
    }

    /** The answer produced by the last run. */
    public String getAnswer() {
        return answer;
    }

    /** The third agent: read and write files inside the workspace. */
    public String workInFiles(String instruction, Progress progress) {
        if (instruction == null || instruction.isBlank()) {
            throw new IllegalArgumentException("The file request is empty.");
        }
        return fileAgent.work(instruction, progress == null ? message -> { } : progress);
    }

    /** Lists the workspace (used by the "files" command). */
    public String listFiles() {
        return fileAgent.list();
    }

    /** Reads one workspace file (used by the "read" command). */
    public String readFile(String name) {
        return fileAgent.read(name);
    }

    /** Saves the last research answer into the workspace (agents working together). */
    public String saveAnswer(String name) {
        if (answer == null || answer.isBlank()) {
            throw new IllegalStateException("No research answer to save yet.");
        }
        Path file = fileAgent.write(name, answer + "\n");
        fileAgent.focus(name);   // so the agent can see what was just saved
        return "Saved the last answer to " + file.toString().replace('\\', '/') + ".";
    }

    /** Lets the next file-agent request see this file in full (the "read" command). */
    public boolean focusFile(String name) {
        return fileAgent.focus(name);
    }

    /** Absolute-ish path shown to the user. */
    public String workspacePath() {
        return fileAgent.root().toAbsolutePath().normalize().toString();
    }
}
