package com.example.studyassistant.adapters;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.TextView;

import com.example.studyassistant.R;
import com.example.studyassistant.models.Subject;
import com.example.studyassistant.utils.DateTimeUtils;

import java.util.List;

/**
 * Adapter hiển thị danh sách Môn học trên ListView kế thừa BaseAdapter (Chương 3 & Chương 6).
 */
public class SubjectAdapter extends BaseAdapter {

    public interface SubjectActionListener {
        void onEditSubject(Subject subject);

        void onDeleteSubject(Subject subject);
    }

    private final Context context;
    private final List<Subject> subjectList;
    private final SubjectActionListener actionListener;

    public SubjectAdapter(Context context, List<Subject> subjectList,
                          SubjectActionListener actionListener) {
        this.context = context;
        this.subjectList = subjectList;
        this.actionListener = actionListener;
    }

    @Override
    public int getCount() {
        return subjectList != null ? subjectList.size() : 0;
    }

    @Override
    public Subject getItem(int position) {
        return subjectList.get(position);
    }

    @Override
    public long getItemId(int position) {
        return subjectList.get(position).getId();
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        ViewHolder holder;
        if (convertView == null) {
            LayoutInflater inflater = LayoutInflater.from(context);
            convertView = inflater.inflate(R.layout.item_subject, parent, false);
            holder = new ViewHolder();
            holder.tvName = convertView.findViewById(R.id.tvItemSubjectName);
            holder.tvDocBadge = convertView.findViewById(R.id.tvItemSubjectDocBadge);
            holder.tvDescription = convertView.findViewById(R.id.tvItemSubjectDescription);
            holder.tvUpdated = convertView.findViewById(R.id.tvItemSubjectUpdated);
            holder.btnEdit = convertView.findViewById(R.id.btnItemSubjectEdit);
            holder.btnDelete = convertView.findViewById(R.id.btnItemSubjectDelete);
            convertView.setTag(holder);
        } else {
            holder = (ViewHolder) convertView.getTag();
        }

        Subject subject = getItem(position);
        holder.tvName.setText(subject.getName());
        holder.tvDocBadge.setText(subject.getDocumentCount() + " tài liệu");

        String desc = subject.getDescription();
        if (desc == null || desc.trim().isEmpty()) {
            holder.tvDescription.setText("Chưa có mô tả chi tiết");
        } else {
            holder.tvDescription.setText(desc);
        }

        holder.tvUpdated.setText("Cập nhật: "
                + DateTimeUtils.toDisplay(subject.getUpdatedAt()));

        holder.btnEdit.setOnClickListener(v -> {
            if (actionListener != null) {
                actionListener.onEditSubject(subject);
            }
        });

        holder.btnDelete.setOnClickListener(v -> {
            if (actionListener != null) {
                actionListener.onDeleteSubject(subject);
            }
        });

        return convertView;
    }

    private static class ViewHolder {
        TextView tvName;
        TextView tvDocBadge;
        TextView tvDescription;
        TextView tvUpdated;
        TextView btnEdit;
        TextView btnDelete;
    }
}

