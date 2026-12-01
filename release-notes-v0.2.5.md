## What's new in v0.2.5

REXOR gets a sharper identity, a cleaner command experience, and proper release builds for every platform.

### Highlights

- **Command autocomplete** — press `Ctrl+/`, start typing, and matching commands appear right under the field. `↑/↓` to pick, `Enter` to complete the selection, `Tab` to grab the first match.
- **Light and dark themes** — switch instantly with `light` and `dark`. The whole window follows the palette, including the command field and suggestions.
- **Logo toggle** — `logo` shows or hides the animated corner logo.
- **Fresh README and branding** — clearer copy, better structure, and a tagline that matches what REXOR actually does now: research that pushes back, file work that stays in bounds.
- **Release builds** — every release now ships as a JAR, a Linux AppImage, and a Windows installer.

### Commands

`work`, `research`, `files`, `read <file>`, `save [file]`, `key`, `light`, `dark`, `logo`, `clear`, `help`, `quit`

### Downloads

| Build | File | Needs Java? |
| --- | --- | :---: |
| Any OS | `rexor-0.2.5.jar` | Java 17+ |
| Linux | `REXOR-0.2.5-x86_64.AppImage` | No |
| Windows | `REXOR-0.2.5.exe` | No |

### Notes

- The File agent stays sandboxed to `rexor-workspace/`.
- `api-key.txt` is read from the folder REXOR is started in.
