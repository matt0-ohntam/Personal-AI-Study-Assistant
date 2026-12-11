package com.example.studyassistant.activities;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.example.studyassistant.R;
import com.example.studyassistant.adapters.ExamHistoryAdapter;
import com.example.studyassistant.models.DocumentItem;
import com.example.studyassistant.models.Exam;
import com.example.studyassistant.models.Subject;
import com.example.studyassistant.network.ApiCallback;
import com.example.studyassistant.repositories.DocumentRepository;
import com.example.studyassistant.repositories.ExamRepository;
import com.example.studyassistant.repositories.SubjectRepository;
import com.example.studyassistant.utils.SessionManager;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Màn hình Cấu hình & Tạo đề thi AI + Lịch sử bài thi (Màn hình 13 - Module 6).
 */
public class ExamConfigActivity extends AppCompatActivity {

    public static final String EXTRA_PRESELECTED_SUBJECT_ID = "extra_preselected_subject_id";

    private static final int[] QUESTION_COUNTS = {3, 5, 10, 15};
    private static final String[] QUESTION_COUNT_LABELS = {"3 câu", "5 câu", "10 câu", "15 câu"};
    private static final String[] DIFFICULTY_CODES = {"EASY", "MEDIUM", "HARD"};
    private static final String[] DIFFICULTY_LABELS = {"Dễ (EASY)", "Trung bình", "Khó (HARD)"};
    private static final int[] DURATIONS_MIN = {5, 10, 15, 30};
    private static final String[] DURATION_LABELS = {"5 phút", "10 phút", "15 phút", "30 phút"};

    private Spinner spExamSubject;
    private Button btnExamPickDocs;
    private EditText edtExamTopic;
    private Spinner spExamNumQuestions;
    private Spinner spExamDifficulty;
    private Spinner spExamDuration;
    private CheckBox chkTypeSingle;
    private CheckBox chkTypeMultiple;
    private CheckBox chkTypeTrueFalse;
    private CheckBox chkTypeEssay;
    private LinearLayout layoutExamGenLoading;
    private Button btnGenerateExam;
    private TextView tvExamHistoryHeader;
    private ListView lvExamHistory;
    private TextView tvExamHistoryEmpty;

    private SessionManager sessionManager;
    private SubjectRepository subjectRepository;
    private DocumentRepository documentRepository;
    private ExamRepository examRepository;

    private long preselectedSubjectId = -1L;
    private final List<Subject> subjectList = new ArrayList<>();
    private final List<DocumentItem> selectedDocs = new ArrayList<>();
    private final List<Exam> examHistory = new ArrayList<>();
    private final Map<Long, String> subjectNameMap = new HashMap<>();
    private ExamHistoryAdapter historyAdapter;
    private boolean isGenerating = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_exam_config);

        if (getIntent() != null) {
            preselectedSubjectId = getIntent().getLongExtra(EXTRA_PRESELECTED_SUBJECT_ID, -1L);
        }

        sessionManager = new SessionManager(this);
        subjectRepository = new SubjectRepository(this);
        documentRepository = new DocumentRepository(this);
        examRepository = new ExamRepository(this);

        ImageButton btnBack = findViewById(R.id.btnBackExamConfig);
        spExamSubject = findViewById(R.id.spExamSubject);
        btnExamPickDocs = findViewById(R.id.btnExamPickDocs);
        edtExamTopic = findViewById(R.id.edtExamTopic);
        spExamNumQuestions = findViewById(R.id.spExamNumQuestions);
        spExamDifficulty = findViewById(R.id.spExamDifficulty);
        spExamDuration = findViewById(R.id.spExamDuration);
        chkTypeSingle = findViewById(R.id.chkTypeSingle);
        chkTypeMultiple = findViewById(R.id.chkTypeMultiple);
        chkTypeTrueFalse = findViewById(R.id.chkTypeTrueFalse);
        chkTypeEssay = findViewById(R.id.chkTypeEssay);
        layoutExamGenLoading = findViewById(R.id.layoutExamGenLoading);
        btnGenerateExam = findViewById(R.id.btnGenerateExam);
        tvExamHistoryHeader = findViewById(R.id.tvExamHistoryHeader);
        lvExamHistory = findViewById(R.id.lvExamHistory);
        tvExamHistoryEmpty = findViewById(R.id.tvExamHistoryEmpty);

        btnBack.setOnClickListener(v -> finish());

        bindStaticSpinner(spExamNumQuestions, QUESTION_COUNT_LABELS, 1);
        bindStaticSpinner(spExamDifficulty, DIFFICULTY_LABELS, 1);
        bindStaticSpinner(spExamDuration, DURATION_LABELS, 2);

        historyAdapter = new ExamHistoryAdapter(this, examHistory, subjectNameMap);
        lvExamHistory.setAdapter(historyAdapter);

        spExamSubject.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) {
                selectedDocs.clear();
                updatePickDocsButtonLabel();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });

        btnExamPickDocs.setOnClickListener(v -> showPickDocumentsDialog());
        btnGenerateExam.setOnClickListener(v -> handleGenerateExam());

        lvExamHistory.setOnItemClickListener((parent, view, position, id) -> {
            Exam exam = examHistory.get(position);
            if ("SUBMITTED".equalsIgnoreCase(exam.getStatus())) {
                Intent i = new Intent(this, ExamResultActivity.class);
                i.putExtra(ExamResultActivity.EXTRA_EXAM_ID, exam.getId());
                startActivity(i);
            } else {
                Intent i = new Intent(this, ExamTakingActivity.class);
                i.putExtra(ExamTakingActivity.EXTRA_EXAM_ID, exam.getId());
                startActivity(i);
            }
        });

        loadDataFromSqlite();
        syncIfOnline();
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadDataFromSqlite();
    }

    private void bindStaticSpinner(Spinner spinner, String[] labels, int defaultIdx) {
        ArrayAdapter<String> ad = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_item, labels);
        ad.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(ad);
        spinner.setSelection(defaultIdx);
    }

    private void syncIfOnline() {
        if (!sessionManager.isRemoteSession()) {
            return;
        }
        String userId = sessionManager.getUserId();
        subjectRepository.syncSubjectsFromBackend(userId, new ApiCallback<List<Subject>>() {
            @Override
            public void onSuccess(List<Subject> result) {
                if (isFinishing() || isDestroyed()) return;
                documentRepository.syncDocumentsFromBackend(userId, null, new ApiCallback<List<DocumentItem>>() {
                    @Override
                    public void onSuccess(List<DocumentItem> docs) {
                        if (isFinishing() || isDestroyed()) return;
                        examRepository.syncExamsFromBackend(userId, null, new ApiCallback<List<Exam>>() {
                            @Override
                            public void onSuccess(List<Exam> exams) {
                                if (isFinishing() || isDestroyed()) return;
                                loadDataFromSqlite();
                            }

                            @Override
                            public void onError(int statusCode, String message) {
                                loadDataFromSqlite();
                            }
                        });
                    }

                    @Override
                    public void onError(int statusCode, String message) {
                        loadDataFromSqlite();
                    }
                });
            }

            @Override
            public void onError(int statusCode, String message) {
                // Giữ dữ liệu SQLite cục bộ
            }
        });
    }

    private void loadDataFromSqlite() {
        String userId = sessionManager.getUserId();

        subjectList.clear();
        subjectList.addAll(subjectRepository.getAllSubjectsForUser(userId));
        subjectNameMap.clear();
        List<String> subjLabels = new ArrayList<>();
        int selectedIdx = 0;

        if (subjectList.isEmpty()) {
            subjLabels.add("Chưa có môn học nào");
        } else {
            for (int i = 0; i < subjectList.size(); i++) {
                Subject s = subjectList.get(i);
                subjectNameMap.put(s.getId(), s.getName());
                int readyDocs = documentRepository.getCompletedDocumentsForUser(userId, s.getId()).size();
                subjLabels.add(s.getName() + " (" + readyDocs + " tài liệu sẵn sàng)");
                if (preselectedSubjectId > 0 && s.getId() == preselectedSubjectId) {
                    selectedIdx = i;
                }
            }
        }
        ArrayAdapter<String> subjAdapter = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_item, subjLabels);
        subjAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spExamSubject.setAdapter(subjAdapter);
        if (!subjectList.isEmpty()) {
            spExamSubject.setSelection(selectedIdx);
        }
        updatePickDocsButtonLabel();

        examHistory.clear();
        examHistory.addAll(examRepository.getExamsForUser(userId, null));
        historyAdapter.notifyDataSetChanged();

        tvExamHistoryHeader.setText("Lịch sử bài thi (" + examHistory.size() + ")");
        if (examHistory.isEmpty()) {
            lvExamHistory.setVisibility(View.GONE);
            tvExamHistoryEmpty.setVisibility(View.VISIBLE);
        } else {
            lvExamHistory.setVisibility(View.VISIBLE);
            tvExamHistoryEmpty.setVisibility(View.GONE);
        }
    }

    private Subject getCurrentSubject() {
        int pos = spExamSubject.getSelectedItemPosition();
        if (pos < 0 || pos >= subjectList.size()) return null;
        return subjectList.get(pos);
    }

    private void updatePickDocsButtonLabel() {
        Subject subj = getCurrentSubject();
        if (subj == null) {
            btnExamPickDocs.setText("Nguồn: Chưa có môn học");
            return;
        }
        int totalReady = documentRepository.getCompletedDocumentsForUser(
                sessionManager.getUserId(), subj.getId()).size();
        if (selectedDocs.isEmpty()) {
            btnExamPickDocs.setText("Nguồn: Tất cả tài liệu COMPLETED (" + totalReady + ")");
        } else {
            btnExamPickDocs.setText("Nguồn: Đã chọn " + selectedDocs.size() + " / " + totalReady + " tài liệu");
        }
    }

    private void showPickDocumentsDialog() {
        Subject subj = getCurrentSubject();
        if (subj == null) {
            Toast.makeText(this, "Vui lòng tạo môn học trước.", Toast.LENGTH_SHORT).show();
            return;
        }
        List<DocumentItem> readyDocs = documentRepository.getCompletedDocumentsForUser(
                sessionManager.getUserId(), subj.getId());
        if (readyDocs.isEmpty()) {
            Toast.makeText(this,
                    "Môn học này chưa có tài liệu COMPLETED.", Toast.LENGTH_LONG).show();
            return;
        }

        String[] labels = new String[readyDocs.size()];
        boolean[] checked = new boolean[readyDocs.size()];
        Set<Long> selIds = new HashSet<>();
        for (DocumentItem d : selectedDocs) selIds.add(d.getId());
        for (int i = 0; i < readyDocs.size(); i++) {
            DocumentItem d = readyDocs.get(i);
            labels[i] = d.getFileName() + " (" + d.getTotalPages() + " trang)";
            checked[i] = selIds.contains(d.getId());
        }

        new AlertDialog.Builder(this)
                .setTitle("Chọn tài liệu tạo đề (bỏ trống = tất cả)")
                .setMultiChoiceItems(labels, checked, (d, which, isChecked) -> checked[which] = isChecked)
                .setPositiveButton("Áp dụng", (d, w) -> {
                    selectedDocs.clear();
                    for (int i = 0; i < readyDocs.size(); i++) {
                        if (checked[i]) selectedDocs.add(readyDocs.get(i));
                    }
                    updatePickDocsButtonLabel();
                })
                .setNeutralButton("Chọn tất cả", (d, w) -> {
                    selectedDocs.clear();
                    updatePickDocsButtonLabel();
                })
                .setNegativeButton("Hủy", null)
                .show();
    }

    private void handleGenerateExam() {
        if (isGenerating) return;

        if (!sessionManager.isRemoteSession()) {
            new AlertDialog.Builder(this)
                    .setTitle("Cần kết nối Backend AI")
                    .setMessage("Tính năng tạo đề thi AI mới yêu cầu đăng nhập tài khoản trực tuyến kết nối Backend ("
                            + sessionManager.getBackendUrl() + ").\n\n"
                            + "Bạn vẫn có thể nhấn vào lịch sử bên dưới để xem lại kết quả các bài thi đã lưu.")
                    .setPositiveButton("Đóng", null)
                    .show();
            return;
        }

        Subject subj = getCurrentSubject();
        if (subj == null) {
            Toast.makeText(this, "Vui lòng chọn môn học.", Toast.LENGTH_SHORT).show();
            return;
        }

        String userId = sessionManager.getUserId();
        List<DocumentItem> readyDocs = documentRepository.getCompletedDocumentsForUser(userId, subj.getId());
        if (readyDocs.isEmpty()) {
            Toast.makeText(this,
                    "Môn \"" + subj.getName() + "\" chưa có tài liệu COMPLETED để tạo đề.",
                    Toast.LENGTH_LONG).show();
            return;
        }

        List<String> qTypes = new ArrayList<>();
        if (chkTypeSingle.isChecked()) qTypes.add("SINGLE_CHOICE");
        if (chkTypeMultiple.isChecked()) qTypes.add("MULTIPLE_CHOICE");
        if (chkTypeTrueFalse.isChecked()) qTypes.add("TRUE_FALSE");
        if (chkTypeEssay.isChecked()) qTypes.add("ESSAY");
        if (qTypes.isEmpty()) {
            Toast.makeText(this, "Vui lòng chọn ít nhất 1 dạng câu hỏi.", Toast.LENGTH_SHORT).show();
            return;
        }

        int numQuestions = QUESTION_COUNTS[spExamNumQuestions.getSelectedItemPosition()];
        String difficulty = DIFFICULTY_CODES[spExamDifficulty.getSelectedItemPosition()];
        int durationMinutes = DURATIONS_MIN[spExamDuration.getSelectedItemPosition()];
        String topic = edtExamTopic.getText().toString().trim();

        setGeneratingState(true);
        examRepository.generateExamSynced(
                userId,
                subj,
                selectedDocs,
                topic,
                numQuestions,
                difficulty,
                qTypes,
                durationMinutes,
                null,
                new ApiCallback<ExamRepository.ExamDetailBundle>() {
                    @Override
                    public void onSuccess(ExamRepository.ExamDetailBundle bundle) {
                        if (isFinishing() || isDestroyed()) return;
                        setGeneratingState(false);
                        Intent i = new Intent(ExamConfigActivity.this, ExamTakingActivity.class);
                        i.putExtra(ExamTakingActivity.EXTRA_EXAM_ID, bundle.exam.getId());
                        startActivity(i);
                    }

                    @Override
                    public void onError(int statusCode, String message) {
                        if (isFinishing() || isDestroyed()) return;
                        setGeneratingState(false);
                        new AlertDialog.Builder(ExamConfigActivity.this)
                                .setTitle("Không thể tạo đề thi")
                                .setMessage(message)
                                .setPositiveButton("Đóng", null)
                                .show();
                    }
                }
        );
    }

    private void setGeneratingState(boolean loading) {
        isGenerating = loading;
        btnGenerateExam.setEnabled(!loading);
        layoutExamGenLoading.setVisibility(loading ? View.VISIBLE : View.GONE);
    }
}
