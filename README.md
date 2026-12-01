<div align="center">

<img src="docs/REXOR.Dark_gray.png" alt="REXOR" width="200">

# REXOR

**Research that pushes back. File work that stays in bounds.**

[![Latest release](https://img.shields.io/github/v/release/rintoji/REXOR?style=flat-square&color=1F6FEB&label=release)](https://github.com/rintoji/REXOR/releases/latest)
[![Java 17+](https://img.shields.io/badge/Java-17%2B-ED8B00?style=flat-square&logo=openjdk&logoColor=white)](#build-from-source)
[![MIT license](https://img.shields.io/badge/license-MIT-3DA639?style=flat-square)](LICENSE)

[Download](#download) · [Demos](#demos) · [Commands](#commands) · [File mode](#file-mode) · [How it works](#how-it-works) · [Build](#build-from-source)

</div>

---

REXOR is a small, dependency-free desktop app where AI agents collaborate instead of guessing alone.
A **Researcher** drafts, a **Reviewer** pushes back with a score and feedback, and a **File agent** turns answers into real files inside a locked-down workspace.

No frameworks, no build tool, no external libraries. Just Java and one free
OpenRouter key.

## Download

Grab the latest build from the [releases page](https://github.com/rintoji/REXOR/releases/latest):

| Build | File | Needs Java? |
| --- | --- | :---: |
| Any OS | `rexor-0.2.5.jar` | Yes — Java 17+ |
| Linux | `REXOR-0.2.5-x86_64.AppImage` | No |
| Windows | `REXOR-0.2.5.exe` | No |

The AppImage and the Windows installer bundle their own runtime. The JAR is the
smallest download and runs anywhere Java is installed.

## Quick start

1. Create a free key at [openrouter.ai/keys](https://openrouter.ai/keys) — it
   starts with `sk-or-v1-`.
2. Start REXOR:

   ```bash
   java -jar rexor-0.2.5.jar
   ```

   AppImage: `chmod +x REXOR-0.2.5-x86_64.AppImage && ./REXOR-0.2.5-x86_64.AppImage`  
   Windows: run `REXOR-0.2.5.exe` and follow the installer.

3. Type a task and press **Enter**. On first run REXOR asks for the key,
   saves it to `api-key.txt`, and starts working.

The key file is read from the folder REXOR is started in. Launching the AppImage
or installed app from a menu usually starts in your home folder, so
`api-key.txt` lands there.

## What it does

- **Research loop** — the Researcher answers, the Reviewer scores it, and the
  Researcher improves it until it is approved (up to 3 rounds).
- **File agent** — switches the input to real file work inside
  `rexor-workspace/`, with path-escape checks in code.
- **Command field** — press **Ctrl+/** for a centred, themed command box with
  live autocomplete.
- **Two themes** — start dark, switch with `light`, return with `dark`.
- **Animated logo** — softly fades through every logo in `docs/`, with a
  `logo` command to show or hide it.
- **Friendly first run** — no popups; the key is entered inside the window.

## Demos

Each clip plays inline with pause and seek controls.

### 01 · Work agent · `0:22`

https://github.com/user-attachments/assets/57dd8ecb-7923-4150-a1a8-67a8d5260ae3

The File agent reads and writes files inside `rexor-workspace/`.

---

### 02 · Research agent · `0:19`

https://github.com/user-attachments/assets/020a4c78-3ac7-435f-a1c2-62a1fa0fc2a1

The Researcher drafts an answer, the Reviewer challenges it, and they refine it.

---

### 03 · Light / dark mode · `0:08`

https://github.com/user-attachments/assets/563ab101-fa65-435b-ada1-01f1da92dc55

Switch the whole window theme with the `light` and `dark` commands.

## How it works

```text
Task ──▶ Researcher ──▶ Reviewer ──▶ approved? ──▶ Result
                           │
                           └── no ──▶ feedback ──▶ Researcher again

work ──▶ File agent ──▶ workspace snapshot ──▶ @@FILE blocks ──▶ files
```

The three agents share one `AIService`; only the File agent touches the disk.

## Commands

Press **Ctrl+/** in the window. Commands are bare words — no leading slash. The
field only runs commands; it never sends text as a task. **Esc** closes it.

| Command | What it does |
| --- | --- |
| `work` | Switch the input to the File agent |
| `work <request>` | Ask the File agent once |
| `research` | Switch back to questions |
| `files` | List `rexor-workspace/` |
| `read <file>` | Show a workspace file and let the agent see it |
| `save <file>` | Save the last research answer into the workspace |
| `save` | Save it as `answer.txt` |
| `key` | Open the key field |
| `key <your-key>` | Save the key directly |
| `light` / `dark` | Switch theme |
| `logo` | Show or hide the animated logo |
| `clear` | Clear the chat |
| `help` | List the commands |
| `quit` | Close REXOR |

**Autocomplete:** start typing and matching commands appear under the field.
`↑`/`↓` move the highlight, **Enter** completes it, **Tab** always completes the
first match, and clicking a row also completes it. Enter on a full command name
runs it immediately.

## File mode

`rexor-workspace/` is created the first time you use `work`, `files`, `read`, or
`save`. It lives next to wherever REXOR was started. The File agent can:

- list and read the workspace,
- create files and folders,
- overwrite files.

Every path is resolved against the workspace. `..`, absolute paths, and symlinks
that point outside it are refused in code — not by asking the model nicely.

```text
you:    make a small todo.txt with three items
REXOR:  Wrote todo.txt.
```

`save notes.txt` hands the last research answer to the File agent.
`read notes.txt` shows a file and includes it in full in the agent's next
request. Both take a plain name inside the workspace.

## Build from source

Requires JDK 17 or newer.

```bash
javac -Xlint:all -d out app/src/*.java
jar --create --file rexor-0.2.5.jar --main-class Main -C out .
java -jar rexor-0.2.5.jar
```

Console mode:

```bash
java -jar rexor-0.2.5.jar --terminal
java -jar rexor-0.2.5.jar --help
```

Run from IntelliJ: set the run configuration's working directory to the project
root, so REXOR finds `api-key.txt` and `docs/`.

### Installers

The [release workflow](.github/workflows/release.yml) builds all three artifacts
on every `v*` tag:

- JAR — plain `javac` + `jar`
- AppImage — `jpackage` app-image + `appimagetool`
- Windows `.exe` — `jpackage` with WiX

## Project layout

| File | Job |
| --- | --- |
| `Main.java` | Starts the window, or the terminal with `--terminal` |
| `Graphics.java` | Window, themes, animated logo, command field, autocomplete |
| `CollaborationManager.java` | Research → review → refine loop and file work |
| `Agent.java` | Shared base for all three agents |
| `ResearcherAgent.java` | Writes and improves the answer |
| `ReviewerAgent.java` | Scores the answer and gives feedback |
| `FileAgent.java` | Reads and writes inside `rexor-workspace/` |
| `AIService.java` | The only class that makes an HTTP request |
| `Review.java`, `Task.java` | Small data holders |
| `packaging/` | App icons for the AppImage and Windows installer |

## Architecture

```mermaid
classDiagram
    class Main {
        +main(String[] args)
        +terminal()
    }

    class Graphics {
        -boolean fileMode
        -Palette palette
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
        -String focus
        +list() String
        +read(String name) String
        +write(String name, String content) Path
        +work(String instruction, Progress progress) String
    }

    class AIService {
        -HttpClient client
        -String apiKey
        +generate(String systemPrompt, String userPrompt) String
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
```

**Read the code in this order:** `Main` → `CollaborationManager` →
`ResearcherAgent` / `ReviewerAgent` → `FileAgent` → `AIService` → `Graphics`.

## Using another AI

Change the two constants at the top of `AIService.java`:

```java
private static final String BASE_URL = "https://api.openai.com/v1";
private static final String MODEL = "gpt-4o-mini";
```

Then put an OpenAI key in `api-key.txt`.

## Notes

- The free OpenRouter tier allows roughly 50 requests a day — about 8 tasks.
- `api-key.txt` and `rexor-workspace/` are gitignored.
- The File agent has no delete or rename command yet, on purpose.

## License

[MIT](LICENSE) © 2026 rintoji
