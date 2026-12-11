package com.example.studyassistant.activities;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.example.studyassistant.R;
import com.example.studyassistant.adapters.DocumentAdapter;
import com.example.studyassistant.models.DocumentItem;
import com.example.studyassistant.models.Subject;
import com.example.studyassistant.network.ApiCallback;
import com.example.studyassistant.repositories.DocumentRepository;
import com.example.studyassistant.repositories.SubjectRepository;
import com.example.studyassistant.utils.SessionManager;

import java.util.ArrayList;
import java.util.List;

/**
 * Màn hình Chi tiết Môn học (Màn hình 6 - Module 2 & 3).
 * Đồng bộ danh sách tài liệu của môn học từ Backend và hiển thị trạng thái xử lý RAG thực tế.
 */
public class SubjectDetailActivity extends AppCompatActivity {

    public static final String EXTRA_SUBJECT_ID = "extra_subject_id";

    private TextView tvSubjectDetailName;
    private TextView tvSubjectDetailDescription;
    private TextView tvSubjectDetailStats;
    private ListView lvSubjectDocuments;
    private LinearLayout layoutSubjectDocsEmpty;

    private SessionManager sessionManager;
    private SubjectRepository subjectRepository;
    private DocumentRepository documentRepository;

    private long subjectId = -1L;
    private Subject currentSubject;
    private final List<DocumentItem> documentList = new ArrayList<>();
    private DocumentAdapter documentAdapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_subject_detail);

        sessionManager = new SessionManager(this);
        subjectRepository = new SubjectRepository(this);
        documentRepository = new DocumentRepository(this);

        if (getIntent() != null) {
            subjectId = getIntent().getLongExtra(EXTRA_SUBJECT_ID, -1L);
        }
        if (subjectId <= 0) {
            finish();
            return;
        }

        ImageButton btnBackSubjectDetail = findViewById(R.id.btnBackSubjectDetail);
        Button btnUploadForSubject = findViewById(R.id.btnUploadForSubject);
        Button btnEditCurrentSubject = findViewById(R.id.btnEditCurrentSubject);
        tvSubjectDetailName = findViewById(R.id.tvSubjectDetailName);
        tvSubjectDetailDescription = findViewById(R.id.tvSubjectDetailDescription);
        tvSubjectDetailStats = findViewById(R.id.tvSubjectDetailStats);
        lvSubjectDocuments = findViewById(R.id.lvSubjectDocuments);
        layoutSubjectDocsEmpty = findViewById(R.id.layoutSubjectDocsEmpty);

        documentAdapter = new DocumentAdapter(this, documentList);
        lvSubjectDocuments.setAdapter(documentAdapter);

        btnBackSubjectDetail.setOnClickListener(v -> finish());

        btnUploadForSubject.setOnClickListener(v -> {
            Intent intent = new Intent(SubjectDetailActivity.this, DocumentUploadActivity.class);
            intent.putExtra(DocumentUploadActivity.EXTRA_PRESELECTED_SUBJECT_ID, subjectId);
            startActivity(intent);
        });

        btnEditCurrentSubject.setOnClickListener(v -> {
            if (currentSubject != null) {
                showEditSubjectDialog();
            }
        });

        lvSubjectDocuments.setOnItemClickListener((parent, view, position, id) -> {
            DocumentItem doc = documentList.get(position);
            Intent intent = new Intent(SubjectDetailActivity.this, DocumentDetailActivity.class);
            intent.putExtra(DocumentDetailActivity.EXTRA_DOCUMENT_ID, doc.getId());
            startActivity(intent);
        });

        refreshSubjectDetailsAndSync();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshSubjectDetailsAndSync();
    }

    private void refreshSubjectDetailsAndSync() {
        renderFromSqlite();
        if (sessionManager.isRemoteSession()) {
            documentRepository.syncDocumentsFromBackend(
                    sessionManager.getUserId(),
                    subjectId,
                    new ApiCallback<List<DocumentItem>>() {
                        @Override
                        public void onSuccess(List<DocumentItem> result) {
                            if (isFinishing() || isDestroyed()) return;
                            renderFromSqlite();
                        }

                        @Override
                        public void onError(int statusCode, String message) {
                            // Giữ dữ liệu SQLite cục bộ khi ngoại tuyến
                        }
                    });
        }
    }

    private void renderFromSqlite() {
        String userId = sessionManager.getUserId();
        currentSubject = subjectRepository.getSubjectById(subjectId, userId);
        if (currentSubject == null) {
            finish();
            return;
        }

        tvSubjectDetailName.setText(currentSubject.getName());
        String desc = currentSubject.getDescription();
        tvSubjectDetailDescription.setText((desc == null || desc.trim().isEmpty())
                ? "Chưa có mô tả cho môn học này." : desc);
        tvSubjectDetailStats.setText(currentSubject.getDocumentCount() + " tài liệu • "
                + currentSubject.getCompletedExamCount() + " bài thi đã hoàn thành");

        List<DocumentItem> docs = documentRepository.getDocumentsForUser(userId, subjectId);
        documentList.clear();
        documentList.addAll(docs);
        documentAdapter.notifyDataSetChanged();

        if (documentList.isEmpty()) {
            lvSubjectDocuments.setVisibility(View.GONE);
            layoutSubjectDocsEmpty.setVisibility(View.VISIBLE);
        } else {
            lvSubjectDocuments.setVisibility(View.VISIBLE);
            layoutSubjectDocsEmpty.setVisibility(View.GONE);
        }
    }

    private void showEditSubjectDialog() {
        int pad = (int) (18 * getResources().getDisplayMetrics().density);
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(pad, pad / 2, pad, 0);

        EditText edtName = new EditText(this);
        edtName.setHint("Tên môn học");
        edtName.setText(currentSubject.getName());
        edtName.setSelection(edtName.getText().length());
        container.addView(edtName);

        EditText edtDesc = new EditText(this);
        edtDesc.setHint("Mô tả");
        edtDesc.setText(currentSubject.getDescription() != null ? currentSubject.getDescription() : "");
        container.addView(edtDesc);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Chỉnh sửa môn học")
                .setView(container)
                .setPositiveButton("Lưu", null)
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
                    if (subjectRepository.existsByName(userId, name, subjectId)) {
                        edtName.setError("Tên môn học đã tồn tại");
                        return;
                    }
                    v.setEnabled(false);
                    subjectRepository.updateSubjectSynced(
                            currentSubject, userId, sessionManager.isRemoteSession(), name, desc,
                            new ApiCallback<Subject>() {
                                @Override
                                public void onSuccess(Subject result) {
                                    if (isFinishing() || isDestroyed()) return;
                                    dialog.dismiss();
                                    renderFromSqlite();
                                    Toast.makeText(SubjectDetailActivity.this,
                                            "Đã lưu thay đổi", Toast.LENGTH_SHORT).show();
                                }

                                @Override
                                public void onError(int statusCode, String message) {
                                    if (isFinishing() || isDestroyed()) return;
                                    v.setEnabled(true);
                                    Toast.makeText(SubjectDetailActivity.this,
                                            message, Toast.LENGTH_LONG).show();
                                }
                            });
                }));
        dialog.show();
    }
}
