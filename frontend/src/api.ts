import type { BenchmarkReport, Strategy } from "./store";

async function j<T>(res: Response): Promise<T> {
  if (!res.ok) throw new Error(`${res.status} ${res.statusText}`);
  return res.json() as Promise<T>;
}

export async function startStrategy(s: Exclude<Strategy, "stopped">) {
  return j<Record<string, unknown>>(
    await fetch(`/api/agent/start/${s}`, { method: "POST" })
  );
}

export async function stopAgent() {
  return j<Record<string, unknown>>(await fetch(`/api/agent/stop`, { method: "POST" }));
}

export async function submitIntent(transcript: string) {
  return j<Record<string, unknown>>(
    await fetch(`/api/agent/intent`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ transcript })
    })
  );
}

export async function triggerEmergencyStop() {
  return j<Record<string, unknown>>(
    await fetch(`/api/agent/safety/emergency-stop`, { method: "POST" })
  );
}

export async function clearEmergencyStop() {
  return j<Record<string, unknown>>(
    await fetch(`/api/agent/safety/clear`, { method: "POST" })
  );
}

export async function runBenchmark(runs: number): Promise<BenchmarkReport> {
  return j<BenchmarkReport>(
    await fetch(`/api/agent/benchmark?runs=${runs}`, { method: "POST" })
  );
}
