package com.example.studyassistant.activities;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.example.studyassistant.R;
import com.example.studyassistant.models.DocumentItem;
import com.example.studyassistant.models.Subject;
import com.example.studyassistant.network.ApiCallback;
import com.example.studyassistant.repositories.DocumentRepository;
import com.example.studyassistant.repositories.SubjectRepository;
import com.example.studyassistant.utils.AppExecutors;
import com.example.studyassistant.utils.DateTimeUtils;
import com.example.studyassistant.utils.SessionManager;

import java.io.File;

/**
 * Màn hình Chi tiết Tài liệu (Màn hình 9 - Module 3).
 * Tự động polling trạng thái xử lý RAG (PROCESSING -> COMPLETED / FAILED),
 * hỗ trợ tải lại tệp cục bộ lên Backend khi mạng phục hồi và xóa đồng bộ Vector DB.
 */
public class DocumentDetailActivity extends AppCompatActivity {

    public static final String EXTRA_DOCUMENT_ID = "extra_document_id";
    private static final long POLL_INTERVAL_MS = 2500L;

    private TextView tvDocDetailStatus;
    private TextView tvDocDetailFileName;
    private TextView tvDocDetailSubject;
    private TextView tvDocDetailTypeAndSize;
    private TextView tvDocDetailUploadedAt;
    private TextView tvDocDetailLocalState;
    private TextView tvDocDetailError;
    private Button btnDocSyncStatus;
    private Button btnDocOpenSummary;
    private Button btnDocDelete;

    private SessionManager sessionManager;
    private SubjectRepository subjectRepository;
    private DocumentRepository documentRepository;
    private long documentId = -1L;
    private DocumentItem currentDoc;

    private final Handler pollHandler = new Handler(Looper.getMainLooper());
    private final Runnable pollRunnable = this::pollRemoteStatusOnce;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_document_detail);

        sessionManager = new SessionManager(this);
        subjectRepository = new SubjectRepository(this);
        documentRepository = new DocumentRepository(this);

        if (getIntent() != null) {
            documentId = getIntent().getLongExtra(EXTRA_DOCUMENT_ID, -1L);
        }
        if (documentId <= 0) {
            finish();
            return;
        }

        ImageButton btnBackDocDetail = findViewById(R.id.btnBackDocDetail);
        tvDocDetailStatus = findViewById(R.id.tvDocDetailStatus);
        tvDocDetailFileName = findViewById(R.id.tvDocDetailFileName);
        tvDocDetailSubject = findViewById(R.id.tvDocDetailSubject);
        tvDocDetailTypeAndSize = findViewById(R.id.tvDocDetailTypeAndSize);
        tvDocDetailUploadedAt = findViewById(R.id.tvDocDetailUploadedAt);
        tvDocDetailLocalState = findViewById(R.id.tvDocDetailLocalState);
        tvDocDetailError = findViewById(R.id.tvDocDetailError);
        btnDocSyncStatus = findViewById(R.id.btnDocSyncStatus);
        btnDocOpenSummary = findViewById(R.id.btnDocOpenSummary);
        btnDocDelete = findViewById(R.id.btnDocDelete);

        btnBackDocDetail.setOnClickListener(v -> finish());
        btnDocSyncStatus.setOnClickListener(v -> handleSyncOrRetryUpload());
        btnDocOpenSummary.setOnClickListener(v -> openSummaryForDocument());
        btnDocDelete.setOnClickListener(v -> confirmDeleteDocument());

        loadDocumentInfo();
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadDocumentInfo();
        schedulePollingIfNeeded();
    }

    @Override
    protected void onPause() {
        pollHandler.removeCallbacks(pollRunnable);
        super.onPause();
    }

    private void schedulePollingIfNeeded() {
        pollHandler.removeCallbacks(pollRunnable);
        if (currentDoc == null || !sessionManager.isRemoteSession()) {
            return;
        }
        String st = currentDoc.getProcessingStatus();
        if (currentDoc.getRemoteId() != null
                && !currentDoc.getRemoteId().isEmpty()
                && (DocumentItem.STATUS_PROCESSING.equals(st)
                || DocumentItem.STATUS_UPLOADING.equals(st))) {
            pollHandler.postDelayed(pollRunnable, POLL_INTERVAL_MS);
        }
    }

    private void pollRemoteStatusOnce() {
        if (isFinishing() || isDestroyed() || currentDoc == null) {
            return;
        }
        documentRepository.pollDocumentStatus(
                currentDoc,
                sessionManager.getUserId(),
                new ApiCallback<DocumentItem>() {
                    @Override
                    public void onSuccess(DocumentItem refreshed) {
                        if (isFinishing() || isDestroyed() || refreshed == null) return;
                        String prevStatus = currentDoc.getProcessingStatus();
                        currentDoc = refreshed;
                        renderDocumentViews();
                        if (!DocumentItem.STATUS_COMPLETED.equals(prevStatus)
                                && DocumentItem.STATUS_COMPLETED.equals(refreshed.getProcessingStatus())) {
                            Toast.makeText(DocumentDetailActivity.this,
                                    "Tài liệu đã hoàn tất xử lý RAG (COMPLETED)!",
                                    Toast.LENGTH_SHORT).show();
                        }
                        schedulePollingIfNeeded();
                    }

                    @Override
                    public void onError(int statusCode, String message) {
                        // Dừng tự động lặp khi lỗi mạng để tránh spam, người dùng có thể bấm nút Đồng bộ
                    }
                });
    }

    private void handleSyncOrRetryUpload() {
        if (currentDoc == null) return;
        if (!sessionManager.isRemoteSession()) {
            new AlertDialog.Builder(this)
                    .setTitle("Đang ở Chế độ Ngoại tuyến")
                    .setMessage("Tài liệu đang lưu an toàn trong bộ nhớ thiết bị.\n\n"
                            + "Vui lòng đăng nhập tài khoản kết nối tới Backend ("
                            + sessionManager.getBackendUrl() + ") để tải tệp lên xử lý RAG.")
                    .setPositiveButton("Đóng", null)
                    .show();
            return;
        }

        // Nếu đã có remote_id -> kiểm tra làm mới trạng thái ngay
        if (currentDoc.getRemoteId() != null && !currentDoc.getRemoteId().isEmpty()) {
            btnDocSyncStatus.setEnabled(false);
            documentRepository.pollDocumentStatus(
                    currentDoc, sessionManager.getUserId(), new ApiCallback<DocumentItem>() {
                        @Override
                        public void onSuccess(DocumentItem refreshed) {
                            if (isFinishing() || isDestroyed()) return;
                            btnDocSyncStatus.setEnabled(true);
                            currentDoc = refreshed;
                            renderDocumentViews();
                            Toast.makeText(DocumentDetailActivity.this,
                                    "Trạng thái hiện tại: " + currentDoc.getProcessingStatus(),
                                    Toast.LENGTH_SHORT).show();
                            schedulePollingIfNeeded();
                        }

                        @Override
                        public void onError(int statusCode, String message) {
                            if (isFinishing() || isDestroyed()) return;
                            btnDocSyncStatus.setEnabled(true);
                            Toast.makeText(DocumentDetailActivity.this,
                                    message, Toast.LENGTH_LONG).show();
                        }
                    });
            return;
        }

        // Chưa có remote_id (tải thất bại trước đó hoặc thêm lúc offline) -> Tải lại file cục bộ lên Backend
        File localFile = currentDoc.getLocalPath() != null
                ? new File(currentDoc.getLocalPath()) : null;
        if (localFile == null || !localFile.exists()) {
            Toast.makeText(this,
                    "Không tìm thấy tệp bản sao cục bộ để tải lên lại.",
                    Toast.LENGTH_LONG).show();
            return;
        }

        btnDocSyncStatus.setEnabled(false);
        btnDocSyncStatus.setText("Đang tải tệp lên Backend…");
        final String userId = sessionManager.getUserId();

        AppExecutors.getInstance().executeNetwork(() -> {
            try {
                Subject subj = subjectRepository.getSubjectById(currentDoc.getSubjectId(), userId);
                if (subj == null) {
                    throw new IllegalStateException("Không tìm thấy môn học của tài liệu.");
                }
                long remoteSubjId = subjectRepository.ensureSubjectSyncedBlocking(subj, userId);
                documentRepository.uploadFileToBackendBlocking(
                        currentDoc.getId(),
                        userId,
                        remoteSubjId,
                        localFile,
                        currentDoc.getFileName(),
                        null
                );
                AppExecutors.getInstance().postMain(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    btnDocSyncStatus.setEnabled(true);
                    loadDocumentInfo();
                    schedulePollingIfNeeded();
                    Toast.makeText(DocumentDetailActivity.this,
                            "Đã tải lên Backend thành công! Đang xử lý RAG…",
                            Toast.LENGTH_SHORT).show();
                });
            } catch (Exception e) {
                AppExecutors.getInstance().postMain(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    btnDocSyncStatus.setEnabled(true);
                    loadDocumentInfo();
                    Toast.makeText(DocumentDetailActivity.this,
                            e.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private void loadDocumentInfo() {
        currentDoc = documentRepository.getDocumentById(documentId, sessionManager.getUserId());
        if (currentDoc == null) {
            finish();
            return;
        }
        renderDocumentViews();
    }

    private void renderDocumentViews() {
        tvDocDetailFileName.setText(currentDoc.getFileName());
        tvDocDetailSubject.setText("Môn học: "
                + (currentDoc.getSubjectName() != null ? currentDoc.getSubjectName() : "--"));

        String pagesInfo = currentDoc.getTotalPages() > 0
                ? " • Số trang: " + currentDoc.getTotalPages() : "";
        tvDocDetailTypeAndSize.setText("Định dạng: " + currentDoc.getFileType()
                + " • Dung lượng: " + currentDoc.getFormattedSize() + pagesInfo);
        tvDocDetailUploadedAt.setText("Ngày thêm: " + DateTimeUtils.toDisplay(currentDoc.getUploadedAt()));

        boolean localExists = currentDoc.getLocalPath() != null
                && new File(currentDoc.getLocalPath()).exists();
        String syncBadge = (currentDoc.getRemoteId() != null && !currentDoc.getRemoteId().isEmpty())
                ? "Đã liên kết Backend (ID #" + currentDoc.getRemoteId() + ")"
                : "Chưa tải lên Backend";
        tvDocDetailLocalState.setText((localExists
                ? "Bản sao cục bộ: Có sẵn • " : "Bản sao cục bộ: Chỉ lưu trên Server • ") + syncBadge);

        String status = currentDoc.getProcessingStatus();
        tvDocDetailStatus.setText(currentDoc.getStatusLabelVi());
        if (DocumentItem.STATUS_COMPLETED.equals(status)) {
            tvDocDetailStatus.setBackgroundResource(R.drawable.bg_badge_success);
            tvDocDetailStatus.setTextColor(ContextCompat.getColor(this, R.color.status_success));
            btnDocSyncStatus.setText("Kiểm tra đồng bộ trạng thái");
        } else if (DocumentItem.STATUS_FAILED.equals(status)) {
            tvDocDetailStatus.setBackgroundResource(R.drawable.bg_badge_error);
            tvDocDetailStatus.setTextColor(ContextCompat.getColor(this, R.color.status_error));
            btnDocSyncStatus.setText("Thử tải lên / Đồng bộ lại");
        } else {
            tvDocDetailStatus.setBackgroundResource(R.drawable.bg_badge_warning);
            tvDocDetailStatus.setTextColor(ContextCompat.getColor(this, R.color.status_warning));
            btnDocSyncStatus.setText(
                    (currentDoc.getRemoteId() != null && !currentDoc.getRemoteId().isEmpty())
                            ? "Làm mới trạng thái xử lý RAG"
                            : "Tải lên Backend để xử lý RAG");
        }

        if (currentDoc.getErrorMessage() != null && !currentDoc.getErrorMessage().trim().isEmpty()) {
            tvDocDetailError.setText("Thông báo: " + currentDoc.getErrorMessage());
            tvDocDetailError.setVisibility(View.VISIBLE);
        } else {
            tvDocDetailError.setVisibility(View.GONE);
        }
    }

    private void openSummaryForDocument() {
        if (currentDoc == null) return;
        if (!DocumentItem.STATUS_COMPLETED.equals(currentDoc.getProcessingStatus())) {
            Toast.makeText(this,
                    "Tài liệu cần hoàn tất xử lý RAG (COMPLETED) trước khi tóm tắt.",
                    Toast.LENGTH_LONG).show();
            return;
        }
        Intent intent = new Intent(this, SummaryActivity.class);
        intent.putExtra(SummaryActivity.EXTRA_DOCUMENT_ID, currentDoc.getId());
        startActivity(intent);
    }

    private void confirmDeleteDocument() {
        new AlertDialog.Builder(this)
                .setTitle("Xóa tài liệu")
                .setMessage("Bạn có chắc chắn muốn xóa \"" + currentDoc.getFileName()
                        + "\" đồng bộ khỏi Backend, Vector Database và thiết bị?")
                .setPositiveButton("Xóa", (dialog, which) ->
                        documentRepository.deleteDocumentSynced(
                                currentDoc,
                                sessionManager.getUserId(),
                                sessionManager.isRemoteSession(),
                                new ApiCallback<Boolean>() {
                                    @Override
                                    public void onSuccess(Boolean deleted) {
                                        if (isFinishing() || isDestroyed()) return;
                                        Toast.makeText(DocumentDetailActivity.this,
                                                "Đã xóa đồng bộ tài liệu", Toast.LENGTH_SHORT).show();
                                        finish();
                                    }

                                    @Override
                                    public void onError(int statusCode, String message) {
                                        if (isFinishing() || isDestroyed()) return;
                                        Toast.makeText(DocumentDetailActivity.this,
                                                message, Toast.LENGTH_LONG).show();
                                    }
                                }))
                .setNegativeButton("Hủy", null)
                .show();
    }
}
