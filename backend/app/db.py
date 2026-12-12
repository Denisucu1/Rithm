"""Database engine, session management and API-key synchronization."""

from __future__ import annotations

from sqlalchemy.engine import Engine
from sqlmodel import Session, SQLModel, create_engine, select

from app.models import ApiKey, User


def create_db_engine(db_url: str) -> Engine:
    connect_args = {"check_same_thread": False} if db_url.startswith("sqlite") else {}
    return create_engine(db_url, connect_args=connect_args)


def init_db(engine: Engine) -> None:
    SQLModel.metadata.create_all(engine)


def sync_api_keys(engine: Engine, api_key_map: dict[str, str]) -> None:
    """Ensure every user_id:key pair from RITM_API_KEYS exists in SQLite."""
    if not api_key_map:
        return
    with Session(engine) as session:
        for api_key, user_id in api_key_map.items():
            user = session.get(User, user_id)
            if user is None:
                session.add(User(user_id=user_id))
                session.flush()
            existing_key = session.get(ApiKey, api_key)
            if existing_key is None:
                session.add(ApiKey(key=api_key, user_id=user_id))
            elif existing_key.user_id != user_id:
                existing_key.user_id = user_id
        session.commit()


def lookup_api_key(session: Session, api_key: str) -> str | None:
    """Return user_id associated with an API key, or None."""
    row = session.get(ApiKey, api_key)
    return row.user_id if row is not None else None


def user_exists(session: Session, user_id: str) -> bool:
    """Return True if user_id has a User row or configured ApiKey."""
    if session.get(User, user_id) is not None:
        return True
    stmt = select(ApiKey).where(ApiKey.user_id == user_id)
    return session.exec(stmt).first() is not None
