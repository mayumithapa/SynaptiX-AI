import { useEffect } from "react";
import { AgentConsole } from "./components/AgentConsole";
import { BenchmarkPanel } from "./components/BenchmarkPanel";
import { useAgentStore } from "./store";

export default function App() {
  const { setIntent } = useAgentStore();

  useEffect(() => {
    const wsUrl =
      (window.location.protocol === "https:" ? "wss:" : "ws:") +
      "//" +
      window.location.host +
      "/ws/agent";
    const ws = new WebSocket(wsUrl);
    ws.onmessage = (ev) => {
      try {
        const msg = JSON.parse(ev.data);
        if (msg.type === "intent") {
          const p = msg.payload;
          setIntent({
            intentId: p.intentId,
            version: p.version,
            transcript: p.transcript,
            status: p.status
          });
        }
      } catch {
        /* ignore */
      }
    };
    return () => ws.close();
  }, [setIntent]);

  return (
    <div className="min-h-screen p-8">
      <header className="mb-8 flex items-baseline gap-3">
        <h1 className="text-2xl font-semibold">SynaptiX AI</h1>
        <span className="text-mute text-sm">
          Perceive continuously. Think concurrently. Act instantly.
        </span>
      </header>

      <main className="mx-auto grid max-w-6xl gap-6 lg:grid-cols-2">
        <AgentConsole />
        <BenchmarkPanel />
      </main>

      <footer className="mx-auto mt-10 max-w-6xl text-xs text-mute">
        Localhost only. Screen capture and microphone access must be granted explicitly.
        Prometheus metrics at{" "}
        <a className="text-accent" href="/actuator/prometheus">
          /actuator/prometheus
        </a>
        .
      </footer>
    </div>
  );
}
