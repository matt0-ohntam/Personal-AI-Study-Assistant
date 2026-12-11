package com.example.studyassistant.activities;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.ListView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.example.studyassistant.R;
import com.example.studyassistant.adapters.ActivityHistoryAdapter;
import com.example.studyassistant.models.Subject;
import com.example.studyassistant.network.ApiCallback;
import com.example.studyassistant.repositories.LearningStatsRepository;
import com.example.studyassistant.repositories.SubjectRepository;
import com.example.studyassistant.utils.SessionManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Màn hình Tiến độ & Phân tích Học tập chi tiết (Màn hình 18 - Module 8).
 * Hiển thị tiến độ theo từng môn, tỷ lệ trả lời đúng, số thẻ đã nhớ, chủ đề yếu và lịch sử hoạt động thực tế.
 */
public class LearningProgressActivity extends AppCompatActivity {

    private Spinner spProgressSubject;
    private TextView tvSubjProgSummary;
    private TextView tvSubjProgWeakTopics;
    private TextView tvActivityHistoryHeader;
    private ListView lvActivityHistory;
    private TextView tvActivityHistoryEmpty;

    private SessionManager sessionManager;
    private SubjectRepository subjectRepository;
    private LearningStatsRepository statsRepository;

    private final List<Subject> subjects = new ArrayList<>();
    private final List<LearningStatsRepository.ActivityItem> activityItems = new ArrayList<>();
    private ActivityHistoryAdapter historyAdapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_learning_progress);

        sessionManager = new SessionManager(this);
        subjectRepository = new SubjectRepository(this);
        statsRepository = new LearningStatsRepository(this);

        ImageButton btnBack = findViewById(R.id.btnBackProgress);
        spProgressSubject = findViewById(R.id.spProgressSubject);
        tvSubjProgSummary = findViewById(R.id.tvSubjProgSummary);
        tvSubjProgWeakTopics = findViewById(R.id.tvSubjProgWeakTopics);
        Button btnPracticeExam = findViewById(R.id.btnProgPracticeExam);
        Button btnOpenFlashcards = findViewById(R.id.btnProgOpenFlashcards);
        tvActivityHistoryHeader = findViewById(R.id.tvActivityHistoryHeader);
        lvActivityHistory = findViewById(R.id.lvActivityHistory);
        tvActivityHistoryEmpty = findViewById(R.id.tvActivityHistoryEmpty);

        btnBack.setOnClickListener(v -> finish());

        historyAdapter = new ActivityHistoryAdapter(this, activityItems);
        lvActivityHistory.setAdapter(historyAdapter);

        spProgressSubject.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) {
                if (pos >= 0 && pos < subjects.size()) {
                    loadSelectedSubjectProgress(subjects.get(pos));
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });

        btnPracticeExam.setOnClickListener(v -> {
            Subject selected = getSelectedSubject();
            Intent intent = new Intent(this, ExamConfigActivity.class);
            if (selected != null) {
                intent.putExtra(ExamConfigActivity.EXTRA_PRESELECTED_SUBJECT_ID, selected.getId());
            }
            startActivity(intent);
        });

        btnOpenFlashcards.setOnClickListener(v ->
                startActivity(new Intent(this, FlashcardListActivity.class)));

        loadSubjectsAndHistory();
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadSubjectsAndHistory();
    }

    private Subject getSelectedSubject() {
        int pos = spProgressSubject.getSelectedItemPosition();
        if (pos < 0 || pos >= subjects.size()) return null;
        return subjects.get(pos);
    }

    private void loadSubjectsAndHistory() {
        String userId = sessionManager.getUserId();
        boolean remote = sessionManager.isRemoteSession();

        bindSubjectsSpinner(subjectRepository.getAllSubjectsForUser(userId));
        if (remote) {
            subjectRepository.syncSubjectsFromBackend(userId, new ApiCallback<List<Subject>>() {
                @Override
                public void onSuccess(List<Subject> synced) {
                    if (isFinishing() || isDestroyed()) return;
                    bindSubjectsSpinner(synced);
                }

                @Override
                public void onError(int statusCode, String message) {
                    // Giữ danh sách môn học cục bộ
                }
            });
        }

        // Hiển thị nhanh lịch sử SQLite trước, rồi làm mới từ /api/progress/history nếu online
        renderHistoryList(statsRepository.loadLocalActivityHistory(userId));
        statsRepository.fetchActivityHistorySynced(userId, remote,
                new ApiCallback<List<LearningStatsRepository.ActivityItem>>() {
                    @Override
                    public void onSuccess(List<LearningStatsRepository.ActivityItem> result) {
                        if (isFinishing() || isDestroyed()) return;
                        renderHistoryList(result);
                    }

                    @Override
                    public void onError(int statusCode, String message) {
                        if (isFinishing() || isDestroyed()) return;
                        Toast.makeText(LearningProgressActivity.this, message, Toast.LENGTH_SHORT).show();
                    }
                });
    }

    private void bindSubjectsSpinner(List<Subject> loadedSubjects) {
        subjects.clear();
        if (loadedSubjects != null) {
            subjects.addAll(loadedSubjects);
        }
        List<String> labels = new ArrayList<>();
        if (subjects.isEmpty()) {
            labels.add("Chưa có môn học nào");
            tvSubjProgSummary.setText("Chưa có môn học nào để thống kê. Hãy tạo môn học và tải tài liệu trước.");
            tvSubjProgWeakTopics.setText("Chủ đề cần ôn tập lại: --");
        } else {
            for (Subject s : subjects) {
                labels.add(s.getName());
            }
        }

        ArrayAdapter<String> spAdapter = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_item, labels);
        spAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spProgressSubject.setAdapter(spAdapter);

        if (!subjects.isEmpty()) {
            loadSelectedSubjectProgress(subjects.get(0));
        }
    }

    private void loadSelectedSubjectProgress(Subject subject) {
        String userId = sessionManager.getUserId();
        renderSubjectStat(statsRepository.loadLocalSubjectProgress(userId, subject));

        statsRepository.fetchSubjectProgressSynced(
                subject, userId, sessionManager.isRemoteSession(),
                new ApiCallback<LearningStatsRepository.SubjectProgressStat>() {
                    @Override
                    public void onSuccess(LearningStatsRepository.SubjectProgressStat stat) {
                        if (isFinishing() || isDestroyed()) return;
                        Subject current = getSelectedSubject();
                        if (current != null && current.getId() == subject.getId()) {
                            renderSubjectStat(stat);
                        }
                    }

                    @Override
                    public void onError(int statusCode, String message) {
                        // Đã hiển thị số liệu SQLite cục bộ
                    }
                });
    }

    private void renderSubjectStat(LearningStatsRepository.SubjectProgressStat stat) {
        String avgStr = stat.averageScore != null
                ? String.format(Locale.US, "%.1f / 10", stat.averageScore) : "--";
        String accStr = stat.accuracyRate != null
                ? String.format(Locale.US, "%.1f%%", stat.accuracyRate) : "--";

        String summary = "• Tài liệu đã tải: " + stat.documentCount + " tài liệu\n"
                + "• Đề thi đã hoàn thành: " + stat.completedExams + " bài\n"
                + "• Điểm trung bình: " + avgStr + " • Tỷ lệ câu đúng: " + accStr + "\n"
                + "• Flashcard đã thuộc: " + stat.flashcardsRemembered
                + " / " + stat.flashcardsTotal + " thẻ";
        tvSubjProgSummary.setText(summary);

        if (stat.weakTopics == null || stat.weakTopics.isEmpty()) {
            tvSubjProgWeakTopics.setText(
                    "Kiến thức cần ôn lại: Chưa ghi nhận chủ đề trả lời sai trong môn này.");
        } else {
            StringBuilder sb = new StringBuilder("Chủ đề hay trả lời sai cần ôn tập lại:\n");
            for (String w : stat.weakTopics) {
                sb.append("• ").append(w).append("\n");
            }
            tvSubjProgWeakTopics.setText(sb.toString().trim());
        }
    }

    private void renderHistoryList(List<LearningStatsRepository.ActivityItem> items) {
        activityItems.clear();
        if (items != null) {
            activityItems.addAll(items);
        }
        historyAdapter.notifyDataSetChanged();

        tvActivityHistoryHeader.setText("Lịch sử hoạt động học tập (" + activityItems.size() + ")");
        if (activityItems.isEmpty()) {
            lvActivityHistory.setVisibility(View.GONE);
            tvActivityHistoryEmpty.setVisibility(View.VISIBLE);
        } else {
            lvActivityHistory.setVisibility(View.VISIBLE);
            tvActivityHistoryEmpty.setVisibility(View.GONE);
        }
    }
}
