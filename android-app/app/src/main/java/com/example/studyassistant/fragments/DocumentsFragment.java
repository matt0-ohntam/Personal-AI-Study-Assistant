package com.example.studyassistant.fragments;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.example.studyassistant.R;
import com.example.studyassistant.activities.DocumentDetailActivity;
import com.example.studyassistant.activities.DocumentUploadActivity;
import com.example.studyassistant.activities.SubjectListActivity;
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
 * Fragment Danh sách & Quản lý Tài liệu cá nhân (Màn hình 7 - Module 2 & 3).
 * Tự động đồng bộ Môn học và Tài liệu từ FastAPI Backend về SQLite khi trực tuyến.
 */
public class DocumentsFragment extends Fragment {

    private TextView tvDocumentsStorageStatus;
    private Spinner spnFilterDocumentsBySubject;
    private ListView lvDocuments;
    private LinearLayout layoutDocumentsEmpty;

    private final List<Subject> filterSubjects = new ArrayList<>();
    private ArrayAdapter<String> filterSpinnerAdapter;
    private final List<String> filterLabels = new ArrayList<>();

    private final List<DocumentItem> documents = new ArrayList<>();
    private DocumentAdapter documentAdapter;
    private Long selectedSubjectFilterId = null;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_documents, container, false);
        Context context = requireContext();

        tvDocumentsStorageStatus = view.findViewById(R.id.tvDocumentsStorageStatus);
        spnFilterDocumentsBySubject = view.findViewById(R.id.spnFilterDocumentsBySubject);
        lvDocuments = view.findViewById(R.id.lvDocuments);
        layoutDocumentsEmpty = view.findViewById(R.id.layoutDocumentsEmpty);

        Button btnOpenSubjectManager = view.findViewById(R.id.btnOpenSubjectManager);
        Button btnOpenDocumentUpload = view.findViewById(R.id.btnOpenDocumentUpload);
        Button btnEmptyAddDocument = view.findViewById(R.id.btnEmptyAddDocument);

        documentAdapter = new DocumentAdapter(context, documents);
        lvDocuments.setAdapter(documentAdapter);

        filterSpinnerAdapter = new ArrayAdapter<>(
                context, android.R.layout.simple_spinner_item, filterLabels);
        filterSpinnerAdapter.setDropDownViewResource(
                android.R.layout.simple_spinner_dropdown_item);
        spnFilterDocumentsBySubject.setAdapter(filterSpinnerAdapter);

        spnFilterDocumentsBySubject.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View itemView, int position, long id) {
                if (position <= 0 || position > filterSubjects.size()) {
                    selectedSubjectFilterId = null;
                } else {
                    selectedSubjectFilterId = filterSubjects.get(position - 1).getId();
                }
                reloadDocumentsList();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
                selectedSubjectFilterId = null;
                reloadDocumentsList();
            }
        });

        btnOpenSubjectManager.setOnClickListener(v ->
                startActivity(new Intent(requireContext(), SubjectListActivity.class)));

        View.OnClickListener uploadClickListener = v -> {
            Intent intent = new Intent(requireContext(), DocumentUploadActivity.class);
            if (selectedSubjectFilterId != null && selectedSubjectFilterId > 0) {
                intent.putExtra(DocumentUploadActivity.EXTRA_PRESELECTED_SUBJECT_ID,
                        selectedSubjectFilterId);
            }
            startActivity(intent);
        };
        btnOpenDocumentUpload.setOnClickListener(uploadClickListener);
        btnEmptyAddDocument.setOnClickListener(uploadClickListener);

        lvDocuments.setOnItemClickListener((parent, itemView, position, id) -> {
            DocumentItem clicked = documents.get(position);
            Intent intent = new Intent(requireContext(), DocumentDetailActivity.class);
            intent.putExtra(DocumentDetailActivity.EXTRA_DOCUMENT_ID, clicked.getId());
            startActivity(intent);
        });

        refreshAndSyncRemote();
        return view;
    }

    @Override
    public void onResume() {
        super.onResume();
        refreshAndSyncRemote();
    }

    private void refreshAndSyncRemote() {
        renderLocalSubjectsAndDocuments();

        Context context = getContext();
        if (context == null) return;
        SessionManager sessionManager = new SessionManager(context);
        if (!sessionManager.isRemoteSession()) {
            return;
        }
        String userId = sessionManager.getUserId();
        SubjectRepository subjectRepo = new SubjectRepository(context);
        DocumentRepository docRepo = new DocumentRepository(context);

        subjectRepo.syncSubjectsFromBackend(userId, new ApiCallback<List<Subject>>() {
            @Override
            public void onSuccess(List<Subject> result) {
                if (!isAdded()) return;
                docRepo.syncDocumentsFromBackend(userId, selectedSubjectFilterId,
                        new ApiCallback<List<DocumentItem>>() {
                            @Override
                            public void onSuccess(List<DocumentItem> docs) {
                                if (!isAdded()) return;
                                renderLocalSubjectsAndDocuments();
                            }

                            @Override
                            public void onError(int statusCode, String message) {
                                if (!isAdded()) return;
                                renderLocalSubjectsAndDocuments();
                            }
                        });
            }

            @Override
            public void onError(int statusCode, String message) {
                // Giữ nguyên danh sách từ SQLite cục bộ khi mất mạng
            }
        });
    }

    private void renderLocalSubjectsAndDocuments() {
        Context context = getContext();
        if (context == null) {
            return;
        }
        SessionManager sessionManager = new SessionManager(context);
        String userId = sessionManager.getUserId();

        SubjectRepository subjectRepository = new SubjectRepository(context);
        List<Subject> allSubjects = subjectRepository.getAllSubjectsForUser(userId);

        filterSubjects.clear();
        filterSubjects.addAll(allSubjects);

        filterLabels.clear();
        filterLabels.add("Tất cả môn học (" + allSubjects.size() + ")");
        int restorePosition = 0;
        for (int i = 0; i < allSubjects.size(); i++) {
            Subject s = allSubjects.get(i);
            filterLabels.add(s.getName() + " (" + s.getDocumentCount() + ")");
            if (selectedSubjectFilterId != null && s.getId() == selectedSubjectFilterId) {
                restorePosition = i + 1;
            }
        }
        if (restorePosition == 0) {
            selectedSubjectFilterId = null;
        }
        filterSpinnerAdapter.notifyDataSetChanged();
        spnFilterDocumentsBySubject.setSelection(restorePosition);

        reloadDocumentsList();
    }

    private void reloadDocumentsList() {
        Context context = getContext();
        if (context == null) {
            return;
        }
        SessionManager sessionManager = new SessionManager(context);
        String userId = sessionManager.getUserId();

        DocumentRepository documentRepository = new DocumentRepository(context);
        List<DocumentItem> loaded = documentRepository.getDocumentsForUser(
                userId, selectedSubjectFilterId);
        int totalAllDocs = documentRepository.countDocumentsForUser(userId);
        int completedCount = documentRepository.countCompletedDocumentsForUser(userId);

        documents.clear();
        documents.addAll(loaded);
        documentAdapter.notifyDataSetChanged();

        tvDocumentsStorageStatus.setText(filterSubjects.size() + " môn học • "
                + totalAllDocs + " tài liệu (" + completedCount + " sẵn sàng RAG)");

        if (documents.isEmpty()) {
            lvDocuments.setVisibility(View.GONE);
            layoutDocumentsEmpty.setVisibility(View.VISIBLE);
        } else {
            lvDocuments.setVisibility(View.VISIBLE);
            layoutDocumentsEmpty.setVisibility(View.GONE);
        }
    }
}
