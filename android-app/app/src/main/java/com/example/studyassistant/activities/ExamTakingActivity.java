package com.example.studyassistant.activities;

import android.content.Intent;
import android.os.Bundle;
import android.os.CountDownTimer;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.example.studyassistant.R;
import com.example.studyassistant.models.Exam;
import com.example.studyassistant.models.ExamQuestion;
import com.example.studyassistant.network.ApiCallback;
import com.example.studyassistant.repositories.ExamRepository;
import com.example.studyassistant.utils.SessionManager;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Màn hình Làm bài kiểm tra (Màn hình 14 - Module 6).
 * Hỗ trợ đủ 4 dạng câu hỏi (SINGLE_CHOICE, MULTIPLE_CHOICE, TRUE_FALSE, ESSAY),
 * đồng hồ đếm ngược và nộp bài chấm điểm thực tế trên Backend.
 */
public class ExamTakingActivity extends AppCompatActivity {

    public static final String EXTRA_EXAM_ID = "extra_exam_id";

    private TextView tvExamTakingTitle;
    private TextView tvExamTimer;
    private TextView tvExamQuestionCounter;
    private TextView tvExamQuestionBadge;
    private TextView tvExamQuestionText;
    private RadioGroup rgExamSingleOptions;
    private LinearLayout layoutExamMultiOptions;
    private EditText edtExamEssayAnswer;
    private LinearLayout layoutExamSubmitting;
    private Button btnExamPrev;
    private Button btnExamNext;
    private Button btnExamSubmit;

    private SessionManager sessionManager;
    private ExamRepository examRepository;
    private final Gson gson = new Gson();
    private final Type optionListType = new TypeToken<List<String>>() {}.getType();

    private long localExamId = -1L;
    private Exam currentExam;
    private final List<ExamQuestion> questions = new ArrayList<>();
    private final Map<Long, String> answersByLocalQid = new HashMap<>();
    private final List<CheckBox> activeMultiCheckBoxes = new ArrayList<>();

    private int currentIndex = 0;
    private CountDownTimer countDownTimer;
    private long examStartMillis = 0L;
    private boolean isSubmitting = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_exam_taking);

        if (getIntent() != null) {
            localExamId = getIntent().getLongExtra(EXTRA_EXAM_ID, -1L);
        }
        if (localExamId <= 0) {
            finish();
            return;
        }

        sessionManager = new SessionManager(this);
        examRepository = new ExamRepository(this);

        ImageButton btnBack = findViewById(R.id.btnBackExamTaking);
        tvExamTakingTitle = findViewById(R.id.tvExamTakingTitle);
        tvExamTimer = findViewById(R.id.tvExamTimer);
        tvExamQuestionCounter = findViewById(R.id.tvExamQuestionCounter);
        tvExamQuestionBadge = findViewById(R.id.tvExamQuestionBadge);
        tvExamQuestionText = findViewById(R.id.tvExamQuestionText);
        rgExamSingleOptions = findViewById(R.id.rgExamSingleOptions);
        layoutExamMultiOptions = findViewById(R.id.layoutExamMultiOptions);
        edtExamEssayAnswer = findViewById(R.id.edtExamEssayAnswer);
        layoutExamSubmitting = findViewById(R.id.layoutExamSubmitting);
        btnExamPrev = findViewById(R.id.btnExamPrev);
        btnExamNext = findViewById(R.id.btnExamNext);
        btnExamSubmit = findViewById(R.id.btnExamSubmit);

        btnBack.setOnClickListener(v -> confirmExitExam());
        btnExamPrev.setOnClickListener(v -> {
            saveCurrentInput();
            if (currentIndex > 0) {
                currentIndex--;
                renderCurrentQuestion();
            }
        });
        btnExamNext.setOnClickListener(v -> {
            saveCurrentInput();
            if (currentIndex < questions.size() - 1) {
                currentIndex++;
                renderCurrentQuestion();
            }
        });
        btnExamSubmit.setOnClickListener(v -> {
            saveCurrentInput();
            confirmSubmitExam();
        });

        loadExamBundle();
    }

    @Override
    protected void onDestroy() {
        if (countDownTimer != null) {
            countDownTimer.cancel();
            countDownTimer = null;
        }
        super.onDestroy();
    }

    private void loadExamBundle() {
        examRepository.loadExamForTakingSynced(
                localExamId,
                sessionManager.getUserId(),
                sessionManager.isRemoteSession(),
                new ApiCallback<ExamRepository.ExamDetailBundle>() {
                    @Override
                    public void onSuccess(ExamRepository.ExamDetailBundle bundle) {
                        if (isFinishing() || isDestroyed()) return;
                        currentExam = bundle.exam;
                        questions.clear();
                        questions.addAll(bundle.questions);
                        if (questions.isEmpty()) {
                            Toast.makeText(ExamTakingActivity.this,
                                    "Đề thi chưa có dữ liệu câu hỏi.", Toast.LENGTH_LONG).show();
                            finish();
                            return;
                        }
                        tvExamTakingTitle.setText(currentExam.getTitle());
                        startTimer(Math.max(currentExam.getDuration(), 1));
                        renderCurrentQuestion();
                    }

                    @Override
                    public void onError(int statusCode, String message) {
                        if (isFinishing() || isDestroyed()) return;
                        Toast.makeText(ExamTakingActivity.this, message, Toast.LENGTH_LONG).show();
                        finish();
                    }
                }
        );
    }

    private void startTimer(int durationMinutes) {
        if (countDownTimer != null) {
            countDownTimer.cancel();
        }
        examStartMillis = System.currentTimeMillis();
        long totalMs = durationMinutes * 60_000L;
        countDownTimer = new CountDownTimer(totalMs, 1000L) {
            @Override
            public void onTick(long millisUntilFinished) {
                long totalSec = millisUntilFinished / 1000L;
                long min = totalSec / 60L;
                long sec = totalSec % 60L;
                tvExamTimer.setText(String.format(Locale.US, "%02d:%02d", min, sec));
            }

            @Override
            public void onFinish() {
                tvExamTimer.setText("00:00");
                if (!isFinishing() && !isDestroyed() && !isSubmitting) {
                    Toast.makeText(ExamTakingActivity.this,
                            "Hết thời gian làm bài! Hệ thống tự động nộp bài.",
                            Toast.LENGTH_SHORT).show();
                    saveCurrentInput();
                    performSubmitExam();
                }
            }
        }.start();
    }

    private void renderCurrentQuestion() {
        if (questions.isEmpty()) return;
        ExamQuestion q = questions.get(currentIndex);

        tvExamQuestionCounter.setText("Câu " + (currentIndex + 1) + " / " + questions.size());
        tvExamQuestionBadge.setText(q.getQuestionType() + " • " + q.getDifficulty());
        tvExamQuestionText.setText(q.getQuestionText());

        btnExamPrev.setEnabled(currentIndex > 0);
        btnExamNext.setEnabled(currentIndex < questions.size() - 1);

        rgExamSingleOptions.setVisibility(View.GONE);
        rgExamSingleOptions.removeAllViews();
        rgExamSingleOptions.clearCheck();

        layoutExamMultiOptions.setVisibility(View.GONE);
        layoutExamMultiOptions.removeAllViews();
        activeMultiCheckBoxes.clear();

        edtExamEssayAnswer.setVisibility(View.GONE);
        edtExamEssayAnswer.setText("");

        String qType = q.getQuestionType() != null ? q.getQuestionType().toUpperCase(Locale.US) : "SINGLE_CHOICE";
        List<String> options = parseOptions(q.getOptionsJson());
        String savedAns = answersByLocalQid.get(q.getId());

        if ("ESSAY".equals(qType)) {
            edtExamEssayAnswer.setVisibility(View.VISIBLE);
            if (savedAns != null) {
                edtExamEssayAnswer.setText(savedAns);
            }
        } else if ("MULTIPLE_CHOICE".equals(qType)) {
            layoutExamMultiOptions.setVisibility(View.VISIBLE);
            Set<String> selectedTokens = new HashSet<>();
            if (savedAns != null && !savedAns.isEmpty()) {
                for (String part : savedAns.split(",")) {
                    selectedTokens.add(extractChoiceToken(part.trim()));
                }
            }
            for (String opt : options) {
                CheckBox cb = new CheckBox(this);
                cb.setText(opt);
                cb.setTextSize(14f);
                cb.setPadding(8, 12, 8, 12);
                cb.setChecked(selectedTokens.contains(extractChoiceToken(opt)));
                layoutExamMultiOptions.addView(cb);
                activeMultiCheckBoxes.add(cb);
            }
        } else {
            // SINGLE_CHOICE hoặc TRUE_FALSE
            if ("TRUE_FALSE".equals(qType) && options.isEmpty()) {
                options.add("Đúng");
                options.add("Sai");
            }
            rgExamSingleOptions.setVisibility(View.VISIBLE);
            for (int i = 0; i < options.size(); i++) {
                String opt = options.get(i);
                RadioButton rb = new RadioButton(this);
                rb.setId(View.generateViewId());
                rb.setText(opt);
                rb.setTextSize(14f);
                rb.setPadding(8, 12, 8, 12);
                rgExamSingleOptions.addView(rb);
                if (savedAns != null && savedAns.equals(opt)) {
                    rb.setChecked(true);
                }
            }
        }
    }

    private void saveCurrentInput() {
        if (questions.isEmpty() || currentIndex < 0 || currentIndex >= questions.size()) return;
        ExamQuestion q = questions.get(currentIndex);
        String qType = q.getQuestionType() != null ? q.getQuestionType().toUpperCase(Locale.US) : "SINGLE_CHOICE";

        if ("ESSAY".equals(qType)) {
            answersByLocalQid.put(q.getId(), edtExamEssayAnswer.getText().toString().trim());
        } else if ("MULTIPLE_CHOICE".equals(qType)) {
            List<String> chosenTokens = new ArrayList<>();
            for (CheckBox cb : activeMultiCheckBoxes) {
                if (cb.isChecked()) {
                    chosenTokens.add(extractChoiceToken(cb.getText().toString()));
                }
            }
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < chosenTokens.size(); i++) {
                if (i > 0) sb.append(", ");
                sb.append(chosenTokens.get(i));
            }
            answersByLocalQid.put(q.getId(), sb.toString());
        } else {
            int checkedId = rgExamSingleOptions.getCheckedRadioButtonId();
            if (checkedId != -1) {
                RadioButton selectedRb = rgExamSingleOptions.findViewById(checkedId);
                if (selectedRb != null) {
                    answersByLocalQid.put(q.getId(), selectedRb.getText().toString());
                }
            }
        }
    }

    private String extractChoiceToken(String rawOption) {
        if (rawOption == null) return "";
        String t = rawOption.trim();
        if (t.length() >= 2 && Character.isLetter(t.charAt(0))
                && (t.charAt(1) == '.' || t.charAt(1) == ')' || t.charAt(1) == ':')) {
            return String.valueOf(Character.toUpperCase(t.charAt(0)));
        }
        return t;
    }

    private List<String> parseOptions(String json) {
        if (json == null || json.trim().isEmpty()) {
            return new ArrayList<>();
        }
        try {
            List<String> parsed = gson.fromJson(json, optionListType);
            return parsed != null ? parsed : new ArrayList<>();
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    private void confirmExitExam() {
        new AlertDialog.Builder(this)
                .setTitle("Thoát làm bài")
                .setMessage("Bài làm chưa nộp sẽ không được tính điểm. Bạn muốn thoát chứ?")
                .setPositiveButton("Thoát", (d, w) -> finish())
                .setNegativeButton("Làm tiếp", null)
                .show();
    }

    private void confirmSubmitExam() {
        int unanswered = 0;
        for (ExamQuestion q : questions) {
            String ans = answersByLocalQid.get(q.getId());
            if (ans == null || ans.trim().isEmpty()) {
                unanswered++;
            }
        }
        String msg = unanswered > 0
                ? ("Còn " + unanswered + " câu chưa trả lời. Bạn vẫn muốn nộp bài ngay?")
                : "Bạn đã trả lời đủ các câu hỏi. Xác nhận nộp bài để chấm điểm?";

        new AlertDialog.Builder(this)
                .setTitle("Nộp bài thi")
                .setMessage(msg)
                .setPositiveButton("Nộp bài", (d, w) -> performSubmitExam())
                .setNegativeButton("Kiểm tra lại", null)
                .show();
    }

    private void performSubmitExam() {
        if (isSubmitting || currentExam == null) return;
        isSubmitting = true;
        if (countDownTimer != null) {
            countDownTimer.cancel();
        }
        btnExamPrev.setEnabled(false);
        btnExamNext.setEnabled(false);
        btnExamSubmit.setEnabled(false);
        layoutExamSubmitting.setVisibility(View.VISIBLE);

        int timeSpentSec = (int) Math.max(1L, (System.currentTimeMillis() - examStartMillis) / 1000L);

        examRepository.submitExamSynced(
                currentExam,
                sessionManager.getUserId(),
                questions,
                answersByLocalQid,
                timeSpentSec,
                new ApiCallback<ExamRepository.ExamDetailBundle>() {
                    @Override
                    public void onSuccess(ExamRepository.ExamDetailBundle result) {
                        if (isFinishing() || isDestroyed()) return;
                        Intent i = new Intent(ExamTakingActivity.this, ExamResultActivity.class);
                        i.putExtra(ExamResultActivity.EXTRA_EXAM_ID, result.exam.getId());
                        startActivity(i);
                        finish();
                    }

                    @Override
                    public void onError(int statusCode, String message) {
                        if (isFinishing() || isDestroyed()) return;
                        isSubmitting = false;
                        btnExamPrev.setEnabled(currentIndex > 0);
                        btnExamNext.setEnabled(currentIndex < questions.size() - 1);
                        btnExamSubmit.setEnabled(true);
                        layoutExamSubmitting.setVisibility(View.GONE);
                        new AlertDialog.Builder(ExamTakingActivity.this)
                                .setTitle("Lỗi nộp bài thi")
                                .setMessage(message)
                                .setPositiveButton("Đóng", null)
                                .show();
                    }
                }
        );
    }
}
