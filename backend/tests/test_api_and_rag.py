import io
import os
from pathlib import Path
import tempfile

from fastapi.testclient import TestClient
import pytest
from sqlalchemy import create_engine, event
from sqlalchemy.orm import sessionmaker

from app.database.session import Base, get_db
from app.main import app
from app.services.retrieval_service import VectorIndexStore
import app.services.retrieval_service as retrieval_mod
import app.api.documents as api_docs_mod
import app.api.subjects as api_subj_mod
import app.services.rag_service as rag_mod


@pytest.fixture(scope="module")
def client_and_env():
    with tempfile.TemporaryDirectory() as tmp_dir:
        tmp_path = Path(tmp_dir)
        test_db_path = tmp_path / "test_backend.db"
        engine = create_engine(
            f"sqlite:///{test_db_path.as_posix()}",
            connect_args={"check_same_thread": False},
            future=True,
        )

        @event.listens_for(engine, "connect")
        def _fk_pragma(dbapi_conn, _rec):
            cur = dbapi_conn.cursor()
            cur.execute("PRAGMA foreign_keys=ON;")
            cur.close()

        TestingSessionLocal = sessionmaker(
            autocommit=False, autoflush=False, bind=engine
        )
        Base.metadata.create_all(bind=engine)

        orig_retrieval_vs = retrieval_mod.vector_store
        orig_rag_vs = rag_mod.vector_store
        orig_docs_vs = api_docs_mod.vector_store
        orig_subj_vs = api_subj_mod.vector_store
        orig_rag_session = rag_mod.SessionLocal
        orig_overrides = dict(app.dependency_overrides)

        # Trỏ Vector Store sang thư mục tạm để cô lập dữ liệu kiểm thử
        test_vec_store = VectorIndexStore()
        test_vec_store.db_file = tmp_path / "test_vectors.sqlite"
        test_vec_store._init_store()

        retrieval_mod.vector_store = test_vec_store
        rag_mod.vector_store = test_vec_store
        api_docs_mod.vector_store = test_vec_store
        api_subj_mod.vector_store = test_vec_store
        rag_mod.SessionLocal = TestingSessionLocal

        def override_get_db():
            db = TestingSessionLocal()
            try:
                yield db
            finally:
                db.close()

        app.dependency_overrides[get_db] = override_get_db
        try:
            with TestClient(app) as c:
                yield c
        finally:
            retrieval_mod.vector_store = orig_retrieval_vs
            rag_mod.vector_store = orig_rag_vs
            api_docs_mod.vector_store = orig_docs_vs
            api_subj_mod.vector_store = orig_subj_vs
            rag_mod.SessionLocal = orig_rag_session
            app.dependency_overrides.clear()
            app.dependency_overrides.update(orig_overrides)
            engine.dispose()


def test_health_and_swagger_openapi(client_and_env: TestClient):
    r_health = client_and_env.get("/api/health")
    assert r_health.status_code == 200
    assert r_health.json()["status"] == "ok"

    r_openapi = client_and_env.get("/openapi.json")
    assert r_openapi.status_code == 200
    paths = r_openapi.json()["paths"]
    assert "/api/auth/register" in paths
    assert "/api/subjects" in paths
    assert "/api/documents/upload" in paths
    assert "/api/chat" in paths
    assert "/api/exams/generate" in paths
    assert "/api/flashcards/generate" in paths
    assert "/api/progress/overview" in paths

    r_docs = client_and_env.get("/docs")
    assert r_docs.status_code == 200
    assert "Swagger UI" in r_docs.text


def test_auth_lifecycle_and_security(client_and_env: TestClient):
    # 1. Đăng ký tài khoản User A
    reg = client_and_env.post(
        "/api/auth/register",
        json={
            "full_name": "Nguyen Van A",
            "email": "vana@example.com",
            "password": "Password123!",
        },
    )
    assert reg.status_code == 201
    tokens = reg.json()
    assert tokens["access_token"]
    assert tokens["refresh_token"]

    # 2. Chặn email trùng
    dup = client_and_env.post(
        "/api/auth/register",
        json={
            "full_name": "Copy User",
            "email": "vana@example.com",
            "password": "Password123!",
        },
    )
    assert dup.status_code == 409

    # 3. Đăng nhập sai mật khẩu -> 401
    bad_login = client_and_env.post(
        "/api/auth/login",
        json={"email": "vana@example.com", "password": "WrongPassword"},
    )
    assert bad_login.status_code == 401

    # 4. Lấy thông tin cá nhân & cập nhật
    headers = {"Authorization": f"Bearer {tokens['access_token']}"}
    me = client_and_env.get("/api/auth/me", headers=headers)
    assert me.status_code == 200
    assert me.json()["email"] == "vana@example.com"

    # 5. Refresh token rotation (refresh token cũ không dùng lại được lần 2)
    ref = client_and_env.post(
        "/api/auth/refresh", json={"refresh_token": tokens["refresh_token"]}
    )
    assert ref.status_code == 200
    reused = client_and_env.post(
        "/api/auth/refresh", json={"refresh_token": tokens["refresh_token"]}
    )
    assert reused.status_code == 401


def test_end_to_end_rag_isolation_exam_flashcard_and_progress(
    client_and_env: TestClient,
):
    # Tạo User 1 và User 2 để kiểm chứng chống truy cập chéo
    u1 = client_and_env.post(
        "/api/auth/register",
        json={
            "full_name": "Hoc Vien 1",
            "email": "hv1@study.vn",
            "password": "Secret123",
        },
    ).json()
    u2 = client_and_env.post(
        "/api/auth/register",
        json={
            "full_name": "Hoc Vien 2",
            "email": "hv2@study.vn",
            "password": "Secret123",
        },
    ).json()

    h1 = {"Authorization": f"Bearer {u1['access_token']}"}
    h2 = {"Authorization": f"Bearer {u2['access_token']}"}

    # User 1 tạo môn học
    subj_resp = client_and_env.post(
        "/api/subjects",
        headers=h1,
        json={
            "name": "Cấu trúc dữ liệu và Giải thuật",
            "description": "Ôn tập các thuật toán sắp xếp và tìm kiếm",
        },
    )
    assert subj_resp.status_code == 201
    subj_id = subj_resp.json()["id"]

    # User 2 cố tình đọc môn học của User 1 -> Bị chặn 404
    cross_subj = client_and_env.get(f"/api/subjects/{subj_id}", headers=h2)
    assert cross_subj.status_code == 404

    # Kiểm tra chặn file không hợp lệ (.exe) và file rỗng (0 byte)
    bad_ext = client_and_env.post(
        "/api/documents/upload",
        headers=h1,
        data={"subject_id": str(subj_id)},
        files={"file": ("virus.exe", b"MZ1234", "application/octet-stream")},
    )
    assert bad_ext.status_code == 400

    empty_file = client_and_env.post(
        "/api/documents/upload",
        headers=h1,
        data={"subject_id": str(subj_id)},
        files={"file": ("empty.txt", b"", "text/plain")},
    )
    assert empty_file.status_code == 400

    # Upload tài liệu học tập tiếng Việt thực tế (process_sync=True để chạy trọn luồng RAG)
    study_text = (
        "CHƯƠNG 3: THUẬT TOÁN SẮP XẾP NHANH (QUICKSORT)\n\n"
        "1. Nguyên lý hoạt động: QuickSort là thuật toán sắp xếp theo chiến lược Chia để trị "
        "(Divide and Conquer) do Tony Hoare phát triển năm 1959. Thuật toán chọn một phần tử chốt "
        "(pivot) và phân hoạch mảng thành hai phần: các phần tử nhỏ hơn chốt nằm bên trái, "
        "các phần tử lớn hơn chốt nằm bên phải.\n\n"
        "2. Độ phức tạp thời gian:\n"
        "- Trường hợp tốt nhất và trung bình: O(n log n).\n"
        "- Trường hợp xấu nhất: O(n^2), xảy ra khi mảng đã sắp xếp sẵn và luôn chọn phần tử đầu hoặc cuối làm chốt.\n"
        "3. Độ phức tạp không gian ngăn xếp đệ quy trung bình là O(log n). QuickSort là thuật toán sắp xếp tại chỗ (in-place) "
        "nhưng KHÔNG phải là thuật toán sắp xếp ổn định (not stable)."
    ).encode("utf-8")

    up_resp = client_and_env.post(
        "/api/documents/upload",
        headers=h1,
        data={"subject_id": str(subj_id), "process_sync": "true"},
        files={"file": ("quicksort_lecture.txt", io.BytesIO(study_text), "text/plain")},
    )
    assert up_resp.status_code == 201
    doc_data = up_resp.json()
    doc_id = doc_data["id"]
    assert doc_data["processing_status"] == "COMPLETED"
    assert doc_data["total_pages"] >= 1

    # Chặn tải trùng nội dung SHA-256 trong cùng môn học
    dup_doc = client_and_env.post(
        "/api/documents/upload",
        headers=h1,
        data={"subject_id": str(subj_id)},
        files={"file": ("copy_quicksort.txt", io.BytesIO(study_text), "text/plain")},
    )
    assert dup_doc.status_code == 409

    # User 2 không thể xem hay xóa tài liệu của User 1
    assert client_and_env.get(f"/api/documents/{doc_id}", headers=h2).status_code == 404
    assert client_and_env.delete(f"/api/documents/{doc_id}", headers=h2).status_code == 404

    # Hỏi đáp RAG có thông tin trong tài liệu -> Phải trả về câu trả lời đúng + trích dẫn thật
    chat_ok = client_and_env.post(
        "/api/chat",
        headers=h1,
        json={
            "subject_id": subj_id,
            "document_ids": [doc_id],
            "question": "Độ phức tạp thời gian trung bình và xấu nhất của thuật toán QuickSort trong tài liệu là gì?",
        },
    )
    assert chat_ok.status_code == 200
    chat_payload = chat_ok.json()
    assert "log" in chat_payload["ai_message"]["content"].lower() or "n^2" in chat_payload["ai_message"]["content"].lower()
    assert len(chat_payload["ai_message"]["sources"]) >= 1
    assert chat_payload["ai_message"]["sources"][0]["document_id"] == doc_id

    # Hỏi câu hoàn toàn ngoài tài liệu -> Phải từ chối bịa kiến thức (sources rỗng)
    chat_out = client_and_env.post(
        "/api/chat",
        headers=h1,
        json={
            "subject_id": subj_id,
            "document_ids": [doc_id],
            "question": "Cách chế biến món bún bò Huế truyền thống gồm những gia vị nào?",
        },
    )
    assert chat_out.status_code == 200
    assert chat_out.json()["ai_message"]["sources"] == []

    # Tóm tắt tài liệu
    sum_resp = client_and_env.post(
        "/api/summaries/generate",
        headers=h1,
        json={"document_id": doc_id, "summary_mode": "BULLET"},
    )
    assert sum_resp.status_code == 201
    assert len(sum_resp.json()["content"]) > 30
    assert len(sum_resp.json()["sources"]) >= 1

    # Sinh đề thi 2 câu trắc nghiệm
    exam_gen = client_and_env.post(
        "/api/exams/generate",
        headers=h1,
        json={
            "subject_id": subj_id,
            "document_ids": [doc_id],
            "num_questions": 2,
            "difficulty": "MEDIUM",
            "question_types": ["SINGLE_CHOICE"],
            "duration_minutes": 10,
        },
    )
    assert exam_gen.status_code == 201
    exam_taking = exam_gen.json()
    exam_id = exam_taking["exam"]["id"]
    assert len(exam_taking["questions"]) == 2
    # Đảm bảo không lộ đáp án đúng trước khi nộp bài
    assert "correct_answer" not in exam_taking["questions"][0]
    assert client_and_env.get(f"/api/exams/{exam_id}/result", headers=h1).status_code == 400

    # Nộp bài thi
    submit_resp = client_and_env.post(
        f"/api/exams/{exam_id}/submit",
        headers=h1,
        json={
            "answers": [
                {"question_id": q["question_id"], "answer": "A"}
                for q in exam_taking["questions"]
            ],
            "time_spent_seconds": 45,
        },
    )
    assert submit_resp.status_code == 200
    result_data = submit_resp.json()
    assert result_data["exam"]["status"] == "SUBMITTED"
    assert result_data["exam"]["score"] is not None
    assert result_data["questions"][0]["correct_answer"] != ""

    # Sinh Flashcard bằng AI + đánh dấu ôn tập Spaced Repetition
    fc_resp = client_and_env.post(
        "/api/flashcards/generate",
        headers=h1,
        json={"subject_id": subj_id, "document_id": doc_id, "count": 3},
    )
    assert fc_resp.status_code == 201
    cards = fc_resp.json()
    assert len(cards) >= 1
    first_card_id = cards[0]["id"]

    rev_resp = client_and_env.put(
        f"/api/flashcards/{first_card_id}",
        headers=h1,
        json={"review_result": "REMEMBERED"},
    )
    assert rev_resp.status_code == 200
    assert rev_resp.json()["review_status"] == "REMEMBERED"
    assert rev_resp.json()["interval_days"] == 1

    # Kiểm tra thống kê Tiến độ thực tế (Progress Overview)
    prog_resp = client_and_env.get("/api/progress/overview", headers=h1)
    assert prog_resp.status_code == 200
    prog = prog_resp.json()
    assert prog["total_subjects"] == 1
    assert prog["total_documents"] == 1
    assert prog["completed_exams"] == 1
    assert prog["flashcards_studied"] == 1
    assert prog["total_questions_asked"] == 2

    # Xóa tài liệu -> đảm bảo không còn truy vấn RAG được nữa
    del_resp = client_and_env.delete(f"/api/documents/{doc_id}", headers=h1)
    assert del_resp.status_code == 200
    chat_after_del = client_and_env.post(
        "/api/chat",
        headers=h1,
        json={"subject_id": subj_id, "question": "QuickSort là gì?"},
    )
    assert chat_after_del.status_code == 400
