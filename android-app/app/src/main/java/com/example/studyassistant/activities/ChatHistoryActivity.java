package com.example.studyassistant.activities;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.example.studyassistant.R;
import com.example.studyassistant.adapters.ConversationAdapter;
import com.example.studyassistant.models.Conversation;
import com.example.studyassistant.models.Subject;
import com.example.studyassistant.network.ApiCallback;
import com.example.studyassistant.repositories.ConversationRepository;
import com.example.studyassistant.repositories.SubjectRepository;
import com.example.studyassistant.utils.SessionManager;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Màn hình Lịch sử Hội thoại AI RAG (Module 4).
 * Cho phép xem lại, tiếp tục cuộc hội thoại cũ và xóa cuộc hội thoại đồng bộ Backend <-> SQLite.
 */
public class ChatHistoryActivity extends AppCompatActivity {

    public static final String EXTRA_SELECTED_CONVERSATION_ID = "extra_selected_conversation_id";

    private TextView tvChatHistoryCount;
    private ListView lvChatHistory;
    private LinearLayout layoutChatHistoryEmpty;

    private SessionManager sessionManager;
    private ConversationRepository conversationRepository;
    private SubjectRepository subjectRepository;

    private final List<Conversation> conversationList = new ArrayList<>();
    private final Map<Long, String> subjectNameMap = new HashMap<>();
    private ConversationAdapter adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_chat_history);

        sessionManager = new SessionManager(this);
        conversationRepository = new ConversationRepository(this);
        subjectRepository = new SubjectRepository(this);

        ImageButton btnBack = findViewById(R.id.btnBackChatHistory);
        tvChatHistoryCount = findViewById(R.id.tvChatHistoryCount);
        lvChatHistory = findViewById(R.id.lvChatHistory);
        layoutChatHistoryEmpty = findViewById(R.id.layoutChatHistoryEmpty);

        btnBack.setOnClickListener(v -> finish());

        adapter = new ConversationAdapter(
                this,
                conversationList,
                subjectNameMap,
                this::confirmDeleteConversation
        );
        lvChatHistory.setAdapter(adapter);

        lvChatHistory.setOnItemClickListener((parent, view, position, id) -> {
            Conversation selected = conversationList.get(position);
            Intent result = new Intent();
            result.putExtra(EXTRA_SELECTED_CONVERSATION_ID, selected.getId());
            setResult(RESULT_OK, result);
            finish();
        });

        loadFromSqlite();
        syncIfOnline();
    }

    private void syncIfOnline() {
        if (!sessionManager.isRemoteSession()) {
            return;
        }
        String userId = sessionManager.getUserId();
        subjectRepository.syncSubjectsFromBackend(userId, new ApiCallback<List<Subject>>() {
            @Override
            public void onSuccess(List<Subject> subjects) {
                if (isFinishing() || isDestroyed()) return;
                conversationRepository.syncConversationsFromBackend(
                        userId, new ApiCallback<List<Conversation>>() {
                            @Override
                            public void onSuccess(List<Conversation> result) {
                                if (isFinishing() || isDestroyed()) return;
                                loadFromSqlite();
                            }

                            @Override
                            public void onError(int statusCode, String message) {
                                // Giữ dữ liệu cục bộ khi không đồng bộ được
                            }
                        });
            }

            @Override
            public void onError(int statusCode, String message) {
                // Giữ dữ liệu cục bộ
            }
        });
    }

    private void loadFromSqlite() {
        String userId = sessionManager.getUserId();
        subjectNameMap.clear();
        for (Subject s : subjectRepository.getAllSubjectsForUser(userId)) {
            subjectNameMap.put(s.getId(), s.getName());
        }

        List<Conversation> loaded = conversationRepository.getConversationsForUser(userId);
        conversationList.clear();
        conversationList.addAll(loaded);
        adapter.notifyDataSetChanged();

        tvChatHistoryCount.setText("Tổng cộng: " + conversationList.size() + " cuộc hội thoại đã lưu");
        if (conversationList.isEmpty()) {
            lvChatHistory.setVisibility(View.GONE);
            layoutChatHistoryEmpty.setVisibility(View.VISIBLE);
        } else {
            lvChatHistory.setVisibility(View.VISIBLE);
            layoutChatHistoryEmpty.setVisibility(View.GONE);
        }
    }

    private void confirmDeleteConversation(Conversation conv) {
        new AlertDialog.Builder(this)
                .setTitle("Xóa cuộc hội thoại")
                .setMessage("Bạn muốn xóa cuộc hội thoại \"" + conv.getTitle() + "\"?")
                .setPositiveButton("Xóa", (dialog, which) ->
                        conversationRepository.deleteConversationSynced(
                                conv,
                                sessionManager.getUserId(),
                                sessionManager.isRemoteSession(),
                                new ApiCallback<Boolean>() {
                                    @Override
                                    public void onSuccess(Boolean ok) {
                                        if (isFinishing() || isDestroyed()) return;
                                        Toast.makeText(ChatHistoryActivity.this,
                                                "Đã xóa cuộc hội thoại", Toast.LENGTH_SHORT).show();
                                        loadFromSqlite();
                                    }

                                    @Override
                                    public void onError(int statusCode, String message) {
                                        if (isFinishing() || isDestroyed()) return;
                                        Toast.makeText(ChatHistoryActivity.this,
                                                message, Toast.LENGTH_LONG).show();
                                    }
                                }))
                .setNegativeButton("Hủy", null)
                .show();
    }
}
