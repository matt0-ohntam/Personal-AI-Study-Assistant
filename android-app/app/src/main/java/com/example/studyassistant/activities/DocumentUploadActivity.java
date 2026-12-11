package com.example.studyassistant.activities;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.example.studyassistant.R;
import com.example.studyassistant.models.DocumentItem;
import com.example.studyassistant.models.Subject;
import com.example.studyassistant.network.ApiCallback;
import com.example.studyassistant.repositories.DocumentRepository;
import com.example.studyassistant.repositories.SubjectRepository;
import com.example.studyassistant.utils.DateTimeUtils;
import com.example.studyassistant.utils.FileStorageHelper;
import com.example.studyassistant.utils.SessionManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import okhttp3.Call;

/**
 * Màn hình Chọn & Tải lên Tài liệu (Màn hình 8 - Module 3).
 * Sao lưu tệp vào Internal Storage, kiểm tra trùng SHA-256 và tải Multipart lên Backend FastAPI
 * (hỗ trợ người dùng bấm Hủy tải lên giữa chừng qua Call.cancel()).
 */
public class DocumentUploadActivity extends AppCompatActivity {

    public static final String EXTRA_PRESELECTED_SUBJECT_ID = "extra_preselected_subject_id";

    private Spinner spnUploadSubject;
    private TextView tvQuickCreateSubject;
    private Button btnPickDocumentFile;
    private TextView tvSelectedFileName;
    private TextView tvSelectedFileMeta;
    private TextView tvUploadValidationMessage;
    private ProgressBar progressSavingDocument;
    private Button btnConfirmSaveDocument;
    private Button btnCancelSaveDocument;

    private SessionManager sessionManager;
    private SubjectRepository subjectRepository;
    private DocumentRepository documentRepository;

    private final List<Subject> subjects = new ArrayList<>();
    private ArrayAdapter<Subject> subjectSpinnerAdapter;
    private long preselectedSubjectId = -1L;

    private Uri pickedUri;
    private FileStorageHelper.PickedFileMeta pickedMeta;

    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private AtomicBoolean currentCancelFlag;
    private volatile Call activeHttpCall;

    private final ActivityResultLauncher<String[]> openDocumentLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), this::onDocumentPicked);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_document_upload);

        sessionManager = new SessionManager(this);
        subjectRepository = new SubjectRepository(this);
        documentRepository = new DocumentRepository(this);

        if (getIntent() != null) {
            preselectedSubjectId = getIntent().getLongExtra(EXTRA_PRESELECTED_SUBJECT_ID, -1L);
        }

        bindViews();
        setupSpinner();
        loadSubjectsIntoSpinner();
        setupListeners();
    }

    @Override
    protected void onDestroy() {
        cancelOngoingWork();
        ioExecutor.shutdownNow();
        super.onDestroy();
    }

    private void cancelOngoingWork() {
        if (currentCancelFlag != null) {
            currentCancelFlag.set(true);
        }
        Call call = activeHttpCall;
        if (call != null) {
            call.cancel();
        }
    }

    private void bindViews() {
        ImageButton btnBackDocUpload = findViewById(R.id.btnBackDocUpload);
        spnUploadSubject = findViewById(R.id.spnUploadSubject);
        tvQuickCreateSubject = findViewById(R.id.tvQuickCreateSubject);
        btnPickDocumentFile = findViewById(R.id.btnPickDocumentFile);
        tvSelectedFileName = findViewById(R.id.tvSelectedFileName);
        tvSelectedFileMeta = findViewById(R.id.tvSelectedFileMeta);
        tvUploadValidationMessage = findViewById(R.id.tvUploadValidationMessage);
        progressSavingDocument = findViewById(R.id.progressSavingDocument);
        btnConfirmSaveDocument = findViewById(R.id.btnConfirmSaveDocument);
        btnCancelSaveDocument = findViewById(R.id.btnCancelSaveDocument);

        btnBackDocUpload.setOnClickListener(v -> finish());
    }

    private void setupSpinner() {
        subjectSpinnerAdapter = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_item, subjects);
        subjectSpinnerAdapter.setDropDownViewResource(
                android.R.layout.simple_spinner_dropdown_item);
        spnUploadSubject.setAdapter(subjectSpinnerAdapter);
    }

    private void loadSubjectsIntoSpinner() {
        subjects.clear();
        subjects.addAll(subjectRepository.getAllSubjectsForUser(sessionManager.getUserId()));
        subjectSpinnerAdapter.notifyDataSetChanged();

        if (preselectedSubjectId > 0) {
            for (int i = 0; i < subjects.size(); i++) {
                if (subjects.get(i).getId() == preselectedSubjectId) {
                    spnUploadSubject.setSelection(i);
                    break;
                }
            }
        }
        updateConfirmButtonEligibility();
    }

    private void setupListeners() {
        tvQuickCreateSubject.setOnClickListener(v -> showQuickCreateSubjectDialog());

        btnPickDocumentFile.setOnClickListener(v -> {
            if (subjects.isEmpty()) {
                Toast.makeText(this,
                        "Vui lòng tạo ít nhất 1 môn học trước khi chọn tài liệu",
                        Toast.LENGTH_SHORT).show();
                showQuickCreateSubjectDialog();
                return;
            }
            openDocumentLauncher.launch(FileStorageHelper.SUPPORTED_MIME_TYPES);
        });

        btnConfirmSaveDocument.setOnClickListener(v -> executeSaveAndUpload());

        btnCancelSaveDocument.setOnClickListener(v -> cancelOngoingWork());
    }

    private void onDocumentPicked(Uri uri) {
        if (uri == null) {
            return;
        }
        try {
            final int takeFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION;
            getContentResolver().takePersistableUriPermission(uri, takeFlags);
        } catch (SecurityException ignored) {
        }

        pickedUri = uri;
        pickedMeta = FileStorageHelper.inspectPickedUri(this, uri);

        tvSelectedFileName.setText(pickedMeta.displayName);
        double kb = pickedMeta.sizeBytes / 1024.0;
        String sizeStr = kb < 1024.0
                ? String.format(Locale.US, "%.1f KB", kb)
                : String.format(Locale.US, "%.2f MB", kb / 1024.0);
        tvSelectedFileMeta.setText("Định dạng: "
                + (pickedMeta.fileType.isEmpty() ? "Không xác định" : pickedMeta.fileType)
                + " • Dung lượng: " + sizeStr);

        if (!pickedMeta.valid) {
            showValidationError(pickedMeta.validationError);
        } else {
            tvUploadValidationMessage.setVisibility(View.GONE);
        }
        updateConfirmButtonEligibility();
    }

    private void updateConfirmButtonEligibility() {
        boolean ready = !subjects.isEmpty()
                && pickedUri != null
                && pickedMeta != null
                && pickedMeta.valid;
        btnConfirmSaveDocument.setEnabled(ready);
        btnConfirmSaveDocument.setText(sessionManager.isRemoteSession()
                ? "Xác nhận Tải lên & Xử lý RAG"
                : "Xác nhận Lưu cục bộ (Offline)");
    }

    private void executeSaveAndUpload() {
        if (subjects.isEmpty() || pickedUri == null || pickedMeta == null || !pickedMeta.valid) {
            return;
        }

        Subject selectedSubject = (Subject) spnUploadSubject.getSelectedItem();
        if (selectedSubject == null) {
            showValidationError("Vui lòng chọn môn học.");
            return;
        }

        final String userId = sessionManager.getUserId();
        final boolean isOnline = sessionManager.isRemoteSession();
        final long subjectId = selectedSubject.getId();
        final Uri sourceUri = pickedUri;
        final String displayName = pickedMeta.displayName;
        final String fileType = pickedMeta.fileType;

        tvUploadValidationMessage.setVisibility(View.GONE);
        setSavingState(true);
        currentCancelFlag = new AtomicBoolean(false);
        activeHttpCall = null;

        ioExecutor.execute(() -> {
            long newDocId = -1L;
            try {
                FileStorageHelper.SavedFileResult saved = FileStorageHelper.copyUriToInternalStorage(
                        getApplicationContext(),
                        userId,
                        sourceUri,
                        displayName,
                        currentCancelFlag
                );

                if (documentRepository.isDuplicateInSubject(
                        userId, subjectId, saved.sha256Hash, displayName, saved.actualBytes)) {
                    //noinspection ResultOfMethodCallIgnored
                    saved.savedFile.delete();
                    mainHandler.post(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        setSavingState(false);
                        showValidationError("Tài liệu này đã tồn tại trong môn \""
                                + selectedSubject.getName() + "\" (trùng nội dung SHA-256).");
                    });
                    return;
                }

                DocumentItem doc = new DocumentItem();
                doc.setUserId(userId);
                doc.setSubjectId(subjectId);
                doc.setFileName(displayName);
                doc.setFileType(fileType);
                doc.setFileSize(saved.actualBytes);
                doc.setFileHash(saved.sha256Hash);
                doc.setLocalUri(sourceUri.toString());
                doc.setLocalPath(saved.savedFile.getAbsolutePath());
                doc.setProcessingStatus(
                        isOnline ? DocumentItem.STATUS_UPLOADING : DocumentItem.STATUS_PENDING);
                doc.setUploadedAt(DateTimeUtils.nowIsoString());

                newDocId = documentRepository.insertDocument(doc);
                if (newDocId == -1L) {
                    //noinspection ResultOfMethodCallIgnored
                    saved.savedFile.delete();
                    throw new IllegalStateException("Không thể ghi thông tin tài liệu vào SQLite.");
                }

                final long finalDocId = newDocId;

                if (isOnline) {
                    long remoteSubjId = subjectRepository.ensureSubjectSyncedBlocking(
                            selectedSubject, userId);
                    documentRepository.uploadFileToBackendBlocking(
                            finalDocId,
                            userId,
                            remoteSubjId,
                            saved.savedFile,
                            displayName,
                            call -> activeHttpCall = call
                    );
                }

                mainHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    setSavingState(false);
                    Toast.makeText(DocumentUploadActivity.this,
                            isOnline ? "Đã tải lên Backend! Đang theo dõi xử lý RAG…"
                                    : "Đã lưu tài liệu cục bộ (PENDING)",
                            Toast.LENGTH_SHORT).show();
                    Intent detailIntent = new Intent(
                            DocumentUploadActivity.this, DocumentDetailActivity.class);
                    detailIntent.putExtra(DocumentDetailActivity.EXTRA_DOCUMENT_ID, finalDocId);
                    startActivity(detailIntent);
                    finish();
                });

            } catch (InterruptedException cancelledEx) {
                mainHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    setSavingState(false);
                    showValidationError("Đã hủy quá trình tải lên / sao lưu tài liệu.");
                });
            } catch (Exception e) {
                final long savedLocalDocId = newDocId;
                mainHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    setSavingState(false);
                    if (savedLocalDocId > 0) {
                        Toast.makeText(DocumentUploadActivity.this,
                                "Đã giữ bản sao cục bộ. Bạn có thể bấm tải lại trong Chi tiết tài liệu.",
                                Toast.LENGTH_LONG).show();
                        Intent detailIntent = new Intent(
                                DocumentUploadActivity.this, DocumentDetailActivity.class);
                        detailIntent.putExtra(
                                DocumentDetailActivity.EXTRA_DOCUMENT_ID, savedLocalDocId);
                        startActivity(detailIntent);
                        finish();
                    } else {
                        showValidationError("Lỗi tải lên: " + e.getMessage());
                    }
                });
            } finally {
                activeHttpCall = null;
            }
        });
    }

    private void showQuickCreateSubjectDialog() {
        int pad = (int) (18 * getResources().getDisplayMetrics().density);
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(pad, pad / 2, pad, 0);

        EditText edtName = new EditText(this);
        edtName.setHint("Tên môn học mới");
        container.addView(edtName);

        EditText edtDesc = new EditText(this);
        edtDesc.setHint("Mô tả (tùy chọn)");
        container.addView(edtDesc);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Tạo nhanh Môn học")
                .setView(container)
                .setPositiveButton("Tạo", null)
                .setNegativeButton("Hủy", null)
                .create();

        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    String name = edtName.getText().toString().trim();
                    String desc = edtDesc.getText().toString().trim();
                    if (name.isEmpty()) {
                        edtName.setError("Vui lòng nhập tên môn học");
                        return;
                    }
                    String userId = sessionManager.getUserId();
                    if (subjectRepository.existsByName(userId, name, -1L)) {
                        edtName.setError("Môn học đã tồn tại");
                        return;
                    }
                    v.setEnabled(false);
                    subjectRepository.createSubjectSynced(
                            userId, sessionManager.isRemoteSession(), name, desc,
                            new ApiCallback<Subject>() {
                                @Override
                                public void onSuccess(Subject result) {
                                    if (isFinishing() || isDestroyed()) return;
                                    if (result != null) {
                                        preselectedSubjectId = result.getId();
                                    }
                                    loadSubjectsIntoSpinner();
                                    dialog.dismiss();
                                    Toast.makeText(DocumentUploadActivity.this,
                                            "Đã tạo môn: " + name, Toast.LENGTH_SHORT).show();
                                }

                                @Override
                                public void onError(int statusCode, String message) {
                                    if (isFinishing() || isDestroyed()) return;
                                    v.setEnabled(true);
                                    Toast.makeText(DocumentUploadActivity.this,
                                            message, Toast.LENGTH_LONG).show();
                                }
                            });
                }));
        dialog.show();
    }

    private void setSavingState(boolean saving) {
        progressSavingDocument.setVisibility(saving ? View.VISIBLE : View.GONE);
        btnCancelSaveDocument.setVisibility(saving ? View.VISIBLE : View.GONE);
        btnCancelSaveDocument.setText(sessionManager.isRemoteSession()
                ? "Hủy tải lên" : "Hủy sao lưu");
        btnPickDocumentFile.setEnabled(!saving);
        spnUploadSubject.setEnabled(!saving);
        btnConfirmSaveDocument.setEnabled(!saving && pickedMeta != null && pickedMeta.valid);
    }

    private void showValidationError(String msg) {
        tvUploadValidationMessage.setText(msg);
        tvUploadValidationMessage.setVisibility(View.VISIBLE);
    }
}
