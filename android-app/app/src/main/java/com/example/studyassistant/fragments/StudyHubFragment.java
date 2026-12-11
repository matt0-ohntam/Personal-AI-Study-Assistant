package com.example.studyassistant.fragments;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.example.studyassistant.R;
import com.example.studyassistant.activities.ExamConfigActivity;
import com.example.studyassistant.activities.FlashcardListActivity;
import com.example.studyassistant.activities.LearningProgressActivity;
import com.example.studyassistant.activities.SummaryActivity;

/**
 * Fragment Trung tâm Ôn tập (Tóm tắt, Đề thi, Flashcard).
 */
public class StudyHubFragment extends Fragment {

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_study_hub, container, false);
        Button btnOpenSummaryModule = view.findViewById(R.id.btnOpenSummaryModule);
        Button btnOpenExamModule = view.findViewById(R.id.btnOpenExamModule);
        Button btnOpenFlashcardModule = view.findViewById(R.id.btnOpenFlashcardModule);
        Button btnOpenProgressModule = view.findViewById(R.id.btnOpenProgressModule);

        btnOpenSummaryModule.setOnClickListener(v -> {
            Context ctx = getContext();
            if (ctx != null) {
                startActivity(new Intent(ctx, SummaryActivity.class));
            }
        });

        btnOpenExamModule.setOnClickListener(v -> {
            Context ctx = getContext();
            if (ctx != null) {
                startActivity(new Intent(ctx, ExamConfigActivity.class));
            }
        });

        btnOpenFlashcardModule.setOnClickListener(v -> {
            Context ctx = getContext();
            if (ctx != null) {
                startActivity(new Intent(ctx, FlashcardListActivity.class));
            }
        });

        btnOpenProgressModule.setOnClickListener(v -> {
            Context ctx = getContext();
            if (ctx != null) {
                startActivity(new Intent(ctx, LearningProgressActivity.class));
            }
        });

        return view;
    }
}
