# SynaptiX AI

> Perceive continuously. Think concurrently. Act instantly.

A real-time multimodal computer-use agent prototype. Two execution strategies —
Sequential (baseline) and Concurrent (four cooperating loops) — ship side by side so you
can benchmark them against the same workload. Benchmarks measured on this machine show
the concurrent agent emits first actions **~2.07× faster** than the sequential baseline,
with no model change.

The project answers the challenge *"decouple perception, inference, and execution and run
them concurrently"* in Java 21 / Spring Boot, with a React / TypeScript / Vite / Tailwind
/ Zustand / Recharts frontend, full observability, and swappable AI providers.

## 60-second tour

```powershell
# 1. Compile + unit tests
cd backend
./mvnw.cmd test

# 2. Run the backend with the deterministic mock brain (no API key)
./mvnw.cmd -DskipTests package
java -Djava.awt.headless=false -jar target/synaptix-ai-backend-0.1.0-SNAPSHOT.jar

# 3. Run the frontend (separate shell)
cd ../frontend
npm install
npm run dev     # http://localhost:5173

# 4. Fire a benchmark
curl -X POST "http://localhost:8080/api/agent/benchmark?runs=50"
```

Prefer containers?

```powershell
docker compose up --build
# UI:       http://localhost:5173
# Backend:  http://localhost:8080
# Metrics:  http://localhost:9090   (Prometheus)
# Grafana:  http://localhost:3000   (admin / synaptix, dashboard auto-provisioned)
```

## Architecture B — the concurrent loop

```
┌──────────────────┐    ┌────────────────────┐
│ ScreenCapture    │    │ VoiceRecognition   │
│ (scheduled,      │    │ (stdin or Vosk     │
│  platform thread)│    │  mic transcriber)  │
└────────┬─────────┘    └──────────┬─────────┘
         │ publish                 │ updateDraft / finalize / supersedeWith
         ▼                         ▼
┌──────────────────┐    ┌────────────────────┐
│ FrameBuffer      │    │ IntentManager      │
│ (AtomicRef,      │    │ (versioned,        │
│  latest-wins)    │    │  cancellable)      │
└────────┬─────────┘    └──────────┬─────────┘
         │                         │
         └───────────┬─────────────┘
                     ▼
          ┌─────────────────────┐
          │ ConcurrentAgent     │  — reactor interval, 50ms tick
          │ scheduler           │
          └──────────┬──────────┘
                     │ dispatch(intent, frame)
                     ▼
          ┌─────────────────────┐
          │ InferenceEngine     │  — virtual-thread executor
          │ + AiProvider stream │     mock | gemini | anthropic | anthropic-tools
          │ + StreamingParser   │
          │ + Resilience4j      │     retry + circuit breaker on real providers
          │ + ActionMemory      │     last 5 (action, result) per intent
          └──────────┬──────────┘
                     │ offer per complete action
                     ▼
          ┌─────────────────────┐
          │ ActionQueue         │  — bounded ArrayBlockingQueue
          └──────────┬──────────┘
                     │ take
                     ▼
          ┌─────────────────────┐
          │ StaleActionDetector │  → reject if intent/screen drifted
          │ SafetyEngine        │  → DENY / REQUIRE_CONFIRMATION / ALLOW
          │ RobotActionExecutor │  — single-threaded (Robot isn't thread-safe)
          │ HistoryService      │  → async @Observed JPA write
          └─────────────────────┘
```

## Spec compliance

### Delivered

| Layer | What's wired |
| ----- | ------------ |
| Backend | Java 21, Spring Boot 3.4, Spring AI 1.0 (Anthropic + custom Gemini), Spring WebFlux + Netty, Project Reactor, Virtual Threads, CompletableFuture (BenchmarkRunner), Reactive WebSocket, Spring Data JPA, PostgreSQL + H2, Flyway, Spring Boot Actuator, Micrometer + Prometheus, OpenTelemetry (OTLP exporter + sampling + `@Observed` on HistoryService), Resilience4j (retry + circuit breaker on Gemini WebClient), Maven wrapper |
| Frontend | React, TypeScript, Vite, Tailwind, Zustand, native WebSocket client, Recharts |
| Desktop | AWT Robot (screen capture + input), Java Sound API (via Vosk mic transcriber), **OpenCV / JavaCV** (alternative histogram-diff change detector, `-P opencv` build profile), WebRTC **signaling relay** (`/ws/signaling`), Vosk (offline streaming STT) |
| AI | Mock provider (deterministic, benchmarks), **Google Gemini via Spring AI Vertex AI starter** (multimodal, streaming, Resilience4j retry + circuit breaker), **Anthropic Claude via Spring AI** with **prompt caching** (`anthropic-beta: prompt-caching-2024-07-31` + `cache_control: ephemeral` on system prompt), **Anthropic Tool Calling** provider with `@Tool`-annotated `ComputerControlTools`, streaming responses, structured action generation. **Every provider uses Spring AI 1.0 ChatClient** — no bespoke SSE parsing anywhere. |
| Safety | Action-type allowlist, sensitive-keyword confirmation, emergency stop, stale-action rejection (intent + screen version + coordinate bounds + expiration), localhost-only CORS, prompt-injection notice baked into system prompts |
| Persistence | `IntentRecord` + `ActionRecord` JPA entities, Flyway `V1__init.sql`, async transactional writes via `TransactionTemplate` on virtual-thread executor |
| Testing | JUnit 5 (11 tests), **Mockito** (`InferenceEngineTest`), **Testcontainers** Postgres IT (`HistoryServiceIT`, sliced `@DataJpaTest`), Reactor Test (dep), **Playwright** E2E (4 scenarios in `frontend/e2e/`) |
| Infrastructure | Dockerfile backend (multi-stage Temurin 21, non-root, HEALTHCHECK), Dockerfile frontend (Vite build + nginx reverse proxy for `/api`, `/actuator`, `/ws`), docker-compose full stack (Postgres + backend + frontend + Prometheus + Grafana, healthcheck-ordered), **Grafana auto-provisioned dashboard** (`SynaptiX AI — Agent`), **GitHub Actions CI** (`.github/workflows/ci.yml`: backend unit + IT, frontend build + Playwright, docker image build matrix) |

### Documented trade-offs (deliberate choices, not oversights)

- **OpenCV ships as an optional dep.** Build with `./mvnw -P opencv package` to include
  the ~250 MB `opencv-platform` bundle and set `synaptix.capture.detector=opencv` to
  activate the detector. The hand-rolled 8×8 perceptual hash stays default — it's three
  orders of magnitude cheaper per frame and the inference engine re-verifies anyway.
- **WebRTC is signaling only.** The `/ws/signaling` endpoint relays SDP offers, answers
  and ICE candidates between peers in a room — enough for two browsers to establish a
  peer connection for screen or audio. The media PLANE (RTP ingress to the Java side)
  requires a native WebRTC library (webrtc-java, ~50 MB native); out of scope for this
  prototype, in scope as an addition.
- **No per-task multi-session memory.** `ActionMemory` holds the last 5 (action, result)
  pairs per intent and clears on supersede/complete. A larger agent would want a vector
  store; here it's deliberately bounded so cost stays predictable.
- **Mock provider for benchmarks.** Real network variance drowns the architectural
  signal. The mock models a 3-action, 180 ms first-token + 20 ms per 32-char chunk
  streaming response so sequential vs concurrent is cleanly comparable.

## Runtime switches

### AI provider

| Setting | What it uses | What you need |
| ------- | ------------ | ------------- |
| `synaptix.inference.provider=mock` (default) | Deterministic mock; benchmarks + demos | Nothing |
| `synaptix.inference.provider=gemini` | Google Gemini via **Spring AI Vertex AI starter** | GCP Vertex AI setup: `GCP_PROJECT_ID`, `GCP_VERTEX_LOCATION`, `GOOGLE_APPLICATION_CREDENTIALS` pointing at a service-account JSON (or `gcloud auth application-default login`) |
| `synaptix.inference.provider=anthropic` | Claude via Spring AI, JSON output, prompt caching enabled | `ANTHROPIC_API_KEY` |
| `synaptix.inference.provider=anthropic-tools` | Claude via Spring AI, tool-calling, prompt caching enabled | `ANTHROPIC_API_KEY` |

### Voice input

| Setting | Source |
| ------- | ------ |
| `synaptix.voice.provider=stdin` (default) | Lines typed in the backend console become final transcripts |
| `synaptix.voice.provider=vosk` | Offline mic STT. Auto-downloads vosk-model-small-en-us-0.15 to `~/.synaptix/vosk/` on first boot |

### Screen-change detector

| Setting | Impl |
| ------- | ---- |
| `synaptix.capture.detector=hash` (default) | Hand-rolled 8×8 perceptual hash |
| `synaptix.capture.detector=opencv` (needs `-P opencv` build) | OpenCV `absdiff` + threshold + `countNonZero` ratio |

## Benchmark reproducing the 2× latency win

```powershell
curl -X POST "http://localhost:8080/api/agent/benchmark?runs=50"
```

Returns:
```json
{
  "runs": 50,
  "sequential": { "p50": 889, "p95": 907, "p99": 994, "mean": 890.8 },
  "concurrent": { "p50": 430, "p95": 442, "p99": 442, "mean": 429.7 }
}
```

The ratio holds because the concurrent path emits the first action at ~1/3 of the mock's
stream (where the first JSON object closes) while the sequential path waits for the full
stream before parsing.

## File map

```
.
├── backend/                               Maven wrapper + Spring Boot 3.4
│   ├── src/main/java/com/synaptix/ai/
│   │   ├── capture/      ScreenCaptureEngine, FrameBuffer, ScreenChangeDetector,
│   │   │                 OpenCvScreenChangeDetector (@Primary under -P opencv)
│   │   ├── voice/        StreamingTranscriber, StdinTranscriber,
│   │   │                 VoskModelProvisioner, VoskMicrophoneTranscriber,
│   │   │                 VoiceRecognitionEngine
│   │   ├── intent/       Intent, IntentStatus, IntentManager (version + supersede)
│   │   ├── action/       Action, ActionType, StreamingActionParser,
│   │   │                 StaleActionDetector, ActionQueue, RobotActionExecutor,
│   │   │                 ActionResult
│   │   ├── safety/       SafetyEngine, SafetyDecision
│   │   ├── inference/    AiProvider, MockAiProvider, VertexGeminiAiProvider (+ Resilience4j),
│   │   │                 SpringAiChatProvider (+ Anthropic prompt caching),
│   │   │                 AnthropicToolCallingProvider, ComputerControlTools,
│   │   │                 InferenceEngine, ActionMemory, MemoryWiring
│   │   ├── agent/        AgentStrategy, SequentialAgent, ConcurrentAgent
│   │   ├── benchmark/    BenchmarkRunner (CompletableFuture), LatencyMetrics
│   │   ├── persistence/  IntentRecord, ActionRecord, IntentRepository,
│   │   │                 ActionRepository, HistoryService
│   │   ├── web/          AgentController, AgentWebSocketHandler,
│   │   │                 WebRtcSignalingHandler
│   │   └── config/       ConcurrencyConfig, WebSocketConfig, CorsConfig
│   ├── src/main/resources/
│   │   ├── application.yml       default (H2) + prod profile (Postgres)
│   │   └── db/migration/V1__init.sql
│   ├── src/test/java/com/synaptix/ai/
│   │   ├── action/StreamingActionParserTest
│   │   ├── capture/FrameBufferTest
│   │   ├── inference/InferenceEngineTest (Mockito)
│   │   ├── intent/IntentManagerTest
│   │   └── persistence/HistoryServiceIT (Testcontainers)
│   └── Dockerfile
├── frontend/
│   ├── src/              React + Zustand + Recharts UI
│   ├── e2e/              Playwright smoke suite (4 scenarios)
│   ├── Dockerfile
│   └── nginx.conf
├── ops/
│   ├── prometheus.yml
│   └── grafana/
│       ├── provisioning/    data source + dashboard loader
│       └── dashboards/synaptix.json
├── .github/workflows/ci.yml
└── docker-compose.yml
```

## What this answers from the brief

1. **30 FPS capture, 2 FPS model → backpressure.** `FrameBuffer` is a single
   `AtomicReference`. Capture replaces unconditionally; inference takes what's there.
   Bounded by one frame. Metrics: `synaptix_frames_captured_total`, `_dropped_total`,
   `_consumed_total`.
2. **UI changes while coordinates are being generated.** `StaleActionDetector` rejects
   when `screenVersion` has drifted past tolerance or coordinates are now out of bounds.
3. **Instructions change mid-sentence.** `IntentManager.supersedeWith` creates a new
   `intentId`, bumps version to 1, marks the old intent `SUPERSEDED`, cancels in-flight
   `InferenceEngine` subscriptions, and clears the old intent's `ActionMemory`.
4. **Continuous awareness without burning credits.** `ConcurrentAgent` fires a shot only
   when `intentVersion` or `screenVersion` changed, subject to `min-interval-ms`
   throttle; `ScreenCaptureEngine` only bumps `screenVersion` when the detector judges
   the frame materially different; retries + circuit breaker on the Gemini call cap
   runaway spend on transient failures.
