package com.example.studyassistant.adapters;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.TextView;

import com.example.studyassistant.R;
import com.example.studyassistant.models.SummaryItem;
import com.example.studyassistant.utils.DateTimeUtils;

import java.util.List;
import java.util.Map;

/**
 * Adapter hiển thị danh sách Bản tóm tắt tài liệu AI trên ListView kế thừa BaseAdapter.
 */
public class SummaryAdapter extends BaseAdapter {

    public interface OnSummaryActionListener {
        void onDeleteSummary(SummaryItem item);
    }

    private final Context context;
    private final List<SummaryItem> items;
    private final Map<Long, String> docNameById;
    private final OnSummaryActionListener actionListener;

    public SummaryAdapter(Context context,
                          List<SummaryItem> items,
                          Map<Long, String> docNameById,
                          OnSummaryActionListener actionListener) {
        this.context = context;
        this.items = items;
        this.docNameById = docNameById;
        this.actionListener = actionListener;
    }

    @Override
    public int getCount() {
        return items != null ? items.size() : 0;
    }

    @Override
    public SummaryItem getItem(int position) {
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
                    .inflate(R.layout.item_summary, parent, false);
            holder = new ViewHolder();
            holder.tvType = convertView.findViewById(R.id.tvItemSummaryType);
            holder.tvTitle = convertView.findViewById(R.id.tvItemSummaryTitle);
            holder.tvMeta = convertView.findViewById(R.id.tvItemSummaryMeta);
            holder.tvPreview = convertView.findViewById(R.id.tvItemSummaryPreview);
            holder.btnDelete = convertView.findViewById(R.id.btnItemSummaryDelete);
            convertView.setTag(holder);
        } else {
            holder = (ViewHolder) convertView.getTag();
        }

        SummaryItem item = getItem(position);
        holder.tvType.setText(formatModeLabel(item.getSummaryType()));
        holder.tvTitle.setText(item.getTitle());

        String docName = docNameById != null ? docNameById.get(item.getDocumentId()) : null;
        String scope = item.getScopeInfo() != null && !item.getScopeInfo().isEmpty()
                ? item.getScopeInfo() : "Toàn bộ tài liệu";
        String metaText = (docName != null ? docName : "Tài liệu #" + item.getDocumentId())
                + " • " + scope + " • " + DateTimeUtils.toDisplay(item.getCreatedAt());
        holder.tvMeta.setText(metaText);
        holder.tvPreview.setText(item.getContent());

        holder.btnDelete.setOnClickListener(v -> {
            if (actionListener != null) {
                actionListener.onDeleteSummary(item);
            }
        });

        return convertView;
    }

    public static String formatModeLabel(String mode) {
        if ("SHORT".equals(mode)) return "Tóm tắt ngắn";
        if ("DETAILED".equals(mode)) return "Tóm tắt chi tiết";
        if ("OUTLINE".equals(mode)) return "Đề cương";
        if ("CONCEPTS".equals(mode)) return "Khái niệm";
        if ("STUDY_NOTES".equals(mode)) return "Ghi chú ôn thi";
        return "Gạch đầu dòng";
    }

    private static class ViewHolder {
        TextView tvType;
        TextView tvTitle;
        TextView tvMeta;
        TextView tvPreview;
        Button btnDelete;
    }
}
