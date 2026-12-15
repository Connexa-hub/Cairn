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

from fastapi.testclient import TestClient  # noqa: E402

from app.main import app  # noqa: E402

client = TestClient(app)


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


def _upload(headers, payload=b"totally-encrypted-bytes-not-really-but-opaque-to-server",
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
    assert meta["size_bytes"] == len(b"totally-encrypted-bytes-not-really-but-opaque-to-server")
    backup_id = meta["id"]

    r = client.get("/backup/list", headers=headers)
    assert r.status_code == 200
    assert any(b["id"] == backup_id for b in r.json())

    r = client.get(f"/backup/download/{backup_id}", headers=headers)
    assert r.status_code == 200
    assert r.content == b"totally-encrypted-bytes-not-really-but-opaque-to-server"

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
    assert _upload(headers, payload=b"x" * (1024 * 1024 + 1)).status_code == 413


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
