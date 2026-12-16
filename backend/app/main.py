from fastapi import FastAPI, Request
from fastapi.middleware.cors import CORSMiddleware

from app.db.session import Base, engine
from app.models import models  # noqa: F401 ensures models are registered before create_all
from app.models.schemas import HealthResponse
from app.routers import auth, backup

Base.metadata.create_all(bind=engine)

app = FastAPI(
    title="Cairn Backup Service",
    description=(
        "A minimal, zero-knowledge backup/restore service for the Cairn "
        "Android app. Stores only encrypted blobs; has no capability to "
        "decrypt user data."
    ),
    version="1.0.0",
)

# CORS: origins stay permissive because this is a bearer-token API with no
# cookies, so there is no ambient session a cross-site page could ride —
# a caller still needs the user's token, which only the app holds. Methods
# and headers are narrowed to exactly what the app uses. If a cookie-based
# web dashboard is ever added, pin allow_origins to that dashboard instead.
app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_credentials=False,
    allow_methods=["GET", "POST", "DELETE", "OPTIONS"],
    allow_headers=["Authorization", "Content-Type"],
)


@app.middleware("http")
async def security_headers(request: Request, call_next):
    response = await call_next(request)
    response.headers["X-Content-Type-Options"] = "nosniff"
    response.headers["X-Frame-Options"] = "DENY"
    # frame-ancestors only: a stricter default-src would break the
    # generated /docs page, and this API serves no HTML of its own.
    response.headers["Content-Security-Policy"] = "frame-ancestors 'none'"
    response.headers["Referrer-Policy"] = "no-referrer"
    # Auth tokens and encrypted backups must never sit in a shared cache.
    response.headers["Cache-Control"] = "no-store"
    return response


app.include_router(auth.router)
app.include_router(backup.router)


@app.get("/health", response_model=HealthResponse, tags=["health"])
def health():
    return HealthResponse(status="ok")
