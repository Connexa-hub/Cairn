from pydantic import field_validator
from pydantic_settings import BaseSettings


class Settings(BaseSettings):
    """
    All configuration comes from environment variables (see .env.example).
    Nothing here ever configures encryption of the *contents* of a backup —
    this service only ever stores and serves opaque ciphertext blobs that
    were already encrypted on the user's device.
    """
    # Required, with no default: a known fallback secret would let anyone
    # forge auth tokens if JWT_SECRET were forgotten in deployment. Fail
    # fast at startup instead. Generate one with: openssl rand -hex 32
    jwt_secret: str
    jwt_algorithm: str = "HS256"

    @field_validator("jwt_secret")
    @classmethod
    def _reject_placeholder_secret(cls, value: str) -> str:
        if not value.strip():
            raise ValueError(
                "JWT_SECRET is empty; generate a real secret with: openssl rand -hex 32"
            )
        if value.strip().lower().startswith(("changeme", "change-me", "change_me")):
            raise ValueError(
                "JWT_SECRET is still set to a placeholder value; "
                "generate a real secret with: openssl rand -hex 32"
            )
        return value
    access_token_expire_minutes: int = 10080  # 7 days

    # Sliding-window rate limit on /auth/login and /auth/register, keyed
    # by client IP + email (see app/core/rate_limit.py). Set
    # AUTH_RATE_LIMIT_ENABLED=false to disable (tests do this via
    # monkeypatching/reset rather than env).
    auth_rate_limit_enabled: bool = True
    auth_rate_limit_attempts: int = 10
    auth_rate_limit_window_seconds: int = 300  # 5 minutes

    database_url: str = "sqlite:///./cairn_backend.db"
    # Backup blobs are stored as bytea rows in this same database (see
    # app/models/models.py — Backup.data), not on disk — Render's free-tier
    # web services have no persistent disk, so this keeps storage durable
    # without needing a paid plan. max_upload_mb should stay modest on a
    # free-tier Postgres instance (~1GB total storage).
    max_upload_mb: int = 50

    class Config:
        env_file = ".env"


settings = Settings()
