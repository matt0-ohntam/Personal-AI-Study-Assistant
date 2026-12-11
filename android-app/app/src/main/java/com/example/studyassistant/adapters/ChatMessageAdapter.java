package com.example.studyassistant.adapters;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.example.studyassistant.R;
import com.example.studyassistant.models.ChatMessage;
import com.example.studyassistant.network.dto.RagDtos;
import com.example.studyassistant.utils.DateTimeUtils;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.util.List;

/**
 * Adapter hiển thị luồng tin nhắn Hỏi đáp AI RAG trên ListView kế thừa BaseAdapter (Chương 3).
 * Phân biệt rõ tin nhắn người học và câu trả lời AI kèm nguồn trích dẫn (Citation) tương tác được.
 */
public class ChatMessageAdapter extends BaseAdapter {

    public interface OnCitationClickListener {
        void onCitationClick(RagDtos.CitationDto citation);
    }

    private final Context context;
    private final List<ChatMessage> messages;
    private final OnCitationClickListener citationClickListener;
    private final Gson gson = new Gson();
    private final Type citationListType = new TypeToken<List<RagDtos.CitationDto>>() {}.getType();

    public ChatMessageAdapter(Context context, List<ChatMessage> messages,
                              OnCitationClickListener citationClickListener) {
        this.context = context;
        this.messages = messages;
        this.citationClickListener = citationClickListener;
    }

    @Override
    public int getCount() {
        return messages != null ? messages.size() : 0;
    }

    @Override
    public ChatMessage getItem(int position) {
        return messages.get(position);
    }

    @Override
    public long getItemId(int position) {
        return messages.get(position).getId();
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        ViewHolder holder;
        if (convertView == null) {
            convertView = LayoutInflater.from(context)
                    .inflate(R.layout.item_chat_message, parent, false);
            holder = new ViewHolder();
            holder.layoutUserRow = convertView.findViewById(R.id.layoutUserBubbleRow);
            holder.tvUserContent = convertView.findViewById(R.id.tvUserMsgContent);
            holder.tvUserTime = convertView.findViewById(R.id.tvUserMsgTime);
            holder.layoutAiRow = convertView.findViewById(R.id.layoutAiBubbleRow);
            holder.tvAiContent = convertView.findViewById(R.id.tvAiMsgContent);
            holder.tvAiTime = convertView.findViewById(R.id.tvAiMsgTime);
            holder.layoutCitationsSection = convertView.findViewById(R.id.layoutAiCitationsSection);
            holder.containerCitations = convertView.findViewById(R.id.containerAiCitations);
            convertView.setTag(holder);
        } else {
            holder = (ViewHolder) convertView.getTag();
        }

        ChatMessage msg = getItem(position);
        String formattedTime = DateTimeUtils.toDisplay(msg.getCreatedAt());

        if (ChatMessage.SENDER_USER.equalsIgnoreCase(msg.getSender())) {
            holder.layoutUserRow.setVisibility(View.VISIBLE);
            holder.layoutAiRow.setVisibility(View.GONE);
            holder.tvUserContent.setText(msg.getContent());
            holder.tvUserTime.setText(formattedTime);
        } else {
            holder.layoutUserRow.setVisibility(View.GONE);
            holder.layoutAiRow.setVisibility(View.VISIBLE);
            holder.tvAiContent.setText(msg.getContent());
            holder.tvAiTime.setText(formattedTime);

            holder.containerCitations.removeAllViews();
            List<RagDtos.CitationDto> citations = parseCitations(msg.getSourcesJson());
            if (citations != null && !citations.isEmpty()) {
                holder.layoutCitationsSection.setVisibility(View.VISIBLE);
                int padH = dpToPx(10);
                int padV = dpToPx(6);
                int marginTop = dpToPx(4);

                for (RagDtos.CitationDto cit : citations) {
                    TextView chip = new TextView(context);
                    chip.setText("📄 " + cit.fileName + " • Trang " + cit.pageNumber);
                    chip.setTextColor(ContextCompat.getColor(context, R.color.primary_blue_dark));
                    chip.setTextSize(12f);
                    chip.setBackgroundResource(R.drawable.bg_badge_blue);
                    chip.setPadding(padH, padV, padH, padV);

                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT);
                    lp.topMargin = marginTop;
                    chip.setLayoutParams(lp);
                    chip.setOnClickListener(v -> {
                        if (citationClickListener != null) {
                            citationClickListener.onCitationClick(cit);
                        }
                    });
                    holder.containerCitations.addView(chip);
                }
            } else {
                holder.layoutCitationsSection.setVisibility(View.GONE);
            }
        }

        return convertView;
    }

    private List<RagDtos.CitationDto> parseCitations(String rawJson) {
        if (rawJson == null || rawJson.trim().isEmpty() || "[]".equals(rawJson.trim())) {
            return null;
        }
        try {
            return gson.fromJson(rawJson, citationListType);
        } catch (Exception ignored) {
            return null;
        }
    }

    private int dpToPx(int dp) {
        return Math.round(dp * context.getResources().getDisplayMetrics().density);
    }

    private static class ViewHolder {
        LinearLayout layoutUserRow;
        TextView tvUserContent;
        TextView tvUserTime;
        LinearLayout layoutAiRow;
        TextView tvAiContent;
        TextView tvAiTime;
        LinearLayout layoutCitationsSection;
        LinearLayout containerCitations;
    }
}
