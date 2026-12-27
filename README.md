# Ava AI — دستیار فارسی

Ava AI is an Android-first Persian conversational assistant foundation.

## Current status
Initial scaffold: Persian RTL Android interface (Kotlin + Jetpack Compose), configurable API base URL, and a FastAPI backend with protected, SQLite-backed personal memory endpoints. Live Anam sessions, speech streaming, web search, document ingestion and consequential tool execution are planned integrations and are not active yet.

## Layout
- `app/`: Native Android application.
- `backend/`: FastAPI service and persistent memory.
- `.github/workflows/`: CI checks.
- `.env.example`: Safe server configuration template.

## Android
Open the repository in Android Studio (Giraffe or newer), install Android SDK 35 and sync Gradle. The emulator API URL defaults to `http://10.0.2.2:8000/`. For a physical phone, configure the Gradle property `AVA_API_BASE_URL` to your computer's LAN URL.

## Backend
Python 3.11+:

```bash
cd backend
python -m venv .venv
# Windows: .venv\\Scripts\\activate
# macOS/Linux: source .venv/bin/activate
pip install -r requirements.txt
copy .env.example .env
```

Set a long random `AVA_API_TOKEN` in the environment or `.env`, then run:

```bash
uvicorn app.main:app --host 0.0.0.0 --port 8000
```

`/health` is public. All `/v1/*` routes require the server-side bearer token. Do not commit `.env`, provider API keys, or production secrets.

## Roadmap
1. Anam avatar sessions, created server-side with short-lived client credentials.
2. Persian live speech and audio/video conversations.
3. User-controlled memory management.
4. PDF/file extraction and retrieval.
5. Web search with source links.
6. Permission-gated tools with confirmation before consequential actions.

Provider integrations will be implemented against current official API documentation when account access and credentials are available.