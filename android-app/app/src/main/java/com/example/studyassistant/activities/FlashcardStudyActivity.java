package com.example.studyassistant.activities;

import android.os.Bundle;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.example.studyassistant.R;
import com.example.studyassistant.models.Flashcard;
import com.example.studyassistant.network.ApiCallback;
import com.example.studyassistant.repositories.FlashcardRepository;
import com.example.studyassistant.utils.SessionManager;

import java.util.ArrayList;
import java.util.List;

/**
 * Màn hình Học Flashcard tương tác lật mặt trước/sau và cập nhật lịch ôn tập Spaced Repetition (Màn hình 17).
 */
public class FlashcardStudyActivity extends AppCompatActivity {

    public static final String EXTRA_SUBJECT_ID = "extra_subject_id";
    public static final String EXTRA_DUE_ONLY = "extra_due_only";

    private TextView tvStudyProgress;
    private TextView tvStudyBadge;
    private LinearLayout cardStudyContainer;
    private TextView tvCardSideLabel;
    private TextView tvCardFaceText;
    private TextView tvCardTapHint;
    private Button btnCardFlip;
    private Button btnCardNotRemembered;
    private Button btnCardRemembered;

    private SessionManager sessionManager;
    private FlashcardRepository flashcardRepository;

    private final List<Flashcard> studyDeck = new ArrayList<>();
    private int currentIndex = 0;
    private boolean showingBack = false;
    private int rememberedCount = 0;
    private int notRememberedCount = 0;
    private boolean isReviewUpdating = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_flashcard_study);

        sessionManager = new SessionManager(this);
        flashcardRepository = new FlashcardRepository(this);

        ImageButton btnBack = findViewById(R.id.btnBackCardStudy);
        tvStudyProgress = findViewById(R.id.tvStudyProgress);
        tvStudyBadge = findViewById(R.id.tvStudyBadge);
        cardStudyContainer = findViewById(R.id.cardStudyContainer);
        tvCardSideLabel = findViewById(R.id.tvCardSideLabel);
        tvCardFaceText = findViewById(R.id.tvCardFaceText);
        tvCardTapHint = findViewById(R.id.tvCardTapHint);
        btnCardFlip = findViewById(R.id.btnCardFlip);
        btnCardNotRemembered = findViewById(R.id.btnCardNotRemembered);
        btnCardRemembered = findViewById(R.id.btnCardRemembered);

        btnBack.setOnClickListener(v -> finish());
        cardStudyContainer.setOnClickListener(v -> flipCardAnimated());
        btnCardFlip.setOnClickListener(v -> flipCardAnimated());
        btnCardNotRemembered.setOnClickListener(v -> submitCardReview(false));
        btnCardRemembered.setOnClickListener(v -> submitCardReview(true));

        long subjExtra = getIntent() != null ? getIntent().getLongExtra(EXTRA_SUBJECT_ID, -1L) : -1L;
        Long filterSubjId = subjExtra > 0 ? subjExtra : null;
        boolean dueOnly = getIntent() != null && getIntent().getBooleanExtra(EXTRA_DUE_ONLY, true);

        String userId = sessionManager.getUserId();
        List<Flashcard> loaded = dueOnly
                ? flashcardRepository.getDueFlashcardsForUser(userId, filterSubjId)
                : flashcardRepository.getFlashcardsForUser(userId, filterSubjId);
        studyDeck.addAll(loaded);

        if (studyDeck.isEmpty()) {
            Toast.makeText(this, "Không có thẻ Flashcard nào trong bộ học.", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        renderCurrentCard();
    }

    private void renderCurrentCard() {
        Flashcard card = studyDeck.get(currentIndex);
        showingBack = false;

        tvStudyProgress.setText("Thẻ " + (currentIndex + 1) + " / " + studyDeck.size());
        String status = card.getReviewStatus() != null ? card.getReviewStatus() : Flashcard.STATUS_NEW;
        String diff = card.getDifficulty() != null ? card.getDifficulty() : "MEDIUM";
        tvStudyBadge.setText(status + " • " + diff);

        cardStudyContainer.setRotationY(0f);
        applySideContent(card);
    }

    private void applySideContent(Flashcard card) {
        if (showingBack) {
            tvCardSideLabel.setText("MẶT SAU • ĐÁP ÁN / GIẢI THÍCH");
            tvCardFaceText.setText(card.getBackContent());
            tvCardTapHint.setText("Chạm để lật về mặt trước");
            btnCardFlip.setText("Xem lại mặt trước");
        } else {
            tvCardSideLabel.setText("MẶT TRƯỚC • CÂU HỎI");
            tvCardFaceText.setText(card.getFrontContent());
            tvCardTapHint.setText("Chạm vào thẻ để lật xem đáp án");
            btnCardFlip.setText("Lật thẻ xem đáp án");
        }
    }

    private void flipCardAnimated() {
        if (studyDeck.isEmpty()) return;
        Flashcard card = studyDeck.get(currentIndex);
        cardStudyContainer.animate()
                .rotationY(90f)
                .setDuration(130)
                .withEndAction(() -> {
                    showingBack = !showingBack;
                    applySideContent(card);
                    cardStudyContainer.setRotationY(-90f);
                    cardStudyContainer.animate()
                            .rotationY(0f)
                            .setDuration(130)
                            .start();
                })
                .start();
    }

    private void submitCardReview(boolean remembered) {
        if (isReviewUpdating || studyDeck.isEmpty()) return;
        isReviewUpdating = true;
        btnCardNotRemembered.setEnabled(false);
        btnCardRemembered.setEnabled(false);

        Flashcard card = studyDeck.get(currentIndex);
        String reviewResult = remembered ? "REMEMBERED" : "NOT_REMEMBERED";

        flashcardRepository.updateOrReviewFlashcardSynced(
                card,
                sessionManager.getUserId(),
                sessionManager.isRemoteSession(),
                null,
                null,
                null,
                reviewResult,
                new ApiCallback<Flashcard>() {
                    @Override
                    public void onSuccess(Flashcard updated) {
                        if (isFinishing() || isDestroyed()) return;
                        isReviewUpdating = false;
                        btnCardNotRemembered.setEnabled(true);
                        btnCardRemembered.setEnabled(true);

                        if (remembered) {
                            rememberedCount++;
                        } else {
                            notRememberedCount++;
                            // Đưa lại thẻ chưa nhớ vào cuối phiên để ôn tập ngay hoặc nhắc lại
                            studyDeck.add(updated != null ? updated : card);
                        }

                        if (currentIndex < studyDeck.size() - 1) {
                            currentIndex++;
                            renderCurrentCard();
                        } else {
                            showCompletionDialog();
                        }
                    }

                    @Override
                    public void onError(int statusCode, String message) {
                        if (isFinishing() || isDestroyed()) return;
                        isReviewUpdating = false;
                        btnCardNotRemembered.setEnabled(true);
                        btnCardRemembered.setEnabled(true);
                        Toast.makeText(FlashcardStudyActivity.this,
                                message, Toast.LENGTH_LONG).show();
                    }
                }
        );
    }

    private void showCompletionDialog() {
        new AlertDialog.Builder(this)
                .setTitle("Hoàn thành phiên học Flashcard!")
                .setMessage("Tổng kết phiên học:\n"
                        + "• Đã nhớ: " + rememberedCount + " lượt\n"
                        + "• Chưa nhớ (cần ôn lại): " + notRememberedCount + " lượt\n\n"
                        + "Lịch ôn tập Spaced Repetition đã được cập nhật.")
                .setCancelable(false)
                .setPositiveButton("Hoàn tất", (d, w) -> finish())
                .show();
    }
}
