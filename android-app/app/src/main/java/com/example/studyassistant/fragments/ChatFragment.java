package com.example.studyassistant.fragments;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;

import com.example.studyassistant.R;
import com.example.studyassistant.activities.ChatHistoryActivity;
import com.example.studyassistant.activities.DocumentDetailActivity;
import com.example.studyassistant.adapters.ChatMessageAdapter;
import com.example.studyassistant.interfaces.NavigationHost;
import com.example.studyassistant.models.ChatMessage;
import com.example.studyassistant.models.Conversation;
import com.example.studyassistant.models.DocumentItem;
import com.example.studyassistant.models.Subject;
import com.example.studyassistant.network.ApiCallback;
import com.example.studyassistant.network.dto.RagDtos;
import com.example.studyassistant.repositories.ConversationRepository;
import com.example.studyassistant.repositories.DocumentRepository;
import com.example.studyassistant.repositories.SubjectRepository;
import com.example.studyassistant.utils.SessionManager;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Fragment Hỏi đáp với Tài liệu – Core RAG (Màn hình 10 - Module 4).
 * Hỗ trợ chọn phạm vi môn học/nhiều tài liệu COMPLETED, tạo & tiếp tục hội thoại,
 * hiển thị câu trả lời thực tế từ Backend kèm nguồn trích dẫn (Citation) nhấp xem chi tiết.
 */
public class ChatFragment extends Fragment {

    private NavigationHost navigationHost;
    private TextView tvChatConversationTitle;
    private TextView tvChatActiveScope;
    private TextView tvChatStatusMessage;
    private ListView lvChatMessages;
    private LinearLayout layoutChatEmpty;
    private LinearLayout layoutChatLoading;
    private EditText edtChatQuestion;
    private Button btnSendQuestion;

    private SessionManager sessionManager;
    private SubjectRepository subjectRepository;
    private DocumentRepository documentRepository;
    private ConversationRepository conversationRepository;

    private Subject activeSubject;
    private final List<DocumentItem> selectedDocuments = new ArrayList<>();
    private Conversation activeConversation;
    private final List<ChatMessage> messages = new ArrayList<>();
    private ChatMessageAdapter messageAdapter;

    private final Gson gson = new Gson();
    private boolean isSending = false;

    private final ActivityResultLauncher<Intent> historyLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null) {
                    long convId = result.getData().getLongExtra(
                            ChatHistoryActivity.EXTRA_SELECTED_CONVERSATION_ID, -1L);
                    if (convId > 0) {
                        loadExistingConversation(convId);
                    }
                }
            });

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
        View view = inflater.inflate(R.layout.fragment_chat, container, false);

        Context ctx = requireContext();
        sessionManager = new SessionManager(ctx);
        subjectRepository = new SubjectRepository(ctx);
        documentRepository = new DocumentRepository(ctx);
        conversationRepository = new ConversationRepository(ctx);

        tvChatConversationTitle = view.findViewById(R.id.tvChatConversationTitle);
        tvChatActiveScope = view.findViewById(R.id.tvChatActiveScope);
        tvChatStatusMessage = view.findViewById(R.id.tvChatStatusMessage);
        lvChatMessages = view.findViewById(R.id.lvChatMessages);
        layoutChatEmpty = view.findViewById(R.id.layoutChatEmpty);
        layoutChatLoading = view.findViewById(R.id.layoutChatLoading);
        edtChatQuestion = view.findViewById(R.id.edtChatQuestion);
        btnSendQuestion = view.findViewById(R.id.btnSendQuestion);

        Button btnChatSelectDocs = view.findViewById(R.id.btnChatSelectDocs);
        Button btnChatPickScope = view.findViewById(R.id.btnChatPickScope);
        Button btnChatNew = view.findViewById(R.id.btnChatNew);
        Button btnChatHistory = view.findViewById(R.id.btnChatHistory);

        messageAdapter = new ChatMessageAdapter(ctx, messages, this::showCitationDetailDialog);
        lvChatMessages.setAdapter(messageAdapter);

        btnSendQuestion.setOnClickListener(v -> handleSendQuestion());
        btnChatPickScope.setOnClickListener(v -> showSubjectPickerDialog());
        btnChatNew.setOnClickListener(v -> startNewConversation());
        btnChatHistory.setOnClickListener(v ->
                historyLauncher.launch(new Intent(ctx, ChatHistoryActivity.class)));
        btnChatSelectDocs.setOnClickListener(v -> {
            if (navigationHost != null) {
                navigationHost.navigateToTab(R.id.nav_documents);
            }
        });

        ensureDefaultScopeAndRender();
        return view;
    }

    @Override
    public void onResume() {
        super.onResume();
        if (activeConversation != null) {
            Conversation refreshed = conversationRepository.getConversationById(
                    activeConversation.getId(), sessionManager.getUserId());
            if (refreshed == null) {
                startNewConversation();
            }
        }
        ensureDefaultScopeAndRender();
    }

    @Override
    public void onDetach() {
        navigationHost = null;
        super.onDetach();
    }

    private void ensureDefaultScopeAndRender() {
        Context ctx = getContext();
        if (ctx == null) return;

        String userId = sessionManager.getUserId();
        List<Subject> allSubjects = subjectRepository.getAllSubjectsForUser(userId);

        if (activeSubject != null) {
            Subject refreshed = subjectRepository.getSubjectById(activeSubject.getId(), userId);
            activeSubject = refreshed;
        }
        if (activeSubject == null) {
            for (Subject s : allSubjects) {
                if (!documentRepository.getCompletedDocumentsForUser(userId, s.getId()).isEmpty()) {
                    activeSubject = s;
                    break;
                }
            }
            if (activeSubject == null && !allSubjects.isEmpty()) {
                activeSubject = allSubjects.get(0);
            }
        }

        // Lọc lại các tài liệu đang chọn để loại bỏ tài liệu đã xóa
        if (activeSubject != null) {
            List<DocumentItem> validDocs = documentRepository.getCompletedDocumentsForUser(
                    userId, activeSubject.getId());
            Set<Long> validIds = new HashSet<>();
            for (DocumentItem d : validDocs) validIds.add(d.getId());
            List<DocumentItem> filtered = new ArrayList<>();
            for (DocumentItem sel : selectedDocuments) {
                if (validIds.contains(sel.getId())) {
                    filtered.add(sel);
                }
            }
            selectedDocuments.clear();
            selectedDocuments.addAll(filtered);
        } else {
            selectedDocuments.clear();
        }

        renderBannerAndMessages();
    }

    private void renderBannerAndMessages() {
        Context ctx = getContext();
        if (ctx == null) return;
        String userId = sessionManager.getUserId();

        if (activeConversation != null) {
            tvChatConversationTitle.setText(activeConversation.getTitle() != null
                    ? activeConversation.getTitle() : "Cuộc hội thoại AI RAG");
        } else {
            tvChatConversationTitle.setText("Hỏi đáp AI trên Tài liệu (RAG)");
        }

        int totalDocs = documentRepository.countDocumentsForUser(userId);
        int completedAll = documentRepository.countCompletedDocumentsForUser(userId);

        if (activeSubject == null) {
            tvChatActiveScope.setText("Phạm vi: Chưa có môn học • " + completedAll + " tài liệu sẵn sàng RAG");
        } else {
            int completedInSubj = documentRepository
                    .getCompletedDocumentsForUser(userId, activeSubject.getId()).size();
            String scopeDocsText = selectedDocuments.isEmpty()
                    ? "Tất cả tài liệu COMPLETED (" + completedInSubj + ")"
                    : selectedDocuments.size() + " tài liệu đã chọn";
            tvChatActiveScope.setText("Môn: " + activeSubject.getName() + " • " + scopeDocsText);
        }

        if (messages.isEmpty()) {
            lvChatMessages.setVisibility(View.GONE);
            layoutChatEmpty.setVisibility(View.VISIBLE);
            if (!sessionManager.isRemoteSession()) {
                tvChatStatusMessage.setText(
                        "Đang ở Chế độ Ngoại tuyến. Hãy đăng nhập tài khoản trực tuyến kết nối tới Backend ("
                                + sessionManager.getBackendUrl()
                                + ") để sử dụng Trợ lý AI RAG.");
            } else if (completedAll == 0) {
                tvChatStatusMessage.setText(
                        "Hiện có " + totalDocs + " tài liệu cục bộ nhưng chưa có tài liệu nào hoàn tất xử lý (COMPLETED). "
                                + "Hãy tải tài liệu lên Backend để tạo chỉ mục Vector RAG.");
            } else {
                tvChatStatusMessage.setText(
                        "Đã sẵn sàng hỏi đáp trên " + completedAll
                                + " tài liệu học tập. Nhập câu hỏi bên dưới hoặc bấm \"Lịch sử\" để tiếp tục hội thoại cũ.");
            }
        } else {
            layoutChatEmpty.setVisibility(View.GONE);
            lvChatMessages.setVisibility(View.VISIBLE);
            messageAdapter.notifyDataSetChanged();
            lvChatMessages.post(() -> {
                if (messages.size() > 0) {
                    lvChatMessages.setSelection(messages.size() - 1);
                }
            });
        }
    }

    private void startNewConversation() {
        activeConversation = null;
        messages.clear();
        renderBannerAndMessages();
    }

    private void loadExistingConversation(long localConvId) {
        String userId = sessionManager.getUserId();
        Conversation conv = conversationRepository.getConversationById(localConvId, userId);
        if (conv == null) {
            return;
        }
        activeConversation = conv;
        activeSubject = subjectRepository.getSubjectById(conv.getSubjectId(), userId);

        selectedDocuments.clear();
        if (conv.getDocumentIdsJson() != null && !conv.getDocumentIdsJson().isEmpty()) {
            try {
                Type t = new TypeToken<List<Long>>() {}.getType();
                List<Long> ids = gson.fromJson(conv.getDocumentIdsJson(), t);
                if (ids != null) {
                    for (Long docId : ids) {
                        DocumentItem d = documentRepository.getDocumentById(docId, userId);
                        if (d != null && DocumentItem.STATUS_COMPLETED.equals(d.getProcessingStatus())) {
                            selectedDocuments.add(d);
                        }
                    }
                }
            } catch (Exception ignored) {
            }
        }

        messages.clear();
        messages.addAll(conversationRepository.getMessagesForConversation(conv.getId()));
        renderBannerAndMessages();

        if (sessionManager.isRemoteSession() && conv.getRemoteId() != null && !conv.getRemoteId().isEmpty()) {
            conversationRepository.syncConversationMessagesFromBackend(
                    conv, userId, new ApiCallback<List<ChatMessage>>() {
                        @Override
                        public void onSuccess(List<ChatMessage> refreshed) {
                            if (!isAdded()) return;
                            messages.clear();
                            messages.addAll(refreshed);
                            renderBannerAndMessages();
                        }

                        @Override
                        public void onError(int statusCode, String message) {
                            // Giữ tin nhắn cục bộ nếu đang offline
                        }
                    });
        }
    }

    private void showSubjectPickerDialog() {
        Context ctx = getContext();
        if (ctx == null) return;

        String userId = sessionManager.getUserId();
        List<Subject> subjects = subjectRepository.getAllSubjectsForUser(userId);
        if (subjects.isEmpty()) {
            Toast.makeText(ctx, "Chưa có môn học nào. Hãy tạo môn học trước.", Toast.LENGTH_SHORT).show();
            return;
        }

        String[] labels = new String[subjects.size()];
        int checkedIdx = 0;
        for (int i = 0; i < subjects.size(); i++) {
            Subject s = subjects.get(i);
            int readyCount = documentRepository.getCompletedDocumentsForUser(userId, s.getId()).size();
            labels[i] = s.getName() + " (" + readyCount + " tài liệu sẵn sàng)";
            if (activeSubject != null && activeSubject.getId() == s.getId()) {
                checkedIdx = i;
            }
        }

        final int[] chosen = {checkedIdx};
        new AlertDialog.Builder(ctx)
                .setTitle("Chọn môn học để hỏi đáp")
                .setSingleChoiceItems(labels, checkedIdx, (d, which) -> chosen[0] = which)
                .setPositiveButton("Chọn tài liệu", (d, w) -> {
                    Subject nextSubj = subjects.get(chosen[0]);
                    if (activeSubject == null || activeSubject.getId() != nextSubj.getId()) {
                        activeSubject = nextSubj;
                        selectedDocuments.clear();
                        activeConversation = null;
                        messages.clear();
                    }
                    showDocumentMultiPickerDialog();
                })
                .setNegativeButton("Hủy", null)
                .show();
    }

    private void showDocumentMultiPickerDialog() {
        Context ctx = getContext();
        if (ctx == null || activeSubject == null) return;

        List<DocumentItem> readyDocs = documentRepository.getCompletedDocumentsForUser(
                sessionManager.getUserId(), activeSubject.getId());
        if (readyDocs.isEmpty()) {
            renderBannerAndMessages();
            Toast.makeText(ctx,
                    "Môn học \"" + activeSubject.getName() + "\" chưa có tài liệu COMPLETED.",
                    Toast.LENGTH_LONG).show();
            return;
        }

        String[] docLabels = new String[readyDocs.size()];
        boolean[] checked = new boolean[readyDocs.size()];
        Set<Long> currentSelIds = new HashSet<>();
        for (DocumentItem d : selectedDocuments) {
            currentSelIds.add(d.getId());
        }
        for (int i = 0; i < readyDocs.size(); i++) {
            DocumentItem d = readyDocs.get(i);
            docLabels[i] = d.getFileName() + " (" + d.getTotalPages() + " trang)";
            checked[i] = currentSelIds.contains(d.getId());
        }

        new AlertDialog.Builder(ctx)
                .setTitle("Chọn tài liệu (bỏ trống = tất cả)")
                .setMultiChoiceItems(docLabels, checked, (dialog, which, isChecked) ->
                        checked[which] = isChecked)
                .setPositiveButton("Áp dụng", (dialog, which) -> {
                    selectedDocuments.clear();
                    for (int i = 0; i < readyDocs.size(); i++) {
                        if (checked[i]) {
                            selectedDocuments.add(readyDocs.get(i));
                        }
                    }
                    renderBannerAndMessages();
                })
                .setNeutralButton("Chọn tất cả", (dialog, which) -> {
                    selectedDocuments.clear();
                    renderBannerAndMessages();
                })
                .setNegativeButton("Hủy", null)
                .show();
    }

    private void handleSendQuestion() {
        Context ctx = getContext();
        if (ctx == null || isSending) return;

        String question = edtChatQuestion.getText().toString().trim();
        if (TextUtils.isEmpty(question)) {
            edtChatQuestion.setError("Vui lòng nhập câu hỏi");
            edtChatQuestion.requestFocus();
            return;
        }
        if (question.length() < 2) {
            edtChatQuestion.setError("Câu hỏi quá ngắn");
            edtChatQuestion.requestFocus();
            return;
        }

        if (!sessionManager.isRemoteSession()) {
            new AlertDialog.Builder(ctx)
                    .setTitle("Cần kết nối Backend RAG")
                    .setMessage("Chức năng Hỏi đáp AI RAG yêu cầu đăng nhập tài khoản trực tuyến để truy xuất Vector Database trên Backend.\n\n"
                            + "Ứng dụng không tự sinh câu trả lời giả khi ngoại tuyến.")
                    .setPositiveButton("Đóng", null)
                    .show();
            return;
        }

        if (activeSubject == null) {
            Toast.makeText(ctx, "Vui lòng chọn môn học trước khi đặt câu hỏi.", Toast.LENGTH_SHORT).show();
            showSubjectPickerDialog();
            return;
        }

        String userId = sessionManager.getUserId();
        List<DocumentItem> readyInSubj = documentRepository.getCompletedDocumentsForUser(
                userId, activeSubject.getId());
        if (readyInSubj.isEmpty()) {
            renderBannerAndMessages();
            Toast.makeText(ctx,
                    "Môn \"" + activeSubject.getName() + "\" chưa có tài liệu COMPLETED để hỏi đáp.",
                    Toast.LENGTH_LONG).show();
            return;
        }

        setSendingState(true);
        edtChatQuestion.setText("");

        conversationRepository.sendChatQuestionSynced(
                userId,
                activeSubject,
                selectedDocuments,
                activeConversation,
                question,
                new ApiCallback<ConversationRepository.ChatTurnResult>() {
                    @Override
                    public void onSuccess(ConversationRepository.ChatTurnResult result) {
                        if (!isAdded()) return;
                        setSendingState(false);
                        activeConversation = result.conversation;
                        messages.clear();
                        messages.addAll(conversationRepository.getMessagesForConversation(
                                activeConversation.getId()));
                        renderBannerAndMessages();
                    }

                    @Override
                    public void onError(int statusCode, String message) {
                        if (!isAdded()) return;
                        setSendingState(false);
                        edtChatQuestion.setText(question);
                        edtChatQuestion.setSelection(question.length());
                        new AlertDialog.Builder(requireContext())
                                .setTitle("Không thể nhận câu trả lời RAG")
                                .setMessage(message)
                                .setPositiveButton("Đóng", null)
                                .show();
                    }
                }
        );
    }

    private void setSendingState(boolean sending) {
        isSending = sending;
        btnSendQuestion.setEnabled(!sending);
        layoutChatLoading.setVisibility(sending ? View.VISIBLE : View.GONE);
    }

    private void showCitationDetailDialog(RagDtos.CitationDto cit) {
        Context ctx = getContext();
        if (ctx == null || cit == null) return;

        AlertDialog.Builder builder = new AlertDialog.Builder(ctx)
                .setTitle(cit.fileName + " • Trang " + cit.pageNumber)
                .setMessage(cit.excerpt != null && !cit.excerpt.isEmpty()
                        ? cit.excerpt
                        : "Đoạn nội dung trích dẫn từ tài liệu nguồn.")
                .setNegativeButton("Đóng", null);

        Long localDocId = documentRepository.findLocalIdByRemoteId(
                sessionManager.getUserId(), String.valueOf(cit.documentId));
        if (localDocId != null) {
            builder.setPositiveButton("Mở tài liệu", (dialog, which) -> {
                Intent intent = new Intent(ctx, DocumentDetailActivity.class);
                intent.putExtra(DocumentDetailActivity.EXTRA_DOCUMENT_ID, localDocId);
                startActivity(intent);
            });
        }
        builder.show();
    }
}
