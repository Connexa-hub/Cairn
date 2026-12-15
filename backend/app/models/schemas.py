from datetime import datetime

from pydantic import BaseModel, EmailStr, Field, field_validator


class _EmailRequest(BaseModel):
    email: EmailStr

    @field_validator("email", mode="after")
    @classmethod
    def _normalize_email(cls, value: str) -> str:
        # EmailStr lowercases the domain but preserves local-part case, which
        # would let "Mixed@example.com" and "mixed@example.com" register as
        # two different accounts. Treat addresses case-insensitively.
        return value.strip().lower()


class RegisterRequest(_EmailRequest):
    password: str = Field(min_length=8)


class LoginRequest(_EmailRequest):
    password: str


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
