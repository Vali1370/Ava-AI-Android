import sqlite3
from contextlib import contextmanager
from datetime import datetime, timezone
from typing import Iterator
from uuid import uuid4

import firebase_admin
from firebase_admin import auth as firebase_auth
from fastapi import Depends, FastAPI, Header, HTTPException
from pydantic import BaseModel, Field
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    firebase_project_id: str = Field(default="", alias="FIREBASE_PROJECT_ID")
    database_path: str = Field(default="./ava_memory.sqlite3", alias="AVA_DATABASE_PATH")
    model_config = SettingsConfigDict(env_file=".env", extra="ignore")


settings = Settings()
app = FastAPI(title="Ava AI API", version="0.3.0")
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
                id TEXT PRIMARY KEY,
                user_id TEXT NOT NULL DEFAULT '',
                content TEXT NOT NULL,
                created_at TEXT NOT NULL,
                updated_at TEXT NOT NULL
            )
        """)
        columns = {
            row["name"] for row in connection.execute("PRAGMA table_info(memories)").fetchall()
        }
        if "user_id" not in columns:
            connection.execute(
                "ALTER TABLE memories ADD COLUMN user_id TEXT NOT NULL DEFAULT ''"
            )
        connection.execute(
            "CREATE INDEX IF NOT EXISTS idx_memories_user_created "
            "ON memories(user_id, created_at DESC)"
        )


@app.on_event("startup")
def startup() -> None:
    global firebase_app
    initialize_database()
    if not settings.firebase_project_id:
        return
    try:
        firebase_app = firebase_admin.get_app()
    except ValueError:
        try:
            # Uses Application Default Credentials. Never place service-account JSON in this repo.
            firebase_app = firebase_admin.initialize_app(
                options={"projectId": settings.firebase_project_id}
            )
        except Exception:
            # Keep health checks available; private API routes return a clear 503 until configured.
            firebase_app = None


def require_user(authorization: str | None = Header(default=None)) -> str:
    if firebase_app is None:
        raise HTTPException(
            status_code=503,
            detail="Firebase Admin is not configured on the server",
        )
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


@app.get("/health")
def health() -> dict[str, str]:
    return {"status": "ok", "service": "ava-ai-api"}


@app.get("/v1/me")
def current_user(user_id: str = Depends(require_user)) -> dict[str, str | bool]:
    """Verify the caller's Firebase ID token and return a minimal identity response."""
    return {"authenticated": True, "user_id": user_id}


@app.get("/v1/memories")
def list_memories(user_id: str = Depends(require_user)) -> list[dict[str, str]]:
    with db() as connection:
        rows = connection.execute(
            "SELECT id, content, created_at, updated_at FROM memories "
            "WHERE user_id = ? ORDER BY created_at DESC",
            (user_id,),
        ).fetchall()
    return [dict(row) for row in rows]


@app.post("/v1/memories", status_code=201)
def create_memory(
    payload: MemoryInput, user_id: str = Depends(require_user)
) -> dict[str, str]:
    now = datetime.now(timezone.utc).isoformat()
    memory_id = str(uuid4())
    with db() as connection:
        connection.execute(
            "INSERT INTO memories(id, user_id, content, created_at, updated_at) "
            "VALUES (?, ?, ?, ?, ?)",
            (memory_id, user_id, payload.content, now, now),
        )
    return {
        "id": memory_id,
        "content": payload.content,
        "created_at": now,
        "updated_at": now,
    }


@app.delete("/v1/memories/{memory_id}")
def delete_memory(
    memory_id: str, user_id: str = Depends(require_user)
) -> dict[str, bool]:
    with db() as connection:
        cursor = connection.execute(
            "DELETE FROM memories WHERE id = ? AND user_id = ?",
            (memory_id, user_id),
        )
    if cursor.rowcount == 0:
        raise HTTPException(status_code=404, detail="Memory not found")
    return {"deleted": True}


@app.post("/v1/chat")
def chat_placeholder(user_id: str = Depends(require_user)) -> dict[str, str]:
    return {
        "status": "not_configured",
        "message": "LLM provider integration is not configured yet.",
    }
