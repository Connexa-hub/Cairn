import io
import os
import tempfile

# Point the app at a brand-new database file for every test run, before
# importing it. A fixed path made the suite pass only once: the second run
# collided with the first run's registered users (409 where 201 was
# expected). MAX_UPLOAD_MB=1 keeps the oversize-upload test small.
_fd, _db_path = tempfile.mkstemp(prefix="cairn_test_", suffix=".db")
os.close(_fd)
os.environ["DATABASE_URL"] = f"sqlite:///{_db_path}"
os.environ["JWT_SECRET"] = "test-secret"
os.environ["MAX_UPLOAD_MB"] = "1"

import pytest  # noqa: E402
from fastapi.testclient import TestClient  # noqa: E402

from app.core.config import settings  # noqa: E402
from app.core.rate_limit import reset_rate_limits  # noqa: E402
from app.main import app  # noqa: E402

client = TestClient(app)


@pytest.fixture(autouse=True)
def _reset_rate_limits():
    # Auth attempts are counted per IP+email in-process; without a reset,
    # earlier tests would consume later tests' allowance.
    reset_rate_limits()
    yield
    reset_rate_limits()


def test_health():
    r = client.get("/health")
    assert r.status_code == 200
    assert r.json() == {"status": "ok"}


def test_register_login_me():
    r = client.post("/auth/register", json={"email": "a@example.com", "password": "hunter22222"})
    assert r.status_code == 201
    assert r.json()["email"] == "a@example.com"

    # Duplicate registration is rejected
    r_dup = client.post("/auth/register", json={"email": "a@example.com", "password": "hunter22222"})
    assert r_dup.status_code == 409

    r = client.post("/auth/login", json={"email": "a@example.com", "password": "hunter22222"})
    assert r.status_code == 200
    token = r.json()["access_token"]

    r = client.get("/auth/me", headers={"Authorization": f"Bearer {token}"})
    assert r.status_code == 200
    assert r.json()["email"] == "a@example.com"


def test_email_is_case_insensitive():
    r = client.post("/auth/register", json={"email": "Mixed@Example.com", "password": "hunter22222"})
    assert r.status_code == 201
    assert r.json()["email"] == "mixed@example.com"

    # Same address in different case is the same account, not a new one.
    r_dup = client.post("/auth/register", json={"email": "MIXED@example.com", "password": "hunter22222"})
    assert r_dup.status_code == 409

    r = client.post("/auth/login", json={"email": "mixed@EXAMPLE.com", "password": "hunter22222"})
    assert r.status_code == 200


def test_login_rejects_wrong_password_and_unknown_email():
    client.post("/auth/register", json={"email": "c@example.com", "password": "hunter22222"})

    r = client.post("/auth/login", json={"email": "c@example.com", "password": "wrong-password"})
    assert r.status_code == 401

    r = client.post("/auth/login", json={"email": "nobody@example.com", "password": "hunter22222"})
    assert r.status_code == 401


def test_register_rejects_short_password_and_bad_email():
    r = client.post("/auth/register", json={"email": "d@example.com", "password": "short"})
    assert r.status_code == 422

    r = client.post("/auth/register", json={"email": "not-an-email", "password": "hunter22222"})
    assert r.status_code == 422


def _login(email="b@example.com", password="hunter22222"):
    client.post("/auth/register", json={"email": email, "password": password})
    r = client.post("/auth/login", json={"email": email, "password": password})
    return r.json()["access_token"]


def _upload(headers, payload=b"CAIRN1totally-encrypted-bytes-opaque-to-server",
            filename="cairn_backup.enc"):
    return client.post(
        "/backup/upload",
        headers=headers,
        files={"file": (filename, io.BytesIO(payload), "application/octet-stream")},
        data={"device_name": "Pixel 8"},
    )


def test_backup_upload_list_download_delete():
    token = _login()
    headers = {"Authorization": f"Bearer {token}"}

    r = _upload(headers)
    assert r.status_code == 200
    meta = r.json()
    assert meta["device_name"] == "Pixel 8"
    assert meta["size_bytes"] == len(b"CAIRN1totally-encrypted-bytes-opaque-to-server")
    assert meta["schema_version"] == 1
    backup_id = meta["id"]

    r = client.get("/backup/list", headers=headers)
    assert r.status_code == 200
    assert any(b["id"] == backup_id for b in r.json())

    r = client.get(f"/backup/download/{backup_id}", headers=headers)
    assert r.status_code == 200
    assert r.content == b"CAIRN1totally-encrypted-bytes-opaque-to-server"

    r = client.delete(f"/backup/{backup_id}", headers=headers)
    assert r.status_code == 204

    r = client.get("/backup/list", headers=headers)
    assert all(b["id"] != backup_id for b in r.json())


def test_backup_isolation_between_users():
    owner = {"Authorization": f"Bearer {_login('owner@example.com')}"}
    other = {"Authorization": f"Bearer {_login('other@example.com')}"}

    backup_id = _upload(owner).json()["id"]

    # Another user's backup is indistinguishable from a nonexistent one.
    assert client.get(f"/backup/download/{backup_id}", headers=other).status_code == 404
    assert client.delete(f"/backup/{backup_id}", headers=other).status_code == 404
    assert all(b["id"] != backup_id for b in client.get("/backup/list", headers=other).json())

    assert client.get("/backup/download/does-not-exist", headers=owner).status_code == 404
    assert client.delete("/backup/does-not-exist", headers=owner).status_code == 404


def test_upload_rejects_empty_and_oversize_files():
    headers = {"Authorization": f"Bearer {_login('limits@example.com')}"}

    assert _upload(headers, payload=b"").status_code == 400

    # MAX_UPLOAD_MB=1 for the test run (see top of file).
    assert _upload(headers, payload=b"CAIRN2" + b"x" * (1024 * 1024)).status_code == 413


def test_unauthenticated_backup_access_rejected():
    r = client.get("/backup/list")
    assert r.status_code in (401, 403)

    r = client.get("/backup/list", headers={"Authorization": "Bearer garbage.token.here"})
    assert r.status_code == 401

    r = client.post(
        "/backup/upload",
        files={"file": ("b.enc", io.BytesIO(b"x"), "application/octet-stream")},
    )
    assert r.status_code in (401, 403)


def test_cairn2_upload_download_round_trip():
    headers = {"Authorization": f"Bearer {_login('cairn2@example.com')}"}
    payload = b"CAIRN2" + bytes(range(256)) * 4

    r = _upload(headers, payload=payload)
    assert r.status_code == 200
    meta = r.json()
    assert meta["schema_version"] == 2
    assert meta["size_bytes"] == len(payload)

    r = client.get(f"/backup/download/{meta['id']}", headers=headers)
    assert r.status_code == 200
    assert r.content == payload  # byte-identical


def test_upload_rejects_non_cairn_blobs():
    headers = {"Authorization": f"Bearer {_login('magic@example.com')}"}

    for payload in (b"PK\x03\x04zip-archive-bytes", b"CAIRN3future-format",
                    b"cairn1lowercase-magic", b"CAI", b"random-bytes-here"):
        r = _upload(headers, payload=payload)
        assert r.status_code == 400, payload

    # Nothing was stored.
    assert client.get("/backup/list", headers=headers).json() == []


def test_upload_caps_device_name_and_filename():
    headers = {"Authorization": f"Bearer {_login('caps@example.com')}"}
    r = client.post(
        "/backup/upload",
        headers=headers,
        files={"file": ("a" * 400 + ".enc", io.BytesIO(b"CAIRN1payload"),
                        "application/octet-stream")},
        data={"device_name": "D" * 400},
    )
    assert r.status_code == 200
    meta = r.json()
    assert len(meta["device_name"]) == 128
    assert len(meta["filename"]) == 255


def test_expired_and_forged_tokens_rejected():
    from datetime import datetime, timedelta, timezone

    from jose import jwt as jose_jwt

    token = _login("expiry@example.com")
    claims = jose_jwt.get_unverified_claims(token)
    assert "iat" in claims and "exp" in claims

    past = datetime.now(timezone.utc) - timedelta(minutes=1)
    expired = jose_jwt.encode(
        {"sub": claims["sub"], "iat": past - timedelta(days=7), "exp": past},
        settings.jwt_secret, algorithm=settings.jwt_algorithm,
    )
    r = client.get("/auth/me", headers={"Authorization": f"Bearer {expired}"})
    assert r.status_code == 401

    # Valid signature, but the subject is not a real user.
    ghost = jose_jwt.encode(
        {"sub": "no-such-user-id",
         "exp": datetime.now(timezone.utc) + timedelta(days=1)},
        settings.jwt_secret, algorithm=settings.jwt_algorithm,
    )
    r = client.get("/backup/list", headers={"Authorization": f"Bearer {ghost}"})
    assert r.status_code == 401

    # Signed with the wrong secret.
    forged = jose_jwt.encode(
        {"sub": claims["sub"],
         "exp": datetime.now(timezone.utc) + timedelta(days=1)},
        "attacker-controlled-secret", algorithm=settings.jwt_algorithm,
    )
    r = client.get("/backup/list", headers={"Authorization": f"Bearer {forged}"})
    assert r.status_code == 401


def test_unauthenticated_download_and_delete_rejected():
    owner = {"Authorization": f"Bearer {_login('guard@example.com')}"}
    backup_id = _upload(owner).json()["id"]

    assert client.get(f"/backup/download/{backup_id}").status_code in (401, 403)
    assert client.delete(f"/backup/{backup_id}").status_code in (401, 403)
    # Still there for the owner.
    assert client.get(f"/backup/download/{backup_id}", headers=owner).status_code == 200


def test_password_length_bounds():
    r = client.post("/auth/register",
                    json={"email": "long@example.com", "password": "x" * 129})
    assert r.status_code == 422

    r = client.post("/auth/login",
                    json={"email": "long@example.com", "password": "x" * 129})
    assert r.status_code == 422


def test_security_headers_present():
    r = client.get("/health")
    assert r.headers["x-content-type-options"] == "nosniff"
    assert r.headers["x-frame-options"] == "DENY"
    assert "frame-ancestors 'none'" in r.headers["content-security-policy"]
    assert r.headers["referrer-policy"] == "no-referrer"
    assert r.headers["cache-control"] == "no-store"


def test_login_rate_limit_returns_429(monkeypatch):
    monkeypatch.setattr(settings, "auth_rate_limit_attempts", 3)
    monkeypatch.setattr(settings, "auth_rate_limit_window_seconds", 300)
    client.post("/auth/register",
                json={"email": "limited@example.com", "password": "hunter22222"})

    for _ in range(3):
        r = client.post("/auth/login",
                        json={"email": "limited@example.com", "password": "wrong-password"})
        assert r.status_code == 401

    # Fourth attempt inside the window is throttled, even with the
    # correct password.
    r = client.post("/auth/login",
                    json={"email": "limited@example.com", "password": "hunter22222"})
    assert r.status_code == 429
    assert int(r.headers["retry-after"]) > 0

    # A different account from the same IP is not throttled.
    r = client.post("/auth/login",
                    json={"email": "someone-else@example.com", "password": "hunter22222"})
    assert r.status_code == 401

    # Resetting (as a fresh window would) lets the user back in.
    reset_rate_limits()
    r = client.post("/auth/login",
                    json={"email": "limited@example.com", "password": "hunter22222"})
    assert r.status_code == 200


def test_register_rate_limit_returns_429(monkeypatch):
    monkeypatch.setattr(settings, "auth_rate_limit_attempts", 2)
    body = {"email": "spammy@example.com", "password": "hunter22222"}

    assert client.post("/auth/register", json=body).status_code == 201
    assert client.post("/auth/register", json=body).status_code == 409
    assert client.post("/auth/register", json=body).status_code == 429


def test_rate_limit_can_be_disabled(monkeypatch):
    monkeypatch.setattr(settings, "auth_rate_limit_enabled", False)
    monkeypatch.setattr(settings, "auth_rate_limit_attempts", 1)
    client.post("/auth/register",
                json={"email": "nolimit@example.com", "password": "hunter22222"})

    for _ in range(3):
        r = client.post("/auth/login",
                        json={"email": "nolimit@example.com", "password": "hunter22222"})
        assert r.status_code == 200
