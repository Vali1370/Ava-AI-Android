# Offline Local Engine Migration

## Goal

Turn Ava AI Android into a Persian-first assistant that can run its language, speech-recognition, and speech-synthesis engines on the device. The existing online Firebase/backend path remains untouched on this branch until local replacements are implemented and verified.

Target device for the first performance pass: Poco F4, Snapdragon 870, 6 GB RAM, 128 GB storage. Device performance is not assumed; every model combination must be benchmarked on real hardware.

## Current branch strategy

- Base: `main`
- Working branch: `offline-local-engine`
- Do not merge into `main` until the offline path builds and passes device tests.
- Keep cloud features optional. Offline mode must not require Firebase sign-in, a deployed backend, or an API key.

## Proposed on-device architecture

1. **Local chat engine:** llama.cpp Android integration with a quantized GGUF model. Initial candidate: Qwen3-1.7B-Instruct Q4. Keep the model selectable/downloadable rather than bundling a large model in the APK.
2. **Persian ASR:** Sherpa-ONNX runtime with a Persian model. Candidate models include Shenava Rizeh; confirm model license and runtime compatibility before redistribution.
3. **Persian TTS:** Sherpa-ONNX/Piper with fa_IR-gyro-medium as the first voice candidate. A second Persian voice (tiny-ava Parisa or Mana) is a separate integration and licensing task.
4. **Local data:** Room/SQLite for conversations and preferences. No conversation content is sent to a remote service in offline mode.
5. **Model manager:** download while online, verify SHA-256, store in app-private storage, show model size and status, and never silently delete user models.
6. **Memory policy:** load only the active engine when possible; release ASR/TTS/LLM resources when switching modes to reduce memory pressure.

## First implementation sequence

- [x] Add a persisted Local / Online mode setting. Local mode skips Firebase session checks, online memory, server health, and Anam UI; it never calls the remote chat API.
- [x] Introduce a chat-engine interface and a local-engine placeholder with honest unavailable status. The local engine deliberately reports that its model is not installed; it does not fall back to the online engine.
- [x] Add private SQLite persistence for offline conversations and restore the latest conversation context after app restart.
- [x] Add a pinned llama.cpp CMake/NDK build and JNI bridge for model loading and text generation.
- [x] Confirm the native Android build in CI; physical-phone text inference smoke test is still pending.
- [ ] Integrate Persian ASR and test noisy/quiet speech.
- [ ] Integrate Persian TTS and verify audio output, interruption, and voice selection.
- [x] Add the first Qwen3-1.7B Q4_K_M model-download/store primitive with SHA-256 validation and app-private storage.
- [x] Add an in-app model manager panel in Local mode with download progress and a free-space preflight check.
- [x] Add HTTP Range-based resume for interrupted model downloads and preserve valid partial files.
- [ ] Add download cancellation and airplane-mode tests.
- [ ] Make cloud sign-in and backend optional, not startup requirements.

## Acceptance criteria

- The app opens in airplane mode.
- Local text chat works with no account, server, or API key.
- Voice input and voice output work offline after model downloads.
- The UI clearly distinguishes downloaded, missing, and incompatible models.
- No remote request is made while Local mode is selected.
- Test logs record device, Android version, model quantization, peak memory, first-token latency, and sustained generation speed.

## Licensing and redistribution

Do not copy third-party model weights or source into this repository until the exact license and redistribution terms have been checked. In particular, review the licenses for the selected ASR and TTS model weights separately from their runtime libraries. Keep attribution and license notices with any redistributed assets.

## Current implementation status (2026-12-31)

- The working branch is `offline-local-engine`; `main` remains untouched.
- Local / Online mode is persisted. Local mode skips Firebase session checks, online memory, server health, and Anam UI. It never silently falls back to the online chat API.
- `LocalModelStore` downloads the Qwen3-1.7B Q4_K_M GGUF to app-private storage, resumes interrupted transfers with HTTP Range when supported, throttles progress callbacks on the main thread, and verifies SHA-256 before promoting the temporary file.
- `LocalModelManagerPanel` is shown in Local mode with download progress and a free-space preflight check.
- The app now has a pinned upstream llama.cpp source revision, an Android CMake configuration, a JNI bridge, and a Kotlin adapter. The adapter formats Qwen3 chat prompts and retains up to six recent exchanges in process memory.
- The initial native configuration targets `arm64-v8a`, uses a 2048-token context and a conservative four-thread setting. These are starting values, not measured optimal settings.
- The first native CI attempt compiled the C++ library successfully, then exposed a Kotlin coroutine compile error because a suspend checksum operation ran inside a synchronized block. The checksum validation was moved outside that critical section.
- CI run `52930669465` completed successfully for commit `823075f457a0100fbdc5f92ac2e3b18a195551e2`, and produced debug artifact `ava-ai-debug-apk` (artifact ID `18315582913`). This confirms Android compilation and packaging of the JNI integration, but does not prove on-device inference works.
- Subsequent download-progress and resume improvements are committed on the same development branch and still require a fresh CI run.
- Private SQLite conversation history is implemented for Local mode; it stores successful user/assistant exchanges and restores the latest conversation context after app restart. Sending is held until restoration completes.
- The upstream sherpa-onnx Android binding and official sample have been reviewed for the next ASR phase. Shenava Rizeh v1.6 offers a Persian/English offline Zipformer transducer; its model weights are GPL-3.0-or-later, so redistribution/licensing must be resolved before packaging or release.
- Persian ASR runtime/model download and microphone UI, Persian TTS, download cancellation, airplane-mode tests, CI for the newest persistence/download commits, and physical-device benchmarking remain outstanding.

The JNI bridge is an initial integration, not yet a verified release. Do not advertise offline chat as production-ready until CI passes for the latest code and the model loads and generates Persian text on the target device.
