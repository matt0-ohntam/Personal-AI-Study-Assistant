from contextlib import asynccontextmanager
import logging

from fastapi import FastAPI, Request, status
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import JSONResponse

from app.api import (
    auth,
    chat,
    documents,
    exams,
    flashcards,
    progress,
    subjects,
    summaries,
)
from app.core.config import settings
from app.database.session import Base, engine
import app.models  # noqa: F401 - Đăng ký đầy đủ metadata của các bảng ORM
from app.services.embedding_service import AIConfigurationError

logging.basicConfig(
    level=logging.INFO,
    format="%(asctime)s | %(levelname)s | %(name)s | %(message)s",
)


@asynccontextmanager
async def lifespan(_app: FastAPI):
    Base.metadata.create_all(bind=engine)
    settings.uploads_path.mkdir(parents=True, exist_ok=True)
    settings.vectordb_path.mkdir(parents=True, exist_ok=True)
    yield


app = FastAPI(
    title=settings.APP_NAME,
    version="1.0.0",
    description=(
        "Backend REST API & Mobile RAG Pipeline cho ứng dụng Android "
        "Personal AI Study Assistant (Java + XML + SQLite)."
    ),
    lifespan=lifespan,
)

app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_credentials=True,
    allow_methods=["*"],
    allow_headers=["*"],
)


@app.exception_handler(AIConfigurationError)
async def ai_config_exception_handler(_request: Request, exc: AIConfigurationError):
    return JSONResponse(
        status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
        content={"detail": str(exc)},
    )


@app.get("/api/health", tags=["System"])
def health_check():
    return {
        "status": "ok",
        "app": settings.APP_NAME,
        "ai_configured": bool((settings.GEMINI_API_KEY or "").strip()),
        "generation_model": settings.GEMINI_GENERATION_MODEL,
        "embedding_model": settings.GEMINI_EMBEDDING_MODEL,
    }


app.include_router(auth.router)
app.include_router(subjects.router)
app.include_router(documents.router)
app.include_router(chat.router)
app.include_router(summaries.router)
app.include_router(exams.router)
app.include_router(flashcards.router)
app.include_router(progress.router)
