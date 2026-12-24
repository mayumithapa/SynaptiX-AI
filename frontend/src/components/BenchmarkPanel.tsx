import { useState } from "react";
import {
  Bar,
  BarChart,
  CartesianGrid,
  Legend,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis
} from "recharts";
import { runBenchmark } from "../api";
import { useAgentStore } from "../store";

export function BenchmarkPanel() {
  const { benchmark, setBenchmark } = useAgentStore();
  const [runs, setRuns] = useState(20);
  const [loading, setLoading] = useState(false);

  async function go() {
    setLoading(true);
    try {
      const r = await runBenchmark(runs);
      setBenchmark(r);
    } finally {
      setLoading(false);
    }
  }

  const chart =
    benchmark &&
    [
      {
        metric: "p50",
        sequential: benchmark.sequential.p50,
        concurrent: benchmark.concurrent.p50
      },
      {
        metric: "p95",
        sequential: benchmark.sequential.p95,
        concurrent: benchmark.concurrent.p95
      },
      {
        metric: "p99",
        sequential: benchmark.sequential.p99,
        concurrent: benchmark.concurrent.p99
      },
      {
        metric: "max",
        sequential: benchmark.sequential.max,
        concurrent: benchmark.concurrent.max
      }
    ];

  return (
    <section className="rounded-lg border border-line bg-panel p-5">
      <h2 className="text-sm font-semibold uppercase tracking-wider text-mute mb-4">
        Benchmark · first-action latency (ms)
      </h2>
      <div className="mb-4 flex items-center gap-3">
        <input
          type="number"
          min={1}
          max={200}
          value={runs}
          onChange={(e) => setRuns(Number(e.target.value) || 1)}
          className="w-20 rounded-md border border-line bg-bg px-2 py-1 text-sm"
        />
        <button
          disabled={loading}
          onClick={go}
          className="rounded-md bg-accent px-4 py-2 text-sm font-medium text-bg disabled:opacity-50"
        >
          {loading ? "Running…" : "Run benchmark"}
        </button>
        <p className="text-xs text-mute">
          Uses the MockAiProvider — numbers isolate the architectural contribution, not
          network variance.
        </p>
      </div>

      {chart ? (
        <>
          <div className="h-72">
            <ResponsiveContainer>
              <BarChart data={chart}>
                <CartesianGrid stroke="#1b2633" />
                <XAxis dataKey="metric" stroke="#8b9bab" />
                <YAxis stroke="#8b9bab" />
                <Tooltip
                  contentStyle={{ background: "#111822", border: "1px solid #1b2633" }}
                />
                <Legend />
                <Bar dataKey="sequential" fill="#f87171" />
                <Bar dataKey="concurrent" fill="#60a5fa" />
              </BarChart>
            </ResponsiveContainer>
          </div>
          <div className="mt-4 grid grid-cols-2 gap-4 text-sm">
            <Stat label="Sequential mean" value={benchmark!.sequential.mean} />
            <Stat label="Concurrent mean" value={benchmark!.concurrent.mean} />
          </div>
        </>
      ) : (
        <p className="text-sm text-mute">Run a benchmark to see numbers.</p>
      )}
    </section>
  );
}

function Stat({ label, value }: { label: string; value: number }) {
  return (
    <div className="rounded-md border border-line bg-bg px-3 py-2">
      <div className="text-xs text-mute">{label}</div>
      <div className="text-lg font-mono">{value.toFixed(1)} ms</div>
    </div>
  );
}
