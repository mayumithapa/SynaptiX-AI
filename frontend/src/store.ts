import { create } from "zustand";

export type Strategy = "sequential" | "concurrent" | "stopped";

export interface IntentView {
  intentId: string;
  version: number;
  transcript: string;
  status: string;
}

export interface BenchmarkMetrics {
  strategy: string;
  runs: number;
  p50: number;
  p95: number;
  p99: number;
  min: number;
  max: number;
  mean: number;
}

export interface BenchmarkReport {
  runs: number;
  sequential: BenchmarkMetrics;
  concurrent: BenchmarkMetrics;
}

interface State {
  strategy: Strategy;
  intent: IntentView | null;
  emergencyStopped: boolean;
  benchmark: BenchmarkReport | null;
  setStrategy: (s: Strategy) => void;
  setIntent: (i: IntentView | null) => void;
  setEmergencyStopped: (b: boolean) => void;
  setBenchmark: (r: BenchmarkReport | null) => void;
}

export const useAgentStore = create<State>((set) => ({
  strategy: "stopped",
  intent: null,
  emergencyStopped: false,
  benchmark: null,
  setStrategy: (s) => set({ strategy: s }),
  setIntent: (i) => set({ intent: i }),
  setEmergencyStopped: (b) => set({ emergencyStopped: b }),
  setBenchmark: (r) => set({ benchmark: r })
}));
