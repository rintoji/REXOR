import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class ReviewerAgent extends Agent {
    private static final int PASS_SCORE = 80;

    ReviewerAgent(AIService service) {
        super(service, "You are a strict reviewer. Reply with exactly three lines, no other text, "
                + "no markdown:\n"
                + "SCORE: a number from 0 to 100\n"
                + "APPROVED: true or false\n"
                + "FEEDBACK: what to improve, or 'none' if approved");
    }

    public Review review(Task task, Review review, String answer) {
        String prompt = "Task: " + task.text
                + "\n\nAnswer to review:\n" + answer
                + "\n\nReview it using the three-line format.";

        String text = ask(prompt);

        review.score = parseScore(text);
        review.approved = isApproved(value(text, "APPROVED")) && review.score >= PASS_SCORE;

        String feedback = value(text, "FEEDBACK");
        if (isNone(feedback)) feedback = "";
        // If the model ignored the format, keep its whole reply so the researcher
        // still gets something useful to work with.
        review.feedback = (feedback.isEmpty() && !review.approved) ? text.trim() : feedback;
        return review;
    }

    /** Reads a 0-100 score even when the model wraps it in **bold**, "85/100" or "85%". */
    private static int parseScore(String text) {
        Matcher m = Pattern.compile("(?i)SCORE\\s*[:=]?\\s*[^0-9\\n]{0,6}(\\d{1,3})").matcher(text);
        if (m.find()) return clamp(Integer.parseInt(m.group(1)));

        m = Pattern.compile("(\\d{1,3})\\s*(?:/\\s*100|%)").matcher(text);
        if (m.find()) return clamp(Integer.parseInt(m.group(1)));

        return 0;
    }

    /** Reads the value after a label like "SCORE:" from any line, markdown or not. */
    private static String value(String text, String label) {
        Pattern line = Pattern.compile(
                "(?im)^\\s*[*_`#>\\-\\s]*" + label + "\\s*[*_`]*\\s*:?\\s*(.*?)\\s*$");
        Matcher m = line.matcher(text);
        if (m.find()) return clean(m.group(1));

        Pattern inline = Pattern.compile("(?i)" + label + "\\s*:?\\s*([^\\n,;]+)");
        m = inline.matcher(text);
        return m.find() ? clean(m.group(1)) : "";
    }

    private static String clean(String s) {
        return s.replaceAll("^[*_`\\s]+", "").replaceAll("[*_`\\s]+$", "").trim();
    }

    private static boolean isApproved(String value) {
        String s = clean(value).toLowerCase();
        return s.startsWith("true") || s.startsWith("yes")
                || s.startsWith("approv") || s.startsWith("pass");
    }

    private static boolean isNone(String value) {
        String s = value.toLowerCase();
        return s.isEmpty() || s.equals("none") || s.equals("n/a") || s.equals("na")
                || s.equals("nothing") || s.equals("-");
    }

    private static int clamp(int score) {
        return Math.max(0, Math.min(100, score));
    }
}
