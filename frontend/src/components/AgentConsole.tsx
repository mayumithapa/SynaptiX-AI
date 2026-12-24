import { useState } from "react";
import {
  clearEmergencyStop,
  startStrategy,
  stopAgent,
  submitIntent,
  triggerEmergencyStop
} from "../api";
import { useAgentStore } from "../store";

export function AgentConsole() {
  const { strategy, intent, emergencyStopped, setStrategy } = useAgentStore();
  const [transcript, setTranscript] = useState("");

  async function start(s: "sequential" | "concurrent") {
    await startStrategy(s);
    setStrategy(s);
  }
  async function stop() {
    await stopAgent();
    setStrategy("stopped");
  }
  async function send() {
    if (!transcript.trim()) return;
    await submitIntent(transcript);
    setTranscript("");
  }

  return (
    <section className="rounded-lg border border-line bg-panel p-5">
      <h2 className="text-sm font-semibold uppercase tracking-wider text-mute mb-4">
        Agent
      </h2>
      <div className="flex gap-2 mb-5">
        <button
          onClick={() => start("sequential")}
          className={pill(strategy === "sequential")}
        >
          Sequential (baseline)
        </button>
        <button
          onClick={() => start("concurrent")}
          className={pill(strategy === "concurrent")}
        >
          Concurrent
        </button>
        <button
          onClick={stop}
          className="rounded-md border border-line bg-bg px-3 py-1.5 text-sm text-mute hover:text-text"
        >
          Stop
        </button>
      </div>

      <div className="mb-5">
        <label className="block text-xs text-mute mb-1">Instruction</label>
        <div className="flex gap-2">
          <input
            value={transcript}
            onChange={(e) => setTranscript(e.target.value)}
            onKeyDown={(e) => e.key === "Enter" && send()}
            placeholder="Click the Submit button"
            className="flex-1 rounded-md border border-line bg-bg px-3 py-2 text-sm outline-none focus:border-accent"
          />
          <button
            onClick={send}
            className="rounded-md bg-accent px-4 py-2 text-sm font-medium text-bg"
          >
            Send
          </button>
        </div>
        <p className="mt-2 text-xs text-mute">
          Backend stdin provider also accepts input via its console — this REST
          supersedes any in-flight intent.
        </p>
      </div>

      <div className="rounded-md border border-line bg-bg p-3 text-sm">
        <div className="text-xs text-mute mb-1">Current intent</div>
        {intent ? (
          <>
            <div>v{intent.version} · {intent.status}</div>
            <div className="text-text font-mono mt-1 break-all">"{intent.transcript}"</div>
          </>
        ) : (
          <div className="text-mute">none</div>
        )}
      </div>

      <div className="mt-5 flex items-center justify-between">
        <span
          className={`text-xs font-semibold ${
            emergencyStopped ? "text-bad" : "text-mute"
          }`}
        >
          {emergencyStopped ? "E-STOP ENGAGED" : "ready"}
        </span>
        <div className="flex gap-2">
          <button
            onClick={() => triggerEmergencyStop()}
            className="rounded-md border border-bad/40 bg-bad/10 px-3 py-1.5 text-sm text-bad"
          >
            Emergency stop
          </button>
          <button
            onClick={() => clearEmergencyStop()}
            className="rounded-md border border-line bg-bg px-3 py-1.5 text-sm text-mute hover:text-text"
          >
            Clear
          </button>
        </div>
      </div>
    </section>
  );
}

function pill(active: boolean) {
  return `rounded-md px-3 py-1.5 text-sm border ${
    active
      ? "bg-accent/10 border-accent text-accent"
      : "bg-bg border-line text-text hover:border-accent/50"
  }`;
}
