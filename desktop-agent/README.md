# SynaptiX Desktop Agent (Java)

A standalone Java Swing app with a ChatGPT-style chat UI. Type a task and the
agent executes it on your machine — open apps, open websites, search Google,
and so on.

## Run

Double-click `run.bat`, or from a terminal:

```powershell
.\run.bat
```

It compiles `SynaptixAgent.java` the first time, then launches the UI.

## What it understands

- `open chrome` / `launch notepad` / `start calculator` / `open vscode`
  (chrome, firefox, edge, notepad, calc, paint, explorer, cmd, powershell,
  task manager, word, excel, powerpoint, outlook, spotify, vs code…)
- `search cats on google` / `google python tutorials` / `look up weather`
- `play lofi on youtube`
- `go to github.com` / `visit https://openai.com` (or just paste a URL)
- `what time is it` / `what is today's date`
- `help`

Type `help` inside the app to see the list.

## Files

- `SynaptixAgent.java` — single-file Swing app (UI + command parser + launcher)
- `run.bat` — build + launch helper (uses the JDK already on this machine)
