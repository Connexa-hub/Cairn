from datetime import datetime

from pydantic import BaseModel, EmailStr, Field, field_validator


class _EmailRequest(BaseModel):
    # 254 is the maximum length of a valid email address (RFC 5321 path).
    email: EmailStr = Field(max_length=254)

    @field_validator("email", mode="after")
    @classmethod
    def _normalize_email(cls, value: str) -> str:
        # EmailStr lowercases the domain but preserves local-part case, which
        # would let "Mixed@example.com" and "mixed@example.com" register as
        # two different accounts. Treat addresses case-insensitively.
        return value.strip().lower()


# bcrypt only consumes the first 72 bytes (see app/core/security.py), so
# anything far beyond that is pointless to accept; 128 chars is a sane cap
# that also bounds hashing cost per request. Same cap on login so the two
# endpoints agree on what a password can look like.
_PASSWORD_MAX_LENGTH = 128


class RegisterRequest(_EmailRequest):
    password: str = Field(min_length=8, max_length=_PASSWORD_MAX_LENGTH)


class LoginRequest(_EmailRequest):
    password: str = Field(min_length=1, max_length=_PASSWORD_MAX_LENGTH)


class TokenResponse(BaseModel):
    access_token: str
    token_type: str = "bearer"


class UserResponse(BaseModel):
    id: str
    email: EmailStr
    created_at: datetime

    class Config:
        from_attributes = True


class BackupMetaResponse(BaseModel):
    id: str
    filename: str
    device_name: str | None
    size_bytes: int
    schema_version: int
    created_at: datetime

    class Config:
        from_attributes = True


class HealthResponse(BaseModel):
    status: str
