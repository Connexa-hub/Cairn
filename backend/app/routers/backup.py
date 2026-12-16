import re
import uuid

from fastapi import APIRouter, Depends, File, Form, HTTPException, UploadFile, status
from fastapi.responses import Response
from sqlalchemy.orm import Session, defer

from app.core.config import settings
from app.core.deps import get_current_user
from app.db.session import get_db
from app.models.models import Backup, User
from app.models.schemas import BackupMetaResponse

router = APIRouter(prefix="/backup", tags=["backup"])

# On-device backup format magics (BackupCrypto in the Android app). Only
# the 6-byte prefix is ever inspected — enough to refuse arbitrary file
# storage on this service and to record the format version. The rest of
# the blob is opaque ciphertext and is never parsed or decrypted here.
_MAGIC_TO_SCHEMA_VERSION = {b"CAIRN1": 1, b"CAIRN2": 2}
_MAGIC_LEN = 6

_MAX_FILENAME_LEN = 255
_MAX_DEVICE_NAME_LEN = 128


def _safe_filename(filename: str | None) -> str:
    """Reduce a client-supplied filename to a plain basename.

    The stored name is later echoed in a Content-Disposition header and
    may be used by the client when saving a restore, so strip any path
    components, quotes, and control characters (incl. CR/LF).
    """
    name = re.split(r"[/\\]", filename or "")[-1]
    name = re.sub(r'[\x00-\x1f\x7f"]', "", name).strip()
    return (name or "backup.enc")[:_MAX_FILENAME_LEN]


def _clean_device_name(device_name: str | None) -> str:
    name = re.sub(r"[\x00-\x1f\x7f]", "", device_name or "").strip()
    return (name or "Unknown device")[:_MAX_DEVICE_NAME_LEN]


@router.post("/upload", response_model=BackupMetaResponse)
async def upload_backup(
    file: UploadFile = File(...),
    device_name: str = Form(default="Unknown device"),
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    """
    Accepts an already-encrypted blob (AES-256-GCM ciphertext + header,
    produced on-device by BackupCrypto) and stores it as a bytea column in
    Postgres. This endpoint never sees, needs, or could derive the
    passphrase used to encrypt it — it just stores bytes.

    Stored in the database rather than on disk deliberately: Render's
    free-tier web services have no persistent disk, but the free Postgres
    database does persist, so this is what keeps backups durable on the
    free tier.
    """
    max_bytes = settings.max_upload_mb * 1024 * 1024

    chunks = []
    size = 0
    schema_version = None
    while chunk := await file.read(1024 * 1024):
        size += len(chunk)
        if size > max_bytes:
            raise HTTPException(
                status_code=status.HTTP_413_REQUEST_ENTITY_TOO_LARGE,
                detail=f"Backup exceeds {settings.max_upload_mb}MB limit",
            )
        chunks.append(chunk)
        if schema_version is None and size >= _MAGIC_LEN:
            # Check the format magic as soon as enough bytes have arrived
            # so a non-Cairn upload is refused without reading it all.
            magic = b"".join(chunks)[:_MAGIC_LEN]
            schema_version = _MAGIC_TO_SCHEMA_VERSION.get(magic)
            if schema_version is None:
                raise HTTPException(
                    status_code=status.HTTP_400_BAD_REQUEST,
                    detail="Not a Cairn backup file",
                )
    if size == 0:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Backup file is empty",
        )
    if schema_version is None:
        # Shorter than the magic itself — cannot be a Cairn backup.
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Not a Cairn backup file",
        )
    data = b"".join(chunks)

    backup = Backup(
        id=str(uuid.uuid4()),
        user_id=current_user.id,
        filename=_safe_filename(file.filename),
        data=data,
        device_name=_clean_device_name(device_name),
        size_bytes=size,
        schema_version=schema_version,
    )
    db.add(backup)
    db.commit()
    db.refresh(backup)
    return backup


@router.get("/list", response_model=list[BackupMetaResponse])
def list_backups(current_user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    # defer(data): listing metadata must not pull every encrypted blob
    # (up to max_upload_mb each) out of the database into memory.
    return (
        db.query(Backup)
        .options(defer(Backup.data))
        .filter(Backup.user_id == current_user.id)
        .order_by(Backup.created_at.desc())
        .all()
    )


@router.get("/download/{backup_id}")
def download_backup(
    backup_id: str,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    backup = (
        db.query(Backup)
        .filter(Backup.id == backup_id, Backup.user_id == current_user.id)
        .first()
    )
    if not backup:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Backup not found")

    return Response(
        content=backup.data,
        media_type="application/octet-stream",
        headers={"Content-Disposition": f'attachment; filename="{_safe_filename(backup.filename)}"'},
    )


@router.delete("/{backup_id}", status_code=status.HTTP_204_NO_CONTENT)
def delete_backup(
    backup_id: str,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    backup = (
        db.query(Backup)
        .filter(Backup.id == backup_id, Backup.user_id == current_user.id)
        .first()
    )
    if not backup:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Backup not found")

    db.delete(backup)
    db.commit()
    return None
