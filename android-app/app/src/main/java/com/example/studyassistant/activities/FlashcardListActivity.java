package com.example.studyassistant.activities;

import android.app.ProgressDialog;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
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
import com.example.studyassistant.adapters.FlashcardAdapter;
import com.example.studyassistant.models.DocumentItem;
import com.example.studyassistant.models.Flashcard;
import com.example.studyassistant.models.Subject;
import com.example.studyassistant.network.ApiCallback;
import com.example.studyassistant.repositories.DocumentRepository;
import com.example.studyassistant.repositories.FlashcardRepository;
import com.example.studyassistant.repositories.SubjectRepository;
import com.example.studyassistant.utils.SessionManager;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Màn hình Quản lý Flashcard (Màn hình 16 - Module 7).
 * Cho phép sinh thẻ tự động bằng AI từ tài liệu COMPLETED, thêm/sửa/xóa thủ công,
 * lọc theo môn học và mở chế độ học/ôn tập Spaced Repetition.
 */
public class FlashcardListActivity extends AppCompatActivity {

    private static final String[] DIFFICULTIES = {"EASY", "MEDIUM", "HARD"};

    private Spinner spSubjectFilter;
    private TextView tvFlashcardStats;
    private ListView lvFlashcards;
    private LinearLayout layoutEmpty;

    private SessionManager sessionManager;
    private SubjectRepository subjectRepository;
    private DocumentRepository documentRepository;
    private FlashcardRepository flashcardRepository;

    private final List<Subject> subjects = new ArrayList<>();
    private final List<Flashcard> displayedCards = new ArrayList<>();
    private final Map<Long, String> subjectNameMap = new HashMap<>();
    private FlashcardAdapter adapter;
    private Long selectedSubjectId = null;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_flashcard_list);

        sessionManager = new SessionManager(this);
        subjectRepository = new SubjectRepository(this);
        documentRepository = new DocumentRepository(this);
        flashcardRepository = new FlashcardRepository(this);

        ImageButton btnBack = findViewById(R.id.btnBackFlashcardList);
        spSubjectFilter = findViewById(R.id.spFlashcardSubjectFilter);
        tvFlashcardStats = findViewById(R.id.tvFlashcardStats);
        Button btnStudyDue = findViewById(R.id.btnFlashcardStudyDue);
        Button btnStudyAll = findViewById(R.id.btnFlashcardStudyAll);
        Button btnGenAi = findViewById(R.id.btnFlashcardGenAi);
        Button btnAddManual = findViewById(R.id.btnFlashcardAddManual);
        lvFlashcards = findViewById(R.id.lvFlashcards);
        layoutEmpty = findViewById(R.id.layoutFlashcardsEmpty);

        btnBack.setOnClickListener(v -> finish());

        adapter = new FlashcardAdapter(this, displayedCards, subjectNameMap,
                new FlashcardAdapter.OnFlashcardActionListener() {
                    @Override
                    public void onEditCard(Flashcard card) {
                        showCardEditorDialog(card);
                    }

                    @Override
                    public void onDeleteCard(Flashcard card) {
                        confirmDeleteCard(card);
                    }
                });
        lvFlashcards.setAdapter(adapter);

        lvFlashcards.setOnItemClickListener((parent, view, position, id) -> {
            Flashcard card = displayedCards.get(position);
            new AlertDialog.Builder(this)
                    .setTitle(card.getFrontContent())
                    .setMessage("Đáp án:\n" + card.getBackContent())
                    .setPositiveButton("Đóng", null)
                    .setNeutralButton("Chỉnh sửa", (d, w) -> showCardEditorDialog(card))
                    .show();
        });

        spSubjectFilter.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) {
                selectedSubjectId = (pos == 0 || pos - 1 >= subjects.size())
                        ? null : subjects.get(pos - 1).getId();
                refreshCardListOnly();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });

        btnStudyDue.setOnClickListener(v -> launchStudySession(true));
        btnStudyAll.setOnClickListener(v -> launchStudySession(false));
        btnGenAi.setOnClickListener(v -> showGenerateAiDialog());
        btnAddManual.setOnClickListener(v -> showCardEditorDialog(null));

        loadSubjectsAndCards();
        syncIfOnline();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshCardListOnly();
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
                documentRepository.syncDocumentsFromBackend(userId, null,
                        new ApiCallback<List<DocumentItem>>() {
                            @Override
                            public void onSuccess(List<DocumentItem> docs) {
                                if (isFinishing() || isDestroyed()) return;
                                flashcardRepository.syncFlashcardsFromBackend(userId, selectedSubjectId,
                                        new ApiCallback<List<Flashcard>>() {
                                            @Override
                                            public void onSuccess(List<Flashcard> cards) {
                                                if (isFinishing() || isDestroyed()) return;
                                                loadSubjectsAndCards();
                                            }

                                            @Override
                                            public void onError(int statusCode, String message) {
                                                loadSubjectsAndCards();
                                            }
                                        });
                            }

                            @Override
                            public void onError(int statusCode, String message) {
                                loadSubjectsAndCards();
                            }
                        });
            }

            @Override
            public void onError(int statusCode, String message) {
                // Giữ dữ liệu cục bộ
            }
        });
    }

    private void loadSubjectsAndCards() {
        String userId = sessionManager.getUserId();
        subjects.clear();
        subjects.addAll(subjectRepository.getAllSubjectsForUser(userId));
        subjectNameMap.clear();

        List<String> filterLabels = new ArrayList<>();
        filterLabels.add("Tất cả môn học");
        int selPos = 0;
        for (int i = 0; i < subjects.size(); i++) {
            Subject s = subjects.get(i);
            subjectNameMap.put(s.getId(), s.getName());
            filterLabels.add(s.getName());
            if (selectedSubjectId != null && selectedSubjectId == s.getId()) {
                selPos = i + 1;
            }
        }

        ArrayAdapter<String> spAdapter = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_item, filterLabels);
        spAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spSubjectFilter.setAdapter(spAdapter);
        spSubjectFilter.setSelection(selPos);

        refreshCardListOnly();
    }

    private void refreshCardListOnly() {
        String userId = sessionManager.getUserId();
        displayedCards.clear();
        displayedCards.addAll(flashcardRepository.getFlashcardsForUser(userId, selectedSubjectId));
        adapter.notifyDataSetChanged();

        int dueCount = flashcardRepository.getDueFlashcardsForUser(userId, selectedSubjectId).size();
        tvFlashcardStats.setText("Tổng số: " + displayedCards.size() + " thẻ • "
                + dueCount + " thẻ cần ôn tập");

        if (displayedCards.isEmpty()) {
            lvFlashcards.setVisibility(View.GONE);
            layoutEmpty.setVisibility(View.VISIBLE);
        } else {
            lvFlashcards.setVisibility(View.VISIBLE);
            layoutEmpty.setVisibility(View.GONE);
        }
    }

    private void launchStudySession(boolean dueOnly) {
        String userId = sessionManager.getUserId();
        List<Flashcard> pool = dueOnly
                ? flashcardRepository.getDueFlashcardsForUser(userId, selectedSubjectId)
                : flashcardRepository.getFlashcardsForUser(userId, selectedSubjectId);
        if (pool.isEmpty()) {
            Toast.makeText(this,
                    dueOnly ? "Tuyệt vời! Hiện không có thẻ nào cần ôn thêm."
                            : "Chưa có thẻ Flashcard nào để học.",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        Intent intent = new Intent(this, FlashcardStudyActivity.class);
        if (selectedSubjectId != null) {
            intent.putExtra(FlashcardStudyActivity.EXTRA_SUBJECT_ID, selectedSubjectId);
        }
        intent.putExtra(FlashcardStudyActivity.EXTRA_DUE_ONLY, dueOnly);
        startActivity(intent);
    }

    private void showGenerateAiDialog() {
        if (!sessionManager.isRemoteSession()) {
            new AlertDialog.Builder(this)
                    .setTitle("Cần kết nối Backend AI")
                    .setMessage("Sinh thẻ Flashcard tự động yêu cầu đăng nhập tài khoản trực tuyến kết nối Backend.")
                    .setPositiveButton("Đóng", null)
                    .show();
            return;
        }

        String userId = sessionManager.getUserId();
        List<DocumentItem> readyDocs = documentRepository.getCompletedDocumentsForUser(
                userId, selectedSubjectId);
        if (readyDocs.isEmpty()) {
            Toast.makeText(this,
                    "Chưa có tài liệu COMPLETED nào để sinh Flashcard.",
                    Toast.LENGTH_LONG).show();
            return;
        }

        int pad = Math.round(16 * getResources().getDisplayMetrics().density);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(pad, pad / 2, pad, 0);

        Spinner spDoc = new Spinner(this);
        List<String> docLabels = new ArrayList<>();
        for (DocumentItem d : readyDocs) {
            docLabels.add(d.getFileName() + " (" + d.getSubjectName() + ")");
        }
        ArrayAdapter<String> docAd = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_item, docLabels);
        docAd.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spDoc.setAdapter(docAd);
        layout.addView(spDoc);

        Spinner spCount = new Spinner(this);
        String[] countLabels = {"5 thẻ", "8 thẻ", "12 thẻ"};
        final int[] counts = {5, 8, 12};
        ArrayAdapter<String> cntAd = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_item, countLabels);
        cntAd.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spCount.setAdapter(cntAd);
        spCount.setSelection(1);
        layout.addView(spCount);

        EditText edtTopic = new EditText(this);
        edtTopic.setHint("Chủ đề ưu tiên (tùy chọn)");
        layout.addView(edtTopic);

        new AlertDialog.Builder(this)
                .setTitle("Sinh Flashcard bằng AI từ tài liệu")
                .setView(layout)
                .setPositiveButton("Tạo bộ thẻ", (d, w) -> {
                    DocumentItem doc = readyDocs.get(spDoc.getSelectedItemPosition());
                    Subject subj = subjectRepository.getSubjectById(doc.getSubjectId(), userId);
                    int count = counts[spCount.getSelectedItemPosition()];
                    String topic = edtTopic.getText().toString().trim();

                    ProgressDialog pd = ProgressDialog.show(
                            this, "Đang tạo Flashcard",
                            "AI đang trích xuất khái niệm trọng tâm từ tài liệu…", true, false);

                    flashcardRepository.generateFlashcardsSynced(
                            userId, subj, doc, count, topic,
                            new ApiCallback<List<Flashcard>>() {
                                @Override
                                public void onSuccess(List<Flashcard> created) {
                                    if (pd.isShowing()) pd.dismiss();
                                    if (isFinishing() || isDestroyed()) return;
                                    Toast.makeText(FlashcardListActivity.this,
                                            "Đã tạo " + created.size() + " thẻ Flashcard mới",
                                            Toast.LENGTH_SHORT).show();
                                    refreshCardListOnly();
                                }

                                @Override
                                public void onError(int statusCode, String message) {
                                    if (pd.isShowing()) pd.dismiss();
                                    if (isFinishing() || isDestroyed()) return;
                                    Toast.makeText(FlashcardListActivity.this,
                                            message, Toast.LENGTH_LONG).show();
                                }
                            });
                })
                .setNegativeButton("Hủy", null)
                .show();
    }

    private void showCardEditorDialog(Flashcard editingCard) {
        String userId = sessionManager.getUserId();
        if (editingCard == null && subjects.isEmpty()) {
            Toast.makeText(this, "Vui lòng tạo môn học trước khi thêm thẻ.", Toast.LENGTH_SHORT).show();
            return;
        }

        int pad = Math.round(16 * getResources().getDisplayMetrics().density);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(pad, pad / 2, pad, 0);

        Spinner spSubj = null;
        if (editingCard == null) {
            spSubj = new Spinner(this);
            List<String> sLabels = new ArrayList<>();
            int defaultPos = 0;
            for (int i = 0; i < subjects.size(); i++) {
                sLabels.add(subjects.get(i).getName());
                if (selectedSubjectId != null && selectedSubjectId == subjects.get(i).getId()) {
                    defaultPos = i;
                }
            }
            ArrayAdapter<String> sAd = new ArrayAdapter<>(
                    this, android.R.layout.simple_spinner_item, sLabels);
            sAd.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            spSubj.setAdapter(sAd);
            spSubj.setSelection(defaultPos);
            layout.addView(spSubj);
        }

        EditText edtFront = new EditText(this);
        edtFront.setHint("Mặt trước (Thuật ngữ / Câu hỏi)");
        if (editingCard != null) edtFront.setText(editingCard.getFrontContent());
        layout.addView(edtFront);

        EditText edtBack = new EditText(this);
        edtBack.setHint("Mặt sau (Định nghĩa / Đáp án)");
        edtBack.setMinLines(2);
        if (editingCard != null) edtBack.setText(editingCard.getBackContent());
        layout.addView(edtBack);

        Spinner spDiff = new Spinner(this);
        ArrayAdapter<String> diffAd = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_item, DIFFICULTIES);
        diffAd.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spDiff.setAdapter(diffAd);
        if (editingCard != null && editingCard.getDifficulty() != null) {
            for (int i = 0; i < DIFFICULTIES.length; i++) {
                if (DIFFICULTIES[i].equals(editingCard.getDifficulty())) {
                    spDiff.setSelection(i);
                    break;
                }
            }
        } else {
            spDiff.setSelection(1);
        }
        layout.addView(spDiff);

        final Spinner finalSpSubj = spSubj;
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(editingCard == null ? "Tạo Flashcard thủ công" : "Chỉnh sửa Flashcard")
                .setView(layout)
                .setPositiveButton("Lưu", null)
                .setNegativeButton("Hủy", null)
                .create();

        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    String front = edtFront.getText().toString().trim();
                    String back = edtBack.getText().toString().trim();
                    if (front.isEmpty()) {
                        edtFront.setError("Vui lòng nhập mặt trước");
                        return;
                    }
                    if (back.isEmpty()) {
                        edtBack.setError("Vui lòng nhập mặt sau");
                        return;
                    }
                    String diff = DIFFICULTIES[spDiff.getSelectedItemPosition()];
                    v.setEnabled(false);

                    if (editingCard == null) {
                        Subject targetSubj = subjects.get(finalSpSubj.getSelectedItemPosition());
                        flashcardRepository.createManualFlashcardSynced(
                                userId, sessionManager.isRemoteSession(), targetSubj, null,
                                front, back, diff, new ApiCallback<Flashcard>() {
                                    @Override
                                    public void onSuccess(Flashcard result) {
                                        if (isFinishing() || isDestroyed()) return;
                                        dialog.dismiss();
                                        refreshCardListOnly();
                                    }

                                    @Override
                                    public void onError(int statusCode, String message) {
                                        if (isFinishing() || isDestroyed()) return;
                                        v.setEnabled(true);
                                        Toast.makeText(FlashcardListActivity.this,
                                                message, Toast.LENGTH_LONG).show();
                                    }
                                });
                    } else {
                        flashcardRepository.updateOrReviewFlashcardSynced(
                                editingCard, userId, sessionManager.isRemoteSession(),
                                front, back, diff, null, new ApiCallback<Flashcard>() {
                                    @Override
                                    public void onSuccess(Flashcard result) {
                                        if (isFinishing() || isDestroyed()) return;
                                        dialog.dismiss();
                                        refreshCardListOnly();
                                    }

                                    @Override
                                    public void onError(int statusCode, String message) {
                                        if (isFinishing() || isDestroyed()) return;
                                        v.setEnabled(true);
                                        Toast.makeText(FlashcardListActivity.this,
                                                message, Toast.LENGTH_LONG).show();
                                    }
                                });
                    }
                }));
        dialog.show();
    }

    private void confirmDeleteCard(Flashcard card) {
        new AlertDialog.Builder(this)
                .setTitle("Xóa Flashcard")
                .setMessage("Bạn chắc chắn muốn xóa thẻ \"" + card.getFrontContent() + "\"?")
                .setPositiveButton("Xóa", (d, w) ->
                        flashcardRepository.deleteFlashcardSynced(
                                card, sessionManager.getUserId(), sessionManager.isRemoteSession(),
                                new ApiCallback<Boolean>() {
                                    @Override
                                    public void onSuccess(Boolean ok) {
                                        if (isFinishing() || isDestroyed()) return;
                                        refreshCardListOnly();
                                    }

                                    @Override
                                    public void onError(int statusCode, String message) {
                                        if (isFinishing() || isDestroyed()) return;
                                        Toast.makeText(FlashcardListActivity.this,
                                                message, Toast.LENGTH_LONG).show();
                                    }
                                }))
                .setNegativeButton("Hủy", null)
                .show();
    }
}
