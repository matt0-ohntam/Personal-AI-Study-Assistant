package com.example.studyassistant.adapters;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.TextView;

import com.example.studyassistant.R;
import com.example.studyassistant.models.Conversation;
import com.example.studyassistant.utils.DateTimeUtils;

import java.util.List;
import java.util.Map;

/**
 * Adapter hiển thị danh sách Cuộc hội thoại đã lưu trên ListView (BaseAdapter).
 */
public class ConversationAdapter extends BaseAdapter {

    public interface OnConversationActionListener {
        void onDeleteConversation(Conversation conversation);
    }

    private final Context context;
    private final List<Conversation> items;
    private final Map<Long, String> subjectNameById;
    private final OnConversationActionListener actionListener;

    public ConversationAdapter(Context context,
                               List<Conversation> items,
                               Map<Long, String> subjectNameById,
                               OnConversationActionListener actionListener) {
        this.context = context;
        this.items = items;
        this.subjectNameById = subjectNameById;
        this.actionListener = actionListener;
    }

    @Override
    public int getCount() {
        return items != null ? items.size() : 0;
    }

    @Override
    public Conversation getItem(int position) {
        return items.get(position);
    }

    @Override
    public long getItemId(int position) {
        return items.get(position).getId();
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        ViewHolder holder;
        if (convertView == null) {
            convertView = LayoutInflater.from(context)
                    .inflate(R.layout.item_conversation, parent, false);
            holder = new ViewHolder();
            holder.tvSubject = convertView.findViewById(R.id.tvItemConvSubject);
            holder.tvTitle = convertView.findViewById(R.id.tvItemConvTitle);
            holder.tvMeta = convertView.findViewById(R.id.tvItemConvMeta);
            holder.btnDelete = convertView.findViewById(R.id.btnItemConvDelete);
            convertView.setTag(holder);
        } else {
            holder = (ViewHolder) convertView.getTag();
        }

        Conversation conv = getItem(position);
        String subjName = subjectNameById != null ? subjectNameById.get(conv.getSubjectId()) : null;
        holder.tvSubject.setText(subjName != null && !subjName.isEmpty()
                ? subjName : "Môn #" + conv.getSubjectId());
        holder.tvTitle.setText(conv.getTitle() != null ? conv.getTitle() : "Cuộc hội thoại AI");
        holder.tvMeta.setText("Cập nhật: " + DateTimeUtils.toDisplay(conv.getUpdatedAt()));
        holder.btnDelete.setOnClickListener(v -> {
            if (actionListener != null) {
                actionListener.onDeleteConversation(conv);
            }
        });

        return convertView;
    }

    private static class ViewHolder {
        TextView tvSubject;
        TextView tvTitle;
        TextView tvMeta;
        Button btnDelete;
    }
}
