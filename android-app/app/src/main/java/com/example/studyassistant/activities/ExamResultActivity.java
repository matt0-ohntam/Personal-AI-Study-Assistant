package com.example.studyassistant.activities;

import android.os.Bundle;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.example.studyassistant.R;
import com.example.studyassistant.adapters.ExamResultAdapter;
import com.example.studyassistant.models.Exam;
import com.example.studyassistant.models.ExamQuestion;
import com.example.studyassistant.network.ApiCallback;
import com.example.studyassistant.repositories.ExamRepository;
import com.example.studyassistant.utils.SessionManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Màn hình Kết quả & Giải thích Bài thi (Màn hình 15 - Module 6).
 */
public class ExamResultActivity extends AppCompatActivity {

    public static final String EXTRA_EXAM_ID = "extra_exam_id";

    private TextView tvExamResultTitle;
    private TextView tvExamResultScore;
    private TextView tvExamResultStats;
    private ListView lvExamResultQuestions;

    private SessionManager sessionManager;
    private ExamRepository examRepository;
    private long localExamId = -1L;

    private final List<ExamQuestion> questionList = new ArrayList<>();
    private ExamResultAdapter resultAdapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_exam_result);

        if (getIntent() != null) {
            localExamId = getIntent().getLongExtra(EXTRA_EXAM_ID, -1L);
        }
        if (localExamId <= 0) {
            finish();
            return;
        }

        sessionManager = new SessionManager(this);
        examRepository = new ExamRepository(this);

        ImageButton btnBack = findViewById(R.id.btnBackExamResult);
        tvExamResultTitle = findViewById(R.id.tvExamResultTitle);
        tvExamResultScore = findViewById(R.id.tvExamResultScore);
        tvExamResultStats = findViewById(R.id.tvExamResultStats);
        lvExamResultQuestions = findViewById(R.id.lvExamResultQuestions);
        Button btnDone = findViewById(R.id.btnExamResultDone);

        btnBack.setOnClickListener(v -> finish());
        btnDone.setOnClickListener(v -> finish());

        resultAdapter = new ExamResultAdapter(this, questionList);
        lvExamResultQuestions.setAdapter(resultAdapter);

        renderFromSqlite();
        examRepository.loadExamResultSynced(
                localExamId,
                sessionManager.getUserId(),
                sessionManager.isRemoteSession(),
                new ApiCallback<ExamRepository.ExamDetailBundle>() {
                    @Override
                    public void onSuccess(ExamRepository.ExamDetailBundle bundle) {
                        if (isFinishing() || isDestroyed()) return;
                        bindResultBundle(bundle.exam, bundle.questions);
                    }

                    @Override
                    public void onError(int statusCode, String message) {
                        if (isFinishing() || isDestroyed()) return;
                        if (questionList.isEmpty()) {
                            Toast.makeText(ExamResultActivity.this, message, Toast.LENGTH_LONG).show();
                        }
                    }
                }
        );
    }

    private void renderFromSqlite() {
        Exam exam = examRepository.getExamById(localExamId, sessionManager.getUserId());
        if (exam != null) {
            bindResultBundle(exam, examRepository.getQuestionsForExam(localExamId));
        }
    }

    private void bindResultBundle(Exam exam, List<ExamQuestion> questions) {
        tvExamResultTitle.setText(exam.getTitle());
        double sc = exam.getScore() != null ? exam.getScore() : 0.0;
        tvExamResultScore.setText(String.format(Locale.US, "%.1f / 10", sc));
        tvExamResultStats.setText("Đúng " + exam.getCorrectCount() + " / "
                + exam.getTotalQuestions() + " câu • "
                + ("SUBMITTED".equalsIgnoreCase(exam.getStatus()) ? "Đã chấm điểm" : exam.getStatus()));

        questionList.clear();
        if (questions != null) {
            questionList.addAll(questions);
        }
        resultAdapter.notifyDataSetChanged();
    }
}
