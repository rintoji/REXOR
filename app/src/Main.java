import java.io.IOException;
import java.util.Scanner;
import javax.swing.SwingUtilities;

class Main {
    public static void main(String[] args) {
        if (args.length > 0) {
            String option = args[0].toLowerCase();
            if (option.equals("--terminal") || option.equals("-t")) {
                terminal();
                return;
            }
            if (option.equals("--help") || option.equals("-h")) {
                printHelp();
                return;
            }
            System.err.println("Unknown option: " + args[0]);
            printHelp();
            return;
        }

        // The window and every Swing change must be created on the EDT.
        SwingUtilities.invokeLater(() -> {
            CollaborationManager manager = new CollaborationManager();
            new Graphics(manager);
        });
    }

    private static void printHelp() {
        System.out.println("""
                REXOR — Better answers. Real file work.

                  java -jar rexor-0.2.5.jar             open the window (default)
                  java -jar rexor-0.2.5.jar --terminal  use the text console
                  java -jar rexor-0.2.5.jar --help      show this help

                The API key is read from api-key.txt. If it is missing, REXOR asks
                for it once and saves it.

                Inside the window: Enter sends a task, Ctrl+/ opens commands
                (work, research, files, read, save, key, light, dark, logo, clear,
                help, quit).
                Type "work" to switch to the file agent, which edits only
                inside the rexor-workspace/ folder. "save <file>" writes the
                last research answer there, and "read <file>" shows it and
                lets the file agent see it.""");
    }

    public static void terminal() {
        System.out.println("REXOR — Better answers. Real file work.");

        Scanner scanner = new Scanner(System.in);
        if (!ensureApiKey(scanner)) return;

        CollaborationManager manager = new CollaborationManager();

        while (true) {
            System.out.print("\nTask (or 'x' to quit): ");
            if (!scanner.hasNextLine()) break;
            String input = scanner.nextLine().trim();

            if (input.isEmpty()) continue;
            if (input.equalsIgnoreCase("x")) {
                System.out.println("Done!");
                break;
            }

            try {
                System.out.println("\nFINAL RESULT:\n" + manager.startProcess(new Task(input)));
            } catch (RuntimeException e) {
                System.out.println("Error: " + e.getMessage());
            }
        }
    }

    /** Asks for the key only when api-key.txt is missing or empty, then saves it. */
    private static boolean ensureApiKey(Scanner scanner) {
        if (AIService.hasApiKey()) return true;

        System.out.println("No API key found.");
        while (true) {
            System.out.print("Paste your OpenRouter key (sk-or-v1-...): ");
            if (!scanner.hasNextLine()) return false;
            String key = scanner.nextLine().trim();
            if (key.isEmpty()) {
                System.out.println("The key can't be empty. Try again.");
                continue;
            }

            try {
                AIService.saveKey(key);
                System.out.println("Saved to " + AIService.KEY_FILE + " - you won't be asked again.");
                return true;
            } catch (IOException e) {
                System.out.println("Could not save " + AIService.KEY_FILE + ": " + e.getMessage());
                return false;
            }
        }
    }
}
