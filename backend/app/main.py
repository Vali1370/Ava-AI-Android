import sqlite3
from contextlib import contextmanager
from datetime import datetime, timezone
from typing import Iterator
from uuid import uuid4

from fastapi import Depends, FastAPI, Header, HTTPException
from pydantic import BaseModel, Field
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    api_token: str = Field(default="", alias="AVA_API_TOKEN")
    database_path: str = Field(default="./ava_memory.sqlite3", alias="AVA_DATABASE_PATH")
    model_config = SettingsConfigDict(env_file=".env", extra="ignore")


settings = Settings()
app = FastAPI(title="Ava AI API", version="0.1.0")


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
                content TEXT NOT NULL,
                created_at TEXT NOT NULL,
                updated_at TEXT NOT NULL
            )
        """)


@app.on_event("startup")
def startup() -> None:
    initialize_database()


def require_token(authorization: str | None = Header(default=None)) -> None:
    if not settings.api_token:
        raise HTTPException(status_code=503, detail="Server API token is not configured")
    if authorization != f"Bearer {settings.api_token}":
        raise HTTPException(status_code=401, detail="Unauthorized")


class MemoryInput(BaseModel):
    content: str = Field(min_length=1, max_length=4000)


@app.get("/health")
def health() -> dict[str, str]:
    return {"status": "ok", "service": "ava-ai-api"}


@app.get("/v1/memories", dependencies=[Depends(require_token)])
def list_memories() -> list[dict[str, str]]:
    with db() as connection:
        rows = connection.execute(
            "SELECT id, content, created_at, updated_at FROM memories ORDER BY created_at DESC"
        ).fetchall()
    return [dict(row) for row in rows]


@app.post("/v1/memories", dependencies=[Depends(require_token)], status_code=201)
def create_memory(payload: MemoryInput) -> dict[str, str]:
    now = datetime.now(timezone.utc).isoformat()
    memory_id = str(uuid4())
    with db() as connection:
        connection.execute(
            "INSERT INTO memories(id, content, created_at, updated_at) VALUES (?, ?, ?, ?)",
            (memory_id, payload.content, now, now),
        )
    return {"id": memory_id, "content": payload.content, "created_at": now, "updated_at": now}


@app.delete("/v1/memories/{memory_id}", dependencies=[Depends(require_token)])
def delete_memory(memory_id: str) -> dict[str, bool]:
    with db() as connection:
        cursor = connection.execute("DELETE FROM memories WHERE id = ?", (memory_id,))
    if cursor.rowcount == 0:
        raise HTTPException(status_code=404, detail="Memory not found")
    return {"deleted": True}


@app.post("/v1/chat", dependencies=[Depends(require_token)])
def chat_placeholder() -> dict[str, str]:
    return {"status": "not_configured", "message": "LLM provider integration is not configured yet."}
