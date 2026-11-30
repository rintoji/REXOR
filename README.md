<div align="center">

<img src="docs/REXOR.Dark_gray.png" alt="REXOR Logo" width="280">

# REXOR
### Two Minds. One Better Result.

</div>

REXOR is a tiny example of three AI agents working together. Two of them
research and review an answer; the third can read and write files inside a
small sandbox folder. The writer tries again if the review is not good enough.

## How it works

1. **Researcher** writes an answer to your task.
2. **Reviewer** replies with three lines: a score, approval, and feedback.
3. If rejected, the Researcher improves the answer using that feedback.
4. Stops when approved, or after 3 rounds.

The **File agent** is separate: type `work` to switch the input to file work.
It sees the `rexor-workspace/` folder, reads what is there, and can create or
overwrite files. It is not allowed to leave that folder.

```text
Task -> Researcher -> Reviewer -> approved? -> Result
                          |
                          +-- no -> feedback -> Researcher again

work -> File agent -> read snapshot -> @@FILE blocks -> written files
```

## Files

| File | Job |
| --- | --- |
| `Main.java` | Starts the window, or the terminal with `--terminal` |
| `Graphics.java` | The window: chat area, input box, status line, Ctrl+/ commands |
| `CollaborationManager.java` | Runs the research → review → refine loop |
| `Agent.java` | Shared code for all three agents |
| `ResearcherAgent.java` | Writes and improves the answer |
| `ReviewerAgent.java` | Scores the answer and gives feedback |
| `FileAgent.java` | Reads and writes files inside `rexor-workspace/` |
| `Review.java`, `Task.java` | Simple data holders |
| `AIService.java` | The only class that talks to the AI |

## Using the window

`java -jar rexor-0.1.0.jar` opens the chat window. Type a task and press
**Enter**. The answer streams into the chat while the status line shows which
round is running (research → review).

Press **Ctrl+/** to open a command field in the centre of the window. It shares
the dark theme:

| Command | What it does |
| --- | --- |
| `work` | Switch the input to the file agent |
| `work <request>` | Ask the file agent once |
| `research` | Switch the input back to questions |
| `files` | List `rexor-workspace/` |
| `read <file>` | Show a workspace file and let the agent see it |
| `save <file>` | Save the last research answer into the workspace |
| `save` | Save it as `answer.txt` |
| `key` | Open the key field and save an OpenRouter key |
| `key <your-key>` | Save the key directly |
| `clear` | Clear the chat |
| `quit` | Close REXOR |
| `help` | List the commands |

Commands are typed without a leading slash. The field only accepts commands —
it never sends text as a task. Press **Esc** to close it. If no key is saved
yet, REXOR shows the same field in key mode and runs your task once the key is
saved.

### File mode

`rexor-workspace/` is created the first time the file agent is used, next to
the JAR. It is gitignored. The agent can:

- list and read files it is shown,
- create files and folders,
- overwrite files.

Every path is resolved against the workspace, and `..`, absolute paths, and
symlinks that point outside it are refused. For example:

```text
you: make a small todo.txt with three items
REXOR: Wrote todo.txt.
       ...
```

You can also inspect the folder without the AI: `files` and `read todo.txt`.
`save notes.txt` writes the last research answer into the workspace, so the
two sides of REXOR can hand work to each other. `read notes.txt` shows that
file and also lets the file agent see it in full on its next request — no
paths, just the file name inside `rexor-workspace/`.

Prefer the console? Run `java -jar rexor-0.1.0.jar --terminal`.

## Architecture Overview

```mermaid
classDiagram
    class Main {
        +main(String[] args)
        +terminal()
    }

    class Graphics {
        +Graphics(CollaborationManager manager)
    }

    class CollaborationManager {
        -ResearcherAgent researcher
        -ReviewerAgent reviewer
        -FileAgent fileAgent
        -int MAX_ROUNDS
        +startProcess(Task task) String
        +workInFiles(String instruction, Progress progress) String
    }

    class Agent {
        <<abstract>>
        #AIService service
        #String duty
        #ask(String prompt) String
    }

    class ResearcherAgent {
        +research(Task task, Review review) String
    }

    class ReviewerAgent {
        +review(Task task, Review review, String answer) Review
    }

    class FileAgent {
        -Path root
        +list() String
        +read(String name) String
        +write(String name, String content) Path
        +work(String instruction, Progress progress) String
    }

    class AIService {
        -HttpClient client
        -String apiKey
        -String BASE_URL
        -String MODEL
        +generate(String systemPrompt, String userPrompt) String
    }

    class Task {
        +String text
    }

    class Review {
        +int score
        +boolean approved
        +String feedback
    }

    Main --> CollaborationManager
    Main --> Graphics
    Graphics --> CollaborationManager
    CollaborationManager *-- ResearcherAgent
    CollaborationManager *-- ReviewerAgent
    CollaborationManager *-- FileAgent
    ResearcherAgent --|> Agent
    ReviewerAgent --|> Agent
    FileAgent --|> Agent
    Agent --> AIService
    CollaborationManager ..> Task
    ResearcherAgent ..> Review
    ReviewerAgent ..> Review
    FileAgent ..> Path
```

## Read the code in this order

1. `Main.java` — where the program starts
2. `CollaborationManager.java` — the whole idea of REXOR in one loop
3. `ResearcherAgent.java` and `ReviewerAgent.java` — the two writing agents
4. `FileAgent.java` — the third agent, the only one that touches the disk
5. `AIService.java` — the one class that makes an HTTP request

No frameworks, no external libraries, no build tool, no environment variables.

## Setup

REXOR uses OpenRouter's free model, so no payment is needed.

1. Create a key at https://openrouter.ai/keys (starts with `sk-or-v1-`).
2. Run `java -jar rexor-0.1.0.jar` from the folder that has the JAR. On the
   first run REXOR asks for the key and saves it to `api-key.txt` (gitignored),
   so you are asked only once.
3. To skip the prompt, paste the key into `api-key.txt` yourself before starting.

The JAR reads `api-key.txt` from the folder you run it in.

No JAR? Build it from source:

```bash
javac -d out app/src/*.java
jar --create --file rexor-0.1.0.jar --main-class Main -C out .
java -jar rexor-0.1.0.jar
```

Or just click **Run** in IntelliJ. Set the run configuration's working
directory to the project root (the folder with `api-key.txt` and `docs/`),
otherwise REXOR asks for the key again and skips the logo.

The free tier allows about 50 requests/day, roughly 8 tasks.

## Using another AI

Edit the two constants at the top of `AIService.java`:

```java
private static final String BASE_URL = "https://api.openai.com/v1";
private static final String MODEL = "gpt-4o-mini";
```

Then put an OpenAI key in `api-key.txt` instead.
