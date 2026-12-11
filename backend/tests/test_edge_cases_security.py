import io
from pathlib import Path
import tempfile

from fastapi.testclient import TestClient
import pytest
from sqlalchemy import create_engine, event
from sqlalchemy.orm import sessionmaker

import app.api.documents as api_docs_mod
import app.api.subjects as api_subj_mod
from app.database.session import Base, get_db
from app.main import app
from app.models.entities import DocumentChunk, User
import app.services.rag_service as rag_mod
from app.services.retrieval_service import VectorIndexStore
import app.services.retrieval_service as retrieval_mod


@pytest.fixture(scope="module")
def security_env():
    orig_retrieval_vs = retrieval_mod.vector_store
    orig_rag_vs = rag_mod.vector_store
    orig_docs_vs = api_docs_mod.vector_store
    orig_subj_vs = api_subj_mod.vector_store
    orig_rag_session = rag_mod.SessionLocal
    orig_overrides = dict(app.dependency_overrides)

    with tempfile.TemporaryDirectory() as tmp_dir:
        tmp_path = Path(tmp_dir)
        engine = create_engine(
            f"sqlite:///{(tmp_path / 'sec_test.db').as_posix()}",
            connect_args={"check_same_thread": False},
            future=True,
        )

        @event.listens_for(engine, "connect")
        def _fk_pragma(dbapi_conn, _rec):
            cur = dbapi_conn.cursor()
            cur.execute("PRAGMA foreign_keys=ON;")
            cur.close()

        SecSessionLocal = sessionmaker(autocommit=False, autoflush=False, bind=engine)
        Base.metadata.create_all(bind=engine)

        sec_vs = VectorIndexStore()
        sec_vs.db_file = tmp_path / "sec_vectors.sqlite"
        sec_vs._init_store()

        retrieval_mod.vector_store = sec_vs
        rag_mod.vector_store = sec_vs
        api_docs_mod.vector_store = sec_vs
        api_subj_mod.vector_store = sec_vs
        rag_mod.SessionLocal = SecSessionLocal

        def override_get_db():
            db = SecSessionLocal()
            try:
                yield db
            finally:
                db.close()

        app.dependency_overrides[get_db] = override_get_db
        try:
            with TestClient(app) as client:
                yield {
                    "client": client,
                    "session_factory": SecSessionLocal,
                    "vector_store": sec_vs,
                }
        finally:
            retrieval_mod.vector_store = orig_retrieval_vs
            rag_mod.vector_store = orig_rag_vs
            api_docs_mod.vector_store = orig_docs_vs
            api_subj_mod.vector_store = orig_subj_vs
            rag_mod.SessionLocal = orig_rag_session
            app.dependency_overrides.clear()
            app.dependency_overrides.update(orig_overrides)
            engine.dispose()


def test_password_bcrypt_hashing_and_unauthenticated_protection(security_env):
    client: TestClient = security_env["client"]
    SessionFactory = security_env["session_factory"]

    raw_pass = "PlainSecret!2026"
    reg = client.post(
        "/api/auth/register",
        json={
            "full_name": "Security User A",
            "email": "sec_a@example.com",
            "password": raw_pass,
        },
    )
    assert reg.status_code == 201

    # Xác nhận mật khẩu lưu dạng bcrypt ($2b$), không bao giờ lưu plaintext
    with SessionFactory() as db:
        u = db.query(User).filter(User.email == "sec_a@example.com").first()
        assert u is not None
        assert u.password_hash != raw_pass
        assert u.password_hash.startswith("$2")

    # Truy cập các API không có JWT phải bị từ chối (401/403)
    for ep in ("/api/subjects", "/api/documents", "/api/conversations", "/api/progress/overview"):
        unauth = client.get(ep)
        assert unauth.status_code in (401, 403)


def test_duplicate_file_corrupted_pdf_failed_status_and_vector_cleanup(security_env):
    client: TestClient = security_env["client"]
    SessionFactory = security_env["session_factory"]
    vs: VectorIndexStore = security_env["vector_store"]

    u_a = client.post(
        "/api/auth/login",
        json={"email": "sec_a@example.com", "password": "PlainSecret!2026"},
    ).json()
    u_b = client.post(
        "/api/auth/register",
        json={
            "full_name": "Security User B",
            "email": "sec_b@example.com",
            "password": "OtherUser!2026",
        },
    ).json()
    ha = {"Authorization": f"Bearer {u_a['access_token']}"}
    hb = {"Authorization": f"Bearer {u_b['access_token']}"}

    subj_a = client.post(
        "/api/subjects",
        headers=ha,
        json={"name": "An toàn thông tin", "description": "Kiểm thử bảo mật"},
    ).json()
    sid_a = subj_a["id"]

    # 1. Upload file PDF bị hỏng -> Trạng thái FAILED, có processing_error, chặn dùng cho Tóm tắt/Flashcard
    corrupt_up = client.post(
        "/api/documents/upload",
        headers=ha,
        data={"subject_id": str(sid_a), "process_sync": "true"},
        files={"file": ("broken_file.pdf", io.BytesIO(b"%PDF-1.4 CORRUPTED DATA"), "application/pdf")},
    )
    assert corrupt_up.status_code == 201
    corrupt_doc = corrupt_up.json()
    assert corrupt_doc["processing_status"] == "FAILED"
    assert corrupt_doc["processing_error"]

    sum_on_failed = client.post(
        "/api/summaries/generate",
        headers=ha,
        json={"document_id": corrupt_doc["id"], "summary_mode": "SHORT"},
    )
    assert sum_on_failed.status_code == 400

    fc_on_failed = client.post(
        "/api/flashcards/generate",
        headers=ha,
        json={"subject_id": sid_a, "document_id": corrupt_doc["id"], "count": 3},
    )
    assert fc_on_failed.status_code == 400

    # 2. Upload file hợp lệ + Kiểm tra chặn tải trùng nội dung SHA-256 (409 Conflict)
    valid_bytes = (
        "Mã hóa đối xứng AES sử dụng khóa 128, 192 hoặc 256 bit để bảo mật dữ liệu tốc độ cao."
    ).encode("utf-8")
    ok_up = client.post(
        "/api/documents/upload",
        headers=ha,
        data={"subject_id": str(sid_a), "process_sync": "true"},
        files={"file": ("aes_crypto.txt", io.BytesIO(valid_bytes), "text/plain")},
    )
    assert ok_up.status_code == 201
    ok_doc = ok_up.json()
    assert ok_doc["processing_status"] == "COMPLETED"

    dup_up = client.post(
        "/api/documents/upload",
        headers=ha,
        data={"subject_id": str(sid_a), "process_sync": "true"},
        files={"file": ("aes_copy.txt", io.BytesIO(valid_bytes), "text/plain")},
    )
    assert dup_up.status_code == 409

    # 3. Kiểm tra chống truy cập chéo từ User B sang tài nguyên của User A
    assert client.get(f"/api/documents/{ok_doc['id']}", headers=hb).status_code == 404
    assert client.delete(f"/api/documents/{ok_doc['id']}", headers=hb).status_code == 404
    assert client.get(f"/api/progress/subjects/{sid_a}", headers=hb).status_code == 404
    assert (
        client.post(
            "/api/chat",
            headers=hb,
            json={"subject_id": sid_a, "question": "AES dùng khóa bao nhiêu bit?"},
        ).status_code
        == 404
    )

    # 4. Xóa tài liệu hợp lệ -> Phải xóa sạch cả DocumentChunk trong SQLite lẫn Vector trong VectorIndexStore
    del_resp = client.delete(f"/api/documents/{ok_doc['id']}", headers=ha)
    assert del_resp.status_code == 200

    with SessionFactory() as db:
        rem_chunks = db.query(DocumentChunk).filter(DocumentChunk.document_id == ok_doc["id"]).count()
        assert rem_chunks == 0

    with vs._connect() as conn:
        vec_cnt = conn.execute(
            "SELECT COUNT(*) FROM chunk_vectors WHERE document_id = ?;",
            (ok_doc["id"],),
        ).fetchone()[0]
        assert vec_cnt == 0

    # Hỏi đáp sau khi không còn tài liệu COMPLETED nào phải trả 400 rõ ràng
    chat_after_del = client.post(
        "/api/chat",
        headers=ha,
        json={"subject_id": sid_a, "question": "AES dùng khóa bao nhiêu bit?"},
    )
    assert chat_after_del.status_code == 400
