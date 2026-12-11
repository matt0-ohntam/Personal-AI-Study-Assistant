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
import com.example.studyassistant.adapters.SubjectAdapter;
import com.example.studyassistant.models.Subject;
import com.example.studyassistant.network.ApiCallback;
import com.example.studyassistant.repositories.SubjectRepository;
import com.example.studyassistant.utils.SessionManager;

import java.util.ArrayList;
import java.util.List;

/**
 * Màn hình Danh sách & Quản lý Môn học (Màn hình 5 - Module 2).
 * Đồng bộ hai chiều với FastAPI Backend khi ở phiên trực tuyến (Online) và lưu SQLite cục bộ.
 */
public class SubjectListActivity extends AppCompatActivity implements SubjectAdapter.SubjectActionListener {

    private ListView lvSubjects;
    private LinearLayout layoutSubjectsEmpty;
    private TextView tvSubjectListSummary;

    private SessionManager sessionManager;
    private SubjectRepository subjectRepository;
    private final List<Subject> subjectList = new ArrayList<>();
    private SubjectAdapter subjectAdapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_subject_list);

        sessionManager = new SessionManager(this);
        subjectRepository = new SubjectRepository(this);

        ImageButton btnBackSubjectList = findViewById(R.id.btnBackSubjectList);
        TextView btnAddSubjectTop = findViewById(R.id.btnAddSubjectTop);
        Button btnCreateFirstSubject = findViewById(R.id.btnCreateFirstSubject);
        tvSubjectListSummary = findViewById(R.id.tvSubjectListSummary);
        lvSubjects = findViewById(R.id.lvSubjects);
        layoutSubjectsEmpty = findViewById(R.id.layoutSubjectsEmpty);

        subjectAdapter = new SubjectAdapter(this, subjectList, this);
        lvSubjects.setAdapter(subjectAdapter);

        btnBackSubjectList.setOnClickListener(v -> finish());
        btnAddSubjectTop.setOnClickListener(v -> showSubjectFormDialog(null));
        btnCreateFirstSubject.setOnClickListener(v -> showSubjectFormDialog(null));

        lvSubjects.setOnItemClickListener((parent, view, position, id) -> {
            Subject selected = subjectList.get(position);
            Intent intent = new Intent(SubjectListActivity.this, SubjectDetailActivity.class);
            intent.putExtra(SubjectDetailActivity.EXTRA_SUBJECT_ID, selected.getId());
            startActivity(intent);
        });

        loadSubjectsAndSync();
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadSubjectsAndSync();
    }

    private void loadSubjectsAndSync() {
        renderLocalSubjects();
        if (sessionManager.isRemoteSession()) {
            subjectRepository.syncSubjectsFromBackend(
                    sessionManager.getUserId(),
                    new ApiCallback<List<Subject>>() {
                        @Override
                        public void onSuccess(List<Subject> result) {
                            if (isFinishing() || isDestroyed()) return;
                            renderLocalSubjects();
                        }

                        @Override
                        public void onError(int statusCode, String message) {
                            if (isFinishing() || isDestroyed()) return;
                            if (statusCode == 401 && !sessionManager.isLoggedIn()) {
                                redirectToLoginOnExpired();
                            }
                        }
                    });
        }
    }

    private void renderLocalSubjects() {
        String userId = sessionManager.getUserId();
        List<Subject> fresh = subjectRepository.getAllSubjectsForUser(userId);
        subjectList.clear();
        subjectList.addAll(fresh);
        subjectAdapter.notifyDataSetChanged();

        int totalDocs = 0;
        for (Subject s : subjectList) {
            totalDocs += s.getDocumentCount();
        }
        tvSubjectListSummary.setText("Tổng số: " + subjectList.size()
                + " môn học • " + totalDocs + " tài liệu");

        if (subjectList.isEmpty()) {
            lvSubjects.setVisibility(View.GONE);
            layoutSubjectsEmpty.setVisibility(View.VISIBLE);
        } else {
            lvSubjects.setVisibility(View.VISIBLE);
            layoutSubjectsEmpty.setVisibility(View.GONE);
        }
    }

    private void showSubjectFormDialog(Subject existing) {
        boolean isEdit = existing != null;
        int pad = (int) (18 * getResources().getDisplayMetrics().density);

        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(pad, pad / 2, pad, 0);

        EditText edtName = new EditText(this);
        edtName.setHint("Tên môn học (bắt buộc)");
        if (isEdit) {
            edtName.setText(existing.getName());
            edtName.setSelection(edtName.getText().length());
        }
        container.addView(edtName);

        EditText edtDesc = new EditText(this);
        edtDesc.setHint("Mô tả môn học (tùy chọn)");
        if (isEdit && existing.getDescription() != null) {
            edtDesc.setText(existing.getDescription());
        }
        container.addView(edtDesc);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(isEdit ? "Chỉnh sửa môn học" : "Thêm môn học mới")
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
                        edtName.requestFocus();
                        return;
                    }

                    String userId = sessionManager.getUserId();
                    long excludeId = isEdit ? existing.getId() : -1L;
                    if (subjectRepository.existsByName(userId, name, excludeId)) {
                        edtName.setError("Môn học này đã tồn tại");
                        edtName.requestFocus();
                        return;
                    }

                    v.setEnabled(false);
                    boolean online = sessionManager.isRemoteSession();

                    if (isEdit) {
                        subjectRepository.updateSubjectSynced(
                                existing, userId, online, name, desc,
                                new ApiCallback<Subject>() {
                                    @Override
                                    public void onSuccess(Subject result) {
                                        if (isFinishing() || isDestroyed()) return;
                                        dialog.dismiss();
                                        renderLocalSubjects();
                                        Toast.makeText(SubjectListActivity.this,
                                                "Đã cập nhật môn học", Toast.LENGTH_SHORT).show();
                                    }

                                    @Override
                                    public void onError(int statusCode, String message) {
                                        if (isFinishing() || isDestroyed()) return;
                                        v.setEnabled(true);
                                        Toast.makeText(SubjectListActivity.this,
                                                message, Toast.LENGTH_LONG).show();
                                    }
                                });
                    } else {
                        subjectRepository.createSubjectSynced(
                                userId, online, name, desc,
                                new ApiCallback<Subject>() {
                                    @Override
                                    public void onSuccess(Subject result) {
                                        if (isFinishing() || isDestroyed()) return;
                                        dialog.dismiss();
                                        renderLocalSubjects();
                                        Toast.makeText(SubjectListActivity.this,
                                                "Đã tạo môn học: " + name, Toast.LENGTH_SHORT).show();
                                    }

                                    @Override
                                    public void onError(int statusCode, String message) {
                                        if (isFinishing() || isDestroyed()) return;
                                        v.setEnabled(true);
                                        Toast.makeText(SubjectListActivity.this,
                                                message, Toast.LENGTH_LONG).show();
                                    }
                                });
                    }
                }));

        dialog.show();
    }

    @Override
    public void onEditSubject(Subject subject) {
        showSubjectFormDialog(subject);
    }

    @Override
    public void onDeleteSubject(Subject subject) {
        String warningMsg = "Bạn có chắc chắn muốn xóa môn \"" + subject.getName() + "\"?\n\n";
        if (subject.getDocumentCount() > 0) {
            warningMsg += "Lưu ý: " + subject.getDocumentCount()
                    + " tài liệu cùng toàn bộ vector RAG, hội thoại, đề thi và thẻ nhớ thuộc môn học này cũng sẽ bị xóa đồng bộ.";
        } else {
            warningMsg += "Mọi dữ liệu ôn tập liên quan tới môn học này sẽ bị xóa.";
        }

        new AlertDialog.Builder(this)
                .setTitle("Xóa môn học")
                .setMessage(warningMsg)
                .setPositiveButton("Xóa vĩnh viễn", (dialog, which) ->
                        subjectRepository.deleteSubjectSynced(
                                subject,
                                sessionManager.getUserId(),
                                sessionManager.isRemoteSession(),
                                new ApiCallback<Boolean>() {
                                    @Override
                                    public void onSuccess(Boolean ok) {
                                        if (isFinishing() || isDestroyed()) return;
                                        Toast.makeText(SubjectListActivity.this,
                                                "Đã xóa môn học và dữ liệu liên quan",
                                                Toast.LENGTH_SHORT).show();
                                        renderLocalSubjects();
                                    }

                                    @Override
                                    public void onError(int statusCode, String message) {
                                        if (isFinishing() || isDestroyed()) return;
                                        Toast.makeText(SubjectListActivity.this,
                                                message, Toast.LENGTH_LONG).show();
                                    }
                                }))
                .setNegativeButton("Hủy", null)
                .show();
    }

    private void redirectToLoginOnExpired() {
        Toast.makeText(this, "Phiên đăng nhập đã hết hạn", Toast.LENGTH_LONG).show();
        Intent intent = new Intent(this, LoginActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }
}
