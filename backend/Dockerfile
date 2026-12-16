# Pinned to the bookworm variant of the 3.12 slim image so base-OS
# changes only arrive when this line is deliberately bumped.
FROM python:3.12-slim-bookworm

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    PIP_NO_CACHE_DIR=1 \
    PIP_DISABLE_PIP_VERSION_CHECK=1

WORKDIR /app

# No apt build deps: every requirement ships a manylinux wheel for this
# platform (psycopg2-binary, bcrypt and cryptography included), so gcc /
# libpq-dev are not needed and the image stays lean.
COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt

COPY app ./app

# Run unprivileged; the app needs no writable paths (backup blobs live in
# Postgres, not on disk — Render's free web services have no persistent
# disk anyway).
RUN useradd --create-home --uid 10001 appuser \
    && chown -R appuser:appuser /app
USER appuser

# Render injects $PORT at runtime; default to 8000 for local docker run.
ENV PORT=8000
EXPOSE 8000

# Stdlib-only health check (no curl in the slim image) against the same
# /health endpoint Render polls.
HEALTHCHECK --interval=30s --timeout=5s --start-period=20s --retries=3 \
    CMD python -c "import os, urllib.request; urllib.request.urlopen('http://127.0.0.1:' + os.environ.get('PORT', '8000') + '/health', timeout=4)"

CMD ["sh", "-c", "exec uvicorn app.main:app --host 0.0.0.0 --port ${PORT:-8000}"]
