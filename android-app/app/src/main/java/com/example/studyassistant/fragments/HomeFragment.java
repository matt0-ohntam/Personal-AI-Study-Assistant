package com.example.studyassistant.fragments;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.example.studyassistant.R;
import com.example.studyassistant.activities.DocumentUploadActivity;
import com.example.studyassistant.activities.LearningProgressActivity;
import com.example.studyassistant.activities.SubjectListActivity;
import com.example.studyassistant.interfaces.NavigationHost;
import com.example.studyassistant.network.ApiCallback;
import com.example.studyassistant.repositories.LearningStatsRepository;
import com.example.studyassistant.utils.SessionManager;

import java.util.Locale;

/**
 * Main Dashboard Fragment (Màn hình 4 - Module 8).
 * Hiển thị toàn bộ 8 chỉ số thống kê học tập thực tế từ SQLite & /api/progress/overview (không tạo số liệu giả).
 */
public class HomeFragment extends Fragment {

    private NavigationHost navigationHost;
    private TextView tvDashboardGreeting;
    private TextView tvDashboardSessionInfo;
    private TextView tvStatSubjectsCount;
    private TextView tvStatDocumentsCount;
    private TextView tvStatExamsCount;
    private TextView tvStatAvgScore;
    private TextView tvStatAccuracyRate;
    private TextView tvStatQuestionsAsked;
    private TextView tvStatFlashcardsStudied;
    private TextView tvStatWeakTopicsCount;
    private LinearLayout layoutDashboardWeakTopics;
    private TextView tvDashboardWeakTopicsList;
    private LinearLayout layoutDashboardEmptyState;

    @Override
    public void onAttach(@NonNull Context context) {
        super.onAttach(context);
        if (context instanceof NavigationHost) {
            navigationHost = (NavigationHost) context;
        }
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_home, container, false);
        bindViews(view);
        setupQuickActions(view);
        refreshRealOverview();
        return view;
    }

    @Override
    public void onResume() {
        super.onResume();
        refreshRealOverview();
    }

    @Override
    public void onDetach() {
        navigationHost = null;
        super.onDetach();
    }

    private void bindViews(View view) {
        tvDashboardGreeting = view.findViewById(R.id.tvDashboardGreeting);
        tvDashboardSessionInfo = view.findViewById(R.id.tvDashboardSessionInfo);
        tvStatSubjectsCount = view.findViewById(R.id.tvStatSubjectsCount);
        tvStatDocumentsCount = view.findViewById(R.id.tvStatDocumentsCount);
        tvStatExamsCount = view.findViewById(R.id.tvStatExamsCount);
        tvStatAvgScore = view.findViewById(R.id.tvStatAvgScore);
        tvStatAccuracyRate = view.findViewById(R.id.tvStatAccuracyRate);
        tvStatQuestionsAsked = view.findViewById(R.id.tvStatQuestionsAsked);
        tvStatFlashcardsStudied = view.findViewById(R.id.tvStatFlashcardsStudied);
        tvStatWeakTopicsCount = view.findViewById(R.id.tvStatWeakTopicsCount);
        layoutDashboardWeakTopics = view.findViewById(R.id.layoutDashboardWeakTopics);
        tvDashboardWeakTopicsList = view.findViewById(R.id.tvDashboardWeakTopicsList);
        layoutDashboardEmptyState = view.findViewById(R.id.layoutDashboardEmptyState);
    }

    private void setupQuickActions(View view) {
        Button btnOpenFullProgress = view.findViewById(R.id.btnOpenFullProgress);
        Button btnEmptyGoToDocuments = view.findViewById(R.id.btnEmptyGoToDocuments);
        Button btnActionSubjects = view.findViewById(R.id.btnActionSubjects);
        Button btnActionDocuments = view.findViewById(R.id.btnActionDocuments);
        Button btnActionChat = view.findViewById(R.id.btnActionChat);
        Button btnActionStudyHub = view.findViewById(R.id.btnActionStudyHub);

        btnOpenFullProgress.setOnClickListener(v -> {
            Context ctx = getContext();
            if (ctx != null) {
                startActivity(new Intent(ctx, LearningProgressActivity.class));
            }
        });

        btnEmptyGoToDocuments.setOnClickListener(v -> {
            Context ctx = getContext();
            if (ctx != null) {
                startActivity(new Intent(ctx, SubjectListActivity.class));
            }
        });

        btnActionSubjects.setOnClickListener(v -> {
            Context ctx = getContext();
            if (ctx != null) {
                startActivity(new Intent(ctx, SubjectListActivity.class));
            }
        });

        btnActionDocuments.setOnClickListener(v -> {
            Context ctx = getContext();
            if (ctx != null) {
                startActivity(new Intent(ctx, DocumentUploadActivity.class));
            }
        });

        btnActionChat.setOnClickListener(v -> {
            if (navigationHost != null) {
                navigationHost.navigateToTab(R.id.nav_chat);
            }
        });

        btnActionStudyHub.setOnClickListener(v -> {
            if (navigationHost != null) {
                navigationHost.navigateToTab(R.id.nav_study);
            }
        });
    }

    private void refreshRealOverview() {
        Context context = getContext();
        if (context == null) {
            return;
        }
        SessionManager sessionManager = new SessionManager(context);
        LearningStatsRepository statsRepository = new LearningStatsRepository(context);

        tvDashboardGreeting.setText(
                getString(R.string.dashboard_greeting_prefix) + sessionManager.getUserFullName());

        String modeText = sessionManager.isRemoteSession()
                ? "Trực tuyến • " + sessionManager.getBackendUrl()
                : "Chế độ cục bộ • Backend: " + sessionManager.getBackendUrl();
        tvDashboardSessionInfo.setText(modeText);

        // Hiển thị số liệu thực từ SQLite ngay lập tức
        renderStats(statsRepository.loadRealOverview(sessionManager.getUserId()));

        // Làm mới từ /api/progress/overview nếu đang trực tuyến
        if (sessionManager.isRemoteSession()) {
            statsRepository.fetchOverviewSynced(
                    sessionManager.getUserId(),
                    true,
                    new ApiCallback<LearningStatsRepository.OverviewStats>() {
                        @Override
                        public void onSuccess(LearningStatsRepository.OverviewStats stats) {
                            if (!isAdded()) return;
                            renderStats(stats);
                        }

                        @Override
                        public void onError(int statusCode, String message) {
                            // Giữ số liệu SQLite cục bộ
                        }
                    }
            );
        }
    }

    private void renderStats(LearningStatsRepository.OverviewStats stats) {
        tvStatSubjectsCount.setText(String.valueOf(stats.totalSubjects));
        tvStatDocumentsCount.setText(String.valueOf(stats.totalDocuments));
        tvStatExamsCount.setText(String.valueOf(stats.completedExams));

        if (stats.averageScore != null) {
            tvStatAvgScore.setText(String.format(Locale.US, "%.1f", stats.averageScore));
        } else {
            tvStatAvgScore.setText("--");
        }

        if (stats.accuracyRate != null) {
            tvStatAccuracyRate.setText(String.format(Locale.US, "%.0f%%", stats.accuracyRate));
        } else {
            tvStatAccuracyRate.setText("--");
        }

        tvStatQuestionsAsked.setText(String.valueOf(stats.questionsAsked));
        tvStatFlashcardsStudied.setText(stats.flashcardsStudied + " / " + stats.totalFlashcards);
        tvStatWeakTopicsCount.setText(String.valueOf(stats.weakTopics.size()));

        if (stats.weakTopics.isEmpty()) {
            layoutDashboardWeakTopics.setVisibility(View.GONE);
        } else {
            layoutDashboardWeakTopics.setVisibility(View.VISIBLE);
            StringBuilder sb = new StringBuilder();
            for (LearningStatsRepository.WeakTopicStat w : stats.weakTopics) {
                sb.append("• ").append(w.topic)
                        .append(" (sai ").append(w.wrongCount).append(" câu)\n");
            }
            tvDashboardWeakTopicsList.setText(sb.toString().trim());
        }

        if (stats.totalSubjects == 0 && stats.totalDocuments == 0) {
            layoutDashboardEmptyState.setVisibility(View.VISIBLE);
        } else {
            layoutDashboardEmptyState.setVisibility(View.GONE);
        }
    }
}
