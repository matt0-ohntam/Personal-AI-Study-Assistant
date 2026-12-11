package com.example.studyassistant.adapters;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.example.studyassistant.R;
import com.example.studyassistant.models.DocumentItem;
import com.example.studyassistant.utils.DateTimeUtils;

import java.util.List;

/**
 * Adapter hiển thị danh sách Tài liệu cá nhân trên ListView kế thừa BaseAdapter (Chương 3 & 6).
 */
public class DocumentAdapter extends BaseAdapter {

    private final Context context;
    private final List<DocumentItem> documentList;

    public DocumentAdapter(Context context, List<DocumentItem> documentList) {
        this.context = context;
        this.documentList = documentList;
    }

    @Override
    public int getCount() {
        return documentList != null ? documentList.size() : 0;
    }

    @Override
    public DocumentItem getItem(int position) {
        return documentList.get(position);
    }

    @Override
    public long getItemId(int position) {
        return documentList.get(position).getId();
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        ViewHolder holder;
        if (convertView == null) {
            LayoutInflater inflater = LayoutInflater.from(context);
            convertView = inflater.inflate(R.layout.item_document, parent, false);
            holder = new ViewHolder();
            holder.tvTypeBadge = convertView.findViewById(R.id.tvItemDocTypeBadge);
            holder.tvStatusBadge = convertView.findViewById(R.id.tvItemDocStatusBadge);
            holder.tvFileName = convertView.findViewById(R.id.tvItemDocFileName);
            holder.tvMeta = convertView.findViewById(R.id.tvItemDocMeta);
            convertView.setTag(holder);
        } else {
            holder = (ViewHolder) convertView.getTag();
        }

        DocumentItem doc = getItem(position);
        holder.tvTypeBadge.setText(doc.getFileType() != null ? doc.getFileType() : "DOC");
        holder.tvFileName.setText(doc.getFileName());

        String subjectPart = (doc.getSubjectName() != null && !doc.getSubjectName().isEmpty())
                ? doc.getSubjectName() : "Môn #" + doc.getSubjectId();
        String datePart = DateTimeUtils.toDisplay(doc.getUploadedAt());
        holder.tvMeta.setText(subjectPart + " • " + doc.getFormattedSize() + " • " + datePart);

        String status = doc.getProcessingStatus() != null
                ? doc.getProcessingStatus() : DocumentItem.STATUS_PENDING;
        holder.tvStatusBadge.setText(status);

        if (DocumentItem.STATUS_COMPLETED.equals(status)) {
            holder.tvStatusBadge.setBackgroundResource(R.drawable.bg_badge_success);
            holder.tvStatusBadge.setTextColor(
                    ContextCompat.getColor(context, R.color.status_success));
        } else if (DocumentItem.STATUS_FAILED.equals(status)) {
            holder.tvStatusBadge.setBackgroundResource(R.drawable.bg_badge_error);
            holder.tvStatusBadge.setTextColor(
                    ContextCompat.getColor(context, R.color.status_error));
        } else {
            holder.tvStatusBadge.setBackgroundResource(R.drawable.bg_badge_warning);
            holder.tvStatusBadge.setTextColor(
                    ContextCompat.getColor(context, R.color.status_warning));
        }

        return convertView;
    }

    private static class ViewHolder {
        TextView tvTypeBadge;
        TextView tvStatusBadge;
        TextView tvFileName;
        TextView tvMeta;
    }
}

