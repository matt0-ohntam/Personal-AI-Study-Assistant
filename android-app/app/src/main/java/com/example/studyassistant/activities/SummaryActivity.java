package com.example.studyassistant.activities;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.example.studyassistant.R;
import com.example.studyassistant.adapters.SummaryAdapter;
import com.example.studyassistant.models.DocumentItem;
import com.example.studyassistant.models.SummaryItem;
import com.example.studyassistant.network.ApiCallback;
import com.example.studyassistant.network.dto.RagDtos;
import com.example.studyassistant.repositories.DocumentRepository;
import com.example.studyassistant.repositories.SummaryRepository;
import com.example.studyassistant.utils.DateTimeUtils;
import com.example.studyassistant.utils.SessionManager;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Màn hình Tóm tắt Tài liệu AI (Màn hình 12 - Module 5).
 * Hỗ trợ 6 chế độ tóm tắt, phạm vi chương/chủ đề/trang, lưu trữ offline SQLite và hiển thị nguồn tham chiếu.
 */
public class SummaryActivity extends AppCompatActivity {

    public static final String EXTRA_DOCUMENT_ID = "extra_document_id";

    private static final String[] SUMMARY_MODE_CODES = {
            "BULLET", "SHORT", "DETAILED", "OUTLINE", "CONCEPTS", "STUDY_NOTES"
    };
    private static final String[] SUMMARY_MODE_LABELS = {
            "Gạch đầu dòng (Ý chính)",
            "Tóm tắt ngắn gọn",
            "Tóm tắt chi tiết",
            "Cấu trúc đề cương",
            "Danh sách khái niệm quan trọng",
            "Ghi chú ôn thi (Study Notes)"
    };

    private Spinner spSummaryDocument;
    private Spinner spSummaryMode;
    private EditText edtSummaryTopic;
    private EditText edtSummaryStartPage;
    private EditText edtSummaryEndPage;
    private LinearLayout layoutSummaryLoading;
    private Button btnGenerateSummary;
    private TextView tvSavedSummariesHeader;
    private ListView lvSummaries;
    private LinearLayout layoutSummariesEmpty;

    private SessionManager sessionManager;
    private DocumentRepository documentRepository;
    private SummaryRepository summaryRepository;

    private long preselectedDocId = -1L;
    private final List<DocumentItem> completedDocs = new ArrayList<>();
    private final List<SummaryItem> summaryList = new ArrayList<>();
    private final Map<Long, String> docNameById = new HashMap<>();
    private SummaryAdapter summaryAdapter;
    private final Gson gson = new Gson();
    private boolean isGenerating = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_summary);

        if (getIntent() != null) {
            preselectedDocId = getIntent().getLongExtra(EXTRA_DOCUMENT_ID, -1L);
        }

        sessionManager = new SessionManager(this);
        documentRepository = new DocumentRepository(this);
        summaryRepository = new SummaryRepository(this);

        ImageButton btnBackSummary = findViewById(R.id.btnBackSummary);
        spSummaryDocument = findViewById(R.id.spSummaryDocument);
        spSummaryMode = findViewById(R.id.spSummaryMode);
        edtSummaryTopic = findViewById(R.id.edtSummaryTopic);
        edtSummaryStartPage = findViewById(R.id.edtSummaryStartPage);
        edtSummaryEndPage = findViewById(R.id.edtSummaryEndPage);
        layoutSummaryLoading = findViewById(R.id.layoutSummaryLoading);
        btnGenerateSummary = findViewById(R.id.btnGenerateSummary);
        tvSavedSummariesHeader = findViewById(R.id.tvSavedSummariesHeader);
        lvSummaries = findViewById(R.id.lvSummaries);
        layoutSummariesEmpty = findViewById(R.id.layoutSummariesEmpty);

        btnBackSummary.setOnClickListener(v -> finish());

        ArrayAdapter<String> modeAdapter = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_item, SUMMARY_MODE_LABELS);
        modeAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spSummaryMode.setAdapter(modeAdapter);

        summaryAdapter = new SummaryAdapter(
                this, summaryList, docNameById, this::confirmDeleteSummary);
        lvSummaries.setAdapter(summaryAdapter);

        lvSummaries.setOnItemClickListener((parent, view, position, id) ->
                showSummaryDetailDialog(summaryList.get(position)));

        btnGenerateSummary.setOnClickListener(v -> handleGenerateSummary());

        loadDocumentsAndSummaries();
        syncIfOnline();
    }

    private void syncIfOnline() {
        if (!sessionManager.isRemoteSession()) {
            return;
        }
        String userId = sessionManager.getUserId();
        Long filterId = preselectedDocId > 0 ? preselectedDocId : null;
        documentRepository.syncDocumentsFromBackend(userId, null, new ApiCallback<List<DocumentItem>>() {
            @Override
            public void onSuccess(List<DocumentItem> docs) {
                if (isFinishing() || isDestroyed()) return;
                summaryRepository.syncSummariesFromBackend(userId, filterId,
                        new ApiCallback<List<SummaryItem>>() {
                            @Override
                            public void onSuccess(List<SummaryItem> result) {
                                if (isFinishing() || isDestroyed()) return;
                                loadDocumentsAndSummaries();
                            }

                            @Override
                            public void onError(int statusCode, String message) {
                                // Giữ dữ liệu cục bộ
                            }
                        });
            }

            @Override
            public void onError(int statusCode, String message) {
                // Giữ dữ liệu cục bộ
            }
        });
    }

    private void loadDocumentsAndSummaries() {
        String userId = sessionManager.getUserId();

        docNameById.clear();
        for (DocumentItem d : documentRepository.getDocumentsForUser(userId, null)) {
            docNameById.put(d.getId(), d.getFileName());
        }

        completedDocs.clear();
        completedDocs.addAll(documentRepository.getCompletedDocumentsForUser(userId, null));

        List<String> docLabels = new ArrayList<>();
        int selectedIndex = 0;
        if (completedDocs.isEmpty()) {
            docLabels.add("Chưa có tài liệu COMPLETED để tóm tắt");
        } else {
            for (int i = 0; i < completedDocs.size(); i++) {
                DocumentItem d = completedDocs.get(i);
                docLabels.add(d.getFileName() + " (" + d.getTotalPages() + " trang)");
                if (preselectedDocId > 0 && d.getId() == preselectedDocId) {
                    selectedIndex = i;
                }
            }
        }
        ArrayAdapter<String> docAdapter = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_item, docLabels);
        docAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spSummaryDocument.setAdapter(docAdapter);
        spSummaryDocument.setSelection(selectedIndex);

        Long filterDocId = preselectedDocId > 0 ? preselectedDocId : null;
        summaryList.clear();
        summaryList.addAll(summaryRepository.getSummariesForUser(userId, filterDocId));
        summaryAdapter.notifyDataSetChanged();

        tvSavedSummariesHeader.setText("Bản tóm tắt đã lưu (" + summaryList.size() + ")");
        if (summaryList.isEmpty()) {
            lvSummaries.setVisibility(View.GONE);
            layoutSummariesEmpty.setVisibility(View.VISIBLE);
        } else {
            lvSummaries.setVisibility(View.VISIBLE);
            layoutSummariesEmpty.setVisibility(View.GONE);
        }
    }

    private void handleGenerateSummary() {
        if (isGenerating) return;

        if (!sessionManager.isRemoteSession()) {
            new AlertDialog.Builder(this)
                    .setTitle("Cần kết nối Backend AI")
                    .setMessage("Tính năng tạo bản tóm tắt AI mới yêu cầu đăng nhập tài khoản trực tuyến kết nối Backend ("
                            + sessionManager.getBackendUrl() + ").\n\n"
                            + "Bạn vẫn có thể nhấn vào danh sách bên dưới để xem lại các bản tóm tắt đã lưu offline.")
                    .setPositiveButton("Đóng", null)
                    .show();
            return;
        }

        if (completedDocs.isEmpty()) {
            Toast.makeText(this,
                    "Chưa có tài liệu hoàn tất xử lý (COMPLETED) để tóm tắt.",
                    Toast.LENGTH_LONG).show();
            return;
        }

        int docPos = spSummaryDocument.getSelectedItemPosition();
        if (docPos < 0 || docPos >= completedDocs.size()) {
            return;
        }
        DocumentItem selectedDoc = completedDocs.get(docPos);

        int modePos = spSummaryMode.getSelectedItemPosition();
        String modeCode = (modePos >= 0 && modePos < SUMMARY_MODE_CODES.length)
                ? SUMMARY_MODE_CODES[modePos] : "BULLET";

        String topic = edtSummaryTopic.getText().toString().trim();
        Integer startPage = parseOptionalInt(edtSummaryStartPage.getText().toString().trim());
        Integer endPage = parseOptionalInt(edtSummaryEndPage.getText().toString().trim());

        if (startPage != null && startPage < 1) {
            edtSummaryStartPage.setError("Trang bắt đầu phải >= 1");
            return;
        }
        if (endPage != null && endPage < 1) {
            edtSummaryEndPage.setError("Trang kết thúc phải >= 1");
            return;
        }
        if (startPage != null && endPage != null && startPage > endPage) {
            edtSummaryEndPage.setError("Trang kết thúc phải >= trang bắt đầu");
            return;
        }

        setGeneratingState(true);
        summaryRepository.generateSummarySynced(
                sessionManager.getUserId(),
                selectedDoc,
                modeCode,
                topic,
                startPage,
                endPage,
                new ApiCallback<SummaryItem>() {
                    @Override
                    public void onSuccess(SummaryItem created) {
                        if (isFinishing() || isDestroyed()) return;
                        setGeneratingState(false);
                        Toast.makeText(SummaryActivity.this,
                                "Đã tạo và lưu bản tóm tắt AI", Toast.LENGTH_SHORT).show();
                        loadDocumentsAndSummaries();
                        showSummaryDetailDialog(created);
                    }

                    @Override
                    public void onError(int statusCode, String message) {
                        if (isFinishing() || isDestroyed()) return;
                        setGeneratingState(false);
                        new AlertDialog.Builder(SummaryActivity.this)
                                .setTitle("Không thể tạo bản tóm tắt")
                                .setMessage(message)
                                .setPositiveButton("Đóng", null)
                                .show();
                    }
                }
        );
    }

    private Integer parseOptionalInt(String val) {
        if (val.isEmpty()) return null;
        try {
            return Integer.parseInt(val);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private void setGeneratingState(boolean loading) {
        isGenerating = loading;
        btnGenerateSummary.setEnabled(!loading);
        layoutSummaryLoading.setVisibility(loading ? View.VISIBLE : View.GONE);
    }

    private void showSummaryDetailDialog(SummaryItem item) {
        int pad = Math.round(18 * getResources().getDisplayMetrics().density);
        ScrollView scroll = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(pad, pad / 2, pad, pad / 2);

        TextView tvMeta = new TextView(this);
        String docName = docNameById.get(item.getDocumentId());
        String scope = item.getScopeInfo() != null && !item.getScopeInfo().isEmpty()
                ? item.getScopeInfo() : "Toàn bộ tài liệu";
        tvMeta.setText(SummaryAdapter.formatModeLabel(item.getSummaryType())
                + " • " + (docName != null ? docName : "Tài liệu #" + item.getDocumentId())
                + "\nPhạm vi: " + scope
                + " • " + DateTimeUtils.toDisplay(item.getCreatedAt()));
        tvMeta.setTextSize(12f);
        tvMeta.setTextColor(getResources().getColor(R.color.text_secondary, getTheme()));
        body.addView(tvMeta);

        TextView tvContent = new TextView(this);
        tvContent.setText(item.getContent());
        tvContent.setTextSize(14f);
        tvContent.setTextColor(getResources().getColor(R.color.text_primary, getTheme()));
        tvContent.setLineSpacing(6f, 1f);
        tvContent.setPadding(0, pad / 2, 0, pad / 2);
        body.addView(tvContent);

        List<RagDtos.CitationDto> sources = parseCitations(item.getSourcesJson());
        if (sources != null && !sources.isEmpty()) {
            StringBuilder srcText = new StringBuilder("Nguồn tham chiếu trong tài liệu:\n");
            for (RagDtos.CitationDto cit : sources) {
                srcText.append("• ").append(cit.fileName)
                        .append(" (Trang ").append(cit.pageNumber).append(")\n");
            }
            TextView tvSources = new TextView(this);
            tvSources.setText(srcText.toString().trim());
            tvSources.setTextSize(12f);
            tvSources.setTextColor(getResources().getColor(R.color.primary_blue_dark, getTheme()));
            tvSources.setBackgroundResource(R.drawable.bg_badge_blue);
            int spPad = Math.round(10 * getResources().getDisplayMetrics().density);
            tvSources.setPadding(spPad, spPad, spPad, spPad);
            body.addView(tvSources);
        }

        scroll.addView(body);

        AlertDialog.Builder builder = new AlertDialog.Builder(this)
                .setTitle(item.getTitle())
                .setView(scroll)
                .setNegativeButton("Đóng", null);

        if (item.getDocumentId() > 0 && preselectedDocId <= 0) {
            builder.setPositiveButton("Mở tài liệu gốc", (d, w) -> {
                Intent intent = new Intent(this, DocumentDetailActivity.class);
                intent.putExtra(DocumentDetailActivity.EXTRA_DOCUMENT_ID, item.getDocumentId());
                startActivity(intent);
            });
        }
        builder.show();
    }

    private List<RagDtos.CitationDto> parseCitations(String rawJson) {
        if (rawJson == null || rawJson.trim().isEmpty() || "[]".equals(rawJson.trim())) {
            return null;
        }
        try {
            Type t = new TypeToken<List<RagDtos.CitationDto>>() {}.getType();
            return gson.fromJson(rawJson, t);
        } catch (Exception ignored) {
            return null;
        }
    }

    private void confirmDeleteSummary(SummaryItem item) {
        new AlertDialog.Builder(this)
                .setTitle("Xóa bản tóm tắt")
                .setMessage("Bạn có chắc chắn muốn xóa \"" + item.getTitle() + "\"?")
                .setPositiveButton("Xóa", (dialog, which) ->
                        summaryRepository.deleteSummarySynced(
                                item,
                                sessionManager.getUserId(),
                                sessionManager.isRemoteSession(),
                                new ApiCallback<Boolean>() {
                                    @Override
                                    public void onSuccess(Boolean ok) {
                                        if (isFinishing() || isDestroyed()) return;
                                        Toast.makeText(SummaryActivity.this,
                                                "Đã xóa bản tóm tắt", Toast.LENGTH_SHORT).show();
                                        loadDocumentsAndSummaries();
                                    }

                                    @Override
                                    public void onError(int statusCode, String message) {
                                        if (isFinishing() || isDestroyed()) return;
                                        Toast.makeText(SummaryActivity.this,
                                                message, Toast.LENGTH_LONG).show();
                                    }
                                }))
                .setNegativeButton("Hủy", null)
                .show();
    }
}
