from pathlib import Path
from typing import Generator

from sqlalchemy import create_engine, event
from sqlalchemy.orm import DeclarativeBase, Session, sessionmaker

from app.core.config import BASE_DIR, settings


def _resolve_database_url(raw_url: str) -> str:
    if raw_url.startswith("sqlite:///./"):
        rel = raw_url[len("sqlite:///./"):]
        abs_db_path = (BASE_DIR / rel).resolve()
        abs_db_path.parent.mkdir(parents=True, exist_ok=True)
        return f"sqlite:///{abs_db_path.as_posix()}"
    if raw_url.startswith("sqlite:///"):
        db_file = Path(raw_url[len("sqlite:///"):])
        db_file.parent.mkdir(parents=True, exist_ok=True)
    return raw_url


RESOLVED_DB_URL = _resolve_database_url(settings.DATABASE_URL)

connect_args = {"check_same_thread": False} if RESOLVED_DB_URL.startswith("sqlite") else {}
engine = create_engine(RESOLVED_DB_URL, connect_args=connect_args, future=True)

if RESOLVED_DB_URL.startswith("sqlite"):
    @event.listens_for(engine, "connect")
    def _enable_sqlite_foreign_keys(dbapi_connection, _connection_record):
        cursor = dbapi_connection.cursor()
        cursor.execute("PRAGMA foreign_keys=ON;")
        cursor.close()


SessionLocal = sessionmaker(autocommit=False, autoflush=False, bind=engine, class_=Session)


class Base(DeclarativeBase):
    pass


def get_db() -> Generator[Session, None, None]:
    db = SessionLocal()
    try:
        yield db
    finally:
        db.close()
