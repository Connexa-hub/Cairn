from sqlalchemy import create_engine
from sqlalchemy.orm import declarative_base, sessionmaker

from app.core.config import settings

database_url = settings.database_url
# Some Postgres providers hand out legacy postgres:// URLs, which
# SQLAlchemy 2 rejects; normalize to the postgresql:// scheme.
if database_url.startswith("postgres://"):
    database_url = "postgresql://" + database_url[len("postgres://"):]

_is_sqlite = database_url.startswith("sqlite")
connect_args = {"check_same_thread": False} if _is_sqlite else {}
# pool_pre_ping: managed Postgres (e.g. Render) drops idle connections;
# without it the first request after an idle period can fail on a stale
# pooled connection instead of transparently reconnecting.
engine = create_engine(database_url, connect_args=connect_args, pool_pre_ping=not _is_sqlite)
SessionLocal = sessionmaker(autocommit=False, autoflush=False, bind=engine)
Base = declarative_base()


def get_db():
    db = SessionLocal()
    try:
        yield db
    finally:
        db.close()
