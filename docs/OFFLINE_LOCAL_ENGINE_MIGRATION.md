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
- [ ] Add local conversation persistence.
- [ ] Integrate llama.cpp and run a text-only smoke test on Poco F4.
- [ ] Integrate Persian ASR and test noisy/quiet speech.
- [ ] Integrate Persian TTS and verify audio output, interruption, and voice selection.
- [x] Add the first verified Qwen3-1.7B Q4_K_M model-download/store primitive with SHA-256 validation and app-private storage (UI wiring and device testing remain).
- [x] Add an in-app model manager panel in Local mode with download progress and a free-space preflight check.
- [ ] Add download cancellation/resume support and airplane-mode tests.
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

- The working branch now has a persisted Local / Online selector.
- Local mode hides cloud-only sign-in, backend health, remote memory, and Anam controls. Its chat path uses `LocalChatEngine`, which currently reports that no local model is installed and performs no network fallback.
- Online mode continues to use the existing Firebase/backend chat path through `OnlineChatEngine`.
- `LocalModelStore` defines the Qwen3-1.7B Q4_K_M GGUF asset, downloads it to app-private storage, validates its SHA-256, and only promotes the temporary file after validation. The checksum and 1.28 GB size were checked against the Hugging Face file page.
- `LocalModelManagerPanel` is now shown in Local mode. It displays download progress, checks free storage before downloading, and clearly distinguishes a downloaded model from a working inference engine.
- llama.cpp, Persian ASR, Persian TTS, and local conversation persistence are still not integrated.
- No GitHub Actions run was returned for the latest UI integration commit, so its build status is unconfirmed. The project has not yet been tested on a physical device.

This is an incremental migration, not proof that offline inference is already working. Each engine integration must be committed and tested separately.
