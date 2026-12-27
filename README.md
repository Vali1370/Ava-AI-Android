# Ava AI — دستیار فارسی

Ava AI is an Android-first Persian conversational assistant foundation.

## Current implementation

- Native Android app using Kotlin and Jetpack Compose with a Persian-first RTL interface.
- Backend base URL is configurable through the Gradle property `AVA_API_BASE_URL`.
- The app includes a live `/health` connectivity check.
- FastAPI backend includes a public health route and protected SQLite memory routes.
- GitHub Actions checks backend syntax and builds the Android debug APK.

**Not live yet:** AI chat, Anam avatar streaming, microphone/video calls, document ingestion, web search and action tools. The visible voice/video tiles are currently UI placeholders.

## Repository layout

- `app/`: Native Android application.
- `backend/`: FastAPI service and persistent memory.
- `.github/workflows/`: CI checks.
- `.env.example`: Safe server configuration template.

## Android setup

Open this repository in Android Studio, install Android SDK 35 and sync Gradle. The emulator API URL defaults to `http://10.0.2.2:8000/`.

For a physical phone, configure the Gradle property `AVA_API_BASE_URL` to your computer/server LAN URL, for example `http://192.168.1.10:8000/`. The server and phone must be reachable on the same network. The current cleartext HTTP setting is for local development only; production deployment must use HTTPS.

## Google sign-in setup\n\nThe Android project now includes Firebase Authentication with Google sign-in through Android Credential Manager. To activate it:\n\n1. Create a Firebase project in the Firebase Console and add an Android app with package name `ai.ava.assistant`.\n2. Add the SHA-1 fingerprint for the signing certificate used by your build.\n3. In Firebase Authentication, enable the Google provider.\n4. Download the updated `google-services.json` and place it at `app/google-services.json` (never commit private service-account keys; this client config file is intended for the Android app).\n5. Re-sync Gradle and build again. The Google sign-in button will report that setup is missing until this configuration is present.\n\nGoogle sign-in uses Credential Manager and exchanges the Google ID token with Firebase Authentication. The backend must separately verify Firebase ID tokens before private user data is enabled; the existing shared-token memory API is still a development placeholder and is not yet isolated per user.\n\n## Backend setup

Python 3.11+:

```bash
cd backend
python -m venv .venv
# Windows: .venv\\Scripts\\activate
# macOS/Linux: source .venv/bin/activate
pip install -r requirements.txt
copy .env.example .env
```

Set `FIREBASE_PROJECT_ID` in the environment or `.env`. Configure Google Application Default Credentials on the server (for example, point `GOOGLE_APPLICATION_CREDENTIALS` to a service-account JSON stored outside the repository), then run:

```bash
uvicorn app.main:app --host 0.0.0.0 --port 8000
```

`/health` is public. All `/v1/*` routes verify a Firebase Authentication ID token and scope memory records to that token’s Firebase UID. The server uses Firebase Admin with Application Default Credentials. Keep service-account JSON outside the repository and never put server credentials or provider keys into the APK. Existing memory rows from the earlier shared-token prototype are left unassigned and are not exposed to any signed-in user.

## Anam integration plan

The official Anam flow requires the backend to exchange its server-only `ANAM_API_KEY` for a short-lived session token. The Android client must receive only that temporary token, never the API key. The current documented client is the Anam JavaScript SDK using WebRTC; an Android implementation can host the web client in a permission-aware WebView. This integration is not active yet and will be added after account persona configuration and secure app-to-backend user authentication are in place.

## Roadmap

1. Secure per-user app authentication and API sessions.
2. Anam avatar session endpoint and WebView/WebRTC client.
3. Persian live speech and video conversations.
4. User-controlled memory management and per-user isolation.
5. PDF/file extraction and retrieval.
6. Web search with source links.
7. Permission-gated tools with confirmation before consequential actions.
