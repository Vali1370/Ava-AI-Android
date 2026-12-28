import json
import logging
import os
import sqlite3
import urllib.error
import urllib.request
from contextlib import contextmanager
from datetime import datetime, timezone
from typing import Iterator
from uuid import uuid4

import firebase_admin
from firebase_admin import auth as firebase_auth, credentials
from fastapi import Depends, FastAPI, Header, HTTPException
from pydantic import BaseModel, Field
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    firebase_project_id: str = Field(default="", alias="FIREBASE_PROJECT_ID")
    firebase_service_account_json: str = Field(default="", alias="FIREBASE_SERVICE_ACCOUNT_JSON")
    database_path: str = Field(default="./ava_memory.sqlite3", alias="AVA_DATABASE_PATH")
    ai_api_key: str = Field(default="", alias="AVA_AI_API_KEY")
    ai_base_url: str = Field(default="https://api.openai.com/v1", alias="AVA_AI_BASE_URL")
    ai_model: str = Field(default="gpt-4o-mini", alias="AVA_AI_MODEL")
    anam_api_key: str = Field(default="", alias="ANAM_API_KEY")
    anam_persona_id: str = Field(default="", alias="ANAM_PERSONA_ID")
    model_config = SettingsConfigDict(env_file=".env", extra="ignore")


settings = Settings()
app = FastAPI(title="Ava AI API", version="0.4.0")
firebase_app: firebase_admin.App | None = None


@contextmanager
def db() -> Iterator[sqlite3.Connection]:
    connection = sqlite3.connect(settings.database_path)
    connection.row_factory = sqlite3.Row
    try:
        yield connection
        connection.commit()
    finally:
        connection.close()


def initialize_database() -> None:
    with db() as connection:
        connection.execute("""
            CREATE TABLE IF NOT EXISTS memories (
                id TEXT PRIMARY KEY, user_id TEXT NOT NULL DEFAULT '',
                content TEXT NOT NULL, created_at TEXT NOT NULL, updated_at TEXT NOT NULL
            )
        """)
        columns = {row["name"] for row in connection.execute("PRAGMA table_info(memories)").fetchall()}
        if "user_id" not in columns:
            connection.execute("ALTER TABLE memories ADD COLUMN user_id TEXT NOT NULL DEFAULT ''")
        connection.execute("CREATE INDEX IF NOT EXISTS idx_memories_user_created ON memories(user_id, created_at DESC)")
        connection.execute("""
            CREATE TABLE IF NOT EXISTS conversations (
                id TEXT PRIMARY KEY, user_id TEXT NOT NULL, created_at TEXT NOT NULL,
                updated_at TEXT NOT NULL
            )
        """)
        connection.execute("CREATE INDEX IF NOT EXISTS idx_conversations_user ON conversations(user_id, updated_at DESC)")
        connection.execute("""
            CREATE TABLE IF NOT EXISTS chat_messages (
                id TEXT PRIMARY KEY, conversation_id TEXT NOT NULL, user_id TEXT NOT NULL,
                role TEXT NOT NULL, content TEXT NOT NULL, created_at TEXT NOT NULL
            )
        """)
        connection.execute("CREATE INDEX IF NOT EXISTS idx_chat_messages_conversation ON chat_messages(conversation_id, created_at)")

logger = logging.getLogger(__name__)
@app.on_event("startup")
def startup() -> None:
    global firebase_app
    initialize_database()

    if not settings.firebase_project_id:
        logger.warning("Firebase project ID is not configured")
        return

    try:
        firebase_app = firebase_admin.get_app()
    except ValueError:
        try:
            if settings.firebase_service_account_json.strip():
                service_account_info = json.loads(
                    settings.firebase_service_account_json
                )
                firebase_credential = credentials.Certificate(
                    service_account_info
                )
                firebase_app = firebase_admin.initialize_app(
                    credential=firebase_credential,
                    options={"projectId": settings.firebase_project_id},
                )
            else:
                firebase_app = firebase_admin.initialize_app(
                    options={"projectId": settings.firebase_project_id}
                )

        except Exception as exc:
            firebase_app = None
            logger.exception(
                "Firebase Admin initialization failed: %s",
                type(exc).__name__
            )

    if firebase_app:
        logger.info("Firebase Admin initialized successfully")



def require_user(authorization: str | None = Header(default=None)) -> str:
    if firebase_app is None:
        raise HTTPException(status_code=503, detail="Firebase Admin is not configured on the server")
    if not authorization or not authorization.startswith("Bearer "):
        raise HTTPException(status_code=401, detail="Missing Firebase ID token")
    token = authorization.removeprefix("Bearer ").strip()
    if not token:
        raise HTTPException(status_code=401, detail="Missing Firebase ID token")
    try:
        decoded = firebase_auth.verify_id_token(token, app=firebase_app)
    except Exception:
        raise HTTPException(status_code=401, detail="Invalid or expired Firebase ID token")
    user_id = decoded.get("uid") or decoded.get("sub")
    if not user_id:
        raise HTTPException(status_code=401, detail="Firebase token has no user identifier")
    return str(user_id)


class MemoryInput(BaseModel):
    content: str = Field(min_length=1, max_length=4000)


class ChatInput(BaseModel):
    message: str = Field(min_length=1, max_length=8000)
    conversation_id: str | None = None


def request_ai_reply(history: list[dict[str, str]]) -> str:
    if not settings.ai_api_key:
        raise HTTPException(status_code=503, detail="سرویس هوش مصنوعی هنوز روی سرور تنظیم نشده است. متغیر AVA_AI_API_KEY را در Railway اضافه کنید.")
    payload = json.dumps({
        "model": settings.ai_model,
        "messages": [
            {"role": "system", "content": "تو آوا هستی؛ یک دستیار هوشمند، دقیق و صمیمی. به زبان کاربر پاسخ بده و اگر کاربر فارسی می‌نویسد، فارسی روان بنویس."},
            *history,
        ],
        "temperature": 0.7,
    }).encode("utf-8")
    request = urllib.request.Request(
        settings.ai_base_url.rstrip("/") + "/chat/completions",
        data=payload,
        headers={"Authorization": f"Bearer {settings.ai_api_key}", "Content-Type": "application/json"},
        method="POST",
    )
    try:
        with urllib.request.urlopen(request, timeout=60) as response:
            result = json.loads(response.read().decode("utf-8"))
        answer = result["choices"][0]["message"]["content"]
        if not isinstance(answer, str) or not answer.strip():
            raise ValueError("Empty AI response")
        return answer.strip()
    except urllib.error.HTTPError as error:
        # Read only the provider's machine-readable error code; never log API keys or request content.
        try:
            provider_error = json.loads(error.read().decode("utf-8"))
            error_info = provider_error.get("error", {})
            provider_code = str(error_info.get("code") or error_info.get("type") or "")
        except (json.JSONDecodeError, UnicodeDecodeError, AttributeError):
            provider_code = ""
        logger.warning("AI provider returned HTTP %s (code=%s)", error.code, provider_code or "unknown")

        if provider_code in {
            "insufficient_quota", "billing_not_active", "credit_balance_exhausted",
            "api_key_spend_limit_exceeded", "project_spend_limit_exceeded",
            "organization_spend_limit_exceeded", "organization_usage_limit_exceeded",
        }:
            raise HTTPException(
                status_code=503,
                detail="اعتبار یا سقف هزینهٔ کلید API هوش مصنوعی کافی نیست؛ بخش Billing و Limits پروژهٔ ارائه‌دهنده را بررسی کنید."
            )
        if error.code == 429:
            raise HTTPException(
                status_code=429,
                detail="محدودیت تعداد درخواست‌های هوش مصنوعی فعال شده است؛ کمی صبر کنید و دوباره تلاش کنید."
            )
        if error.code == 503:
            raise HTTPException(
                status_code=503,
                detail="مدل هوش مصنوعی موقتاً در دسترس نیست؛ چند دقیقه بعد دوباره تلاش کنید."
            )
        raise HTTPException(status_code=502, detail=f"AI provider returned HTTP {error.code}")
    except (urllib.error.URLError, TimeoutError):
        raise HTTPException(status_code=502, detail="ارتباط با سرویس هوش مصنوعی برقرار نشد.")
    except (KeyError, IndexError, ValueError, json.JSONDecodeError):
        raise HTTPException(status_code=502, detail="پاسخ سرویس هوش مصنوعی قابل پردازش نیست.")


@app.get("/health")
def health() -> dict[str, str]:
    return {"status": "ok", "service": "ava-ai-api"}



@app.post("/v1/anam/session")
def create_anam_session(user_id: str = Depends(require_user)) -> dict[str, str]:
    """Create a short-lived Anam session token for an authenticated Ava user."""
    if not settings.anam_api_key or not settings.anam_persona_id:
        raise HTTPException(status_code=503, detail="Anam is not configured on the server.")

    payload = json.dumps({
        "personaConfig": {"personaId": settings.anam_persona_id}
    }).encode("utf-8")
    request = urllib.request.Request(
        "https://api.anam.ai/v1/auth/session-token",
        data=payload,
        headers={
            "Authorization": f"Bearer {settings.anam_api_key}",
            "Content-Type": "application/json",
            "Accept": "application/json",
        },
        method="POST",
    )
    try:
        with urllib.request.urlopen(request, timeout=20) as response:
            result = json.loads(response.read().decode("utf-8"))
        session_token = result.get("sessionToken")
        if not isinstance(session_token, str) or not session_token.strip():
            logger.error("Anam session-token response did not contain a valid token")
            raise HTTPException(status_code=502, detail="Anam returned an invalid session response.")
        logger.info("Anam session token created for authenticated Ava user")
        return {"sessionToken": session_token}
    except urllib.error.HTTPError as error:
        logger.error("Anam session-token request failed with HTTP %s", error.code)
        if error.code == 429:
            raise HTTPException(status_code=429, detail="Anam is temporarily rate limiting requests.")
        raise HTTPException(status_code=502, detail="Anam could not create a session token.")
    except (urllib.error.URLError, TimeoutError):
        logger.exception("Could not connect to Anam session-token API")
        raise HTTPException(status_code=502, detail="Could not connect to Anam.")
    except (json.JSONDecodeError, UnicodeDecodeError):
        logger.exception("Anam returned an unreadable session-token response")
        raise HTTPException(status_code=502, detail="Anam returned an unreadable response.")


@app.get("/v1/me")
def current_user(user_id: str = Depends(require_user)) -> dict[str, str | bool]:
    return {"authenticated": True, "user_id": user_id}


@app.get("/v1/memories")
def list_memories(user_id: str = Depends(require_user)) -> list[dict[str, str]]:
    with db() as connection:
        rows = connection.execute(
            "SELECT id, content, created_at, updated_at FROM memories WHERE user_id = ? ORDER BY created_at DESC",
            (user_id,),
        ).fetchall()
    return [dict(row) for row in rows]


@app.post("/v1/memories", status_code=201)
def create_memory(payload: MemoryInput, user_id: str = Depends(require_user)) -> dict[str, str]:
    now, memory_id = datetime.now(timezone.utc).isoformat(), str(uuid4())
    with db() as connection:
        connection.execute(
            "INSERT INTO memories(id, user_id, content, created_at, updated_at) VALUES (?, ?, ?, ?, ?)",
            (memory_id, user_id, payload.content, now, now),
        )
    return {"id": memory_id, "content": payload.content, "created_at": now, "updated_at": now}


@app.delete("/v1/memories/{memory_id}")
def delete_memory(memory_id: str, user_id: str = Depends(require_user)) -> dict[str, bool]:
    with db() as connection:
        cursor = connection.execute("DELETE FROM memories WHERE id = ? AND user_id = ?", (memory_id, user_id))
    if cursor.rowcount == 0:
        raise HTTPException(status_code=404, detail="Memory not found")
    return {"deleted": True}


@app.post("/v1/chat")
def chat(payload: ChatInput, user_id: str = Depends(require_user)) -> dict[str, str]:
    now = datetime.now(timezone.utc).isoformat()
    conversation_id = payload.conversation_id or str(uuid4())
    with db() as connection:
        if payload.conversation_id:
            owner = connection.execute(
                "SELECT id FROM conversations WHERE id = ? AND user_id = ?", (conversation_id, user_id)
            ).fetchone()
            if owner is None:
                raise HTTPException(status_code=404, detail="Conversation not found")
        else:
            connection.execute(
                "INSERT INTO conversations(id, user_id, created_at, updated_at) VALUES (?, ?, ?, ?)",
                (conversation_id, user_id, now, now),
            )
        rows = connection.execute(
            "SELECT role, content FROM chat_messages WHERE conversation_id = ? AND user_id = ? ORDER BY created_at DESC LIMIT 12",
            (conversation_id, user_id),
        ).fetchall()
    history = [{"role": row["role"], "content": row["content"]} for row in reversed(rows)]
    history.append({"role": "user", "content": payload.message.strip()})
    answer = request_ai_reply(history)
    with db() as connection:
        connection.executemany(
            "INSERT INTO chat_messages(id, conversation_id, user_id, role, content, created_at) VALUES (?, ?, ?, ?, ?, ?)",
            [
                (str(uuid4()), conversation_id, user_id, "user", payload.message.strip(), now),
                (str(uuid4()), conversation_id, user_id, "assistant", answer, datetime.now(timezone.utc).isoformat()),
            ],
        )
        connection.execute("UPDATE conversations SET updated_at = ? WHERE id = ? AND user_id = ?", (datetime.now(timezone.utc).isoformat(), conversation_id, user_id))
    return {"conversation_id": conversation_id, "reply": answer}
