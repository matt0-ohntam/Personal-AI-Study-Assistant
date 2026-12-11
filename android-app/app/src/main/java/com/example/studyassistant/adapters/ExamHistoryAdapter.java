package com.example.studyassistant.adapters;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.example.studyassistant.R;
import com.example.studyassistant.models.Exam;
import com.example.studyassistant.utils.DateTimeUtils;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Adapter hiển thị lịch sử đề thi trên ListView (BaseAdapter).
 */
public class ExamHistoryAdapter extends BaseAdapter {

    private final Context context;
    private final List<Exam> exams;
    private final Map<Long, String> subjectNameById;

    public ExamHistoryAdapter(Context context, List<Exam> exams, Map<Long, String> subjectNameById) {
        this.context = context;
        this.exams = exams;
        this.subjectNameById = subjectNameById;
    }

    @Override
    public int getCount() {
        return exams != null ? exams.size() : 0;
    }

    @Override
    public Exam getItem(int position) {
        return exams.get(position);
    }

    @Override
    public long getItemId(int position) {
        return exams.get(position).getId();
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        ViewHolder holder;
        if (convertView == null) {
            convertView = LayoutInflater.from(context)
                    .inflate(R.layout.item_exam_history, parent, false);
            holder = new ViewHolder();
            holder.tvStatus = convertView.findViewById(R.id.tvItemExamStatus);
            holder.tvScore = convertView.findViewById(R.id.tvItemExamScore);
            holder.tvTitle = convertView.findViewById(R.id.tvItemExamTitle);
            holder.tvMeta = convertView.findViewById(R.id.tvItemExamMeta);
            convertView.setTag(holder);
        } else {
            holder = (ViewHolder) convertView.getTag();
        }

        Exam exam = getItem(position);
        boolean submitted = "SUBMITTED".equalsIgnoreCase(exam.getStatus());

        if (submitted) {
            holder.tvStatus.setText("Đã chấm điểm");
            holder.tvStatus.setBackgroundResource(R.drawable.bg_badge_success);
            holder.tvStatus.setTextColor(ContextCompat.getColor(context, R.color.status_success));
            double sc = exam.getScore() != null ? exam.getScore() : 0.0;
            holder.tvScore.setText(String.format(Locale.US, "%.1f / 10", sc));
        } else {
            holder.tvStatus.setText("Chưa nộp • Làm bài");
            holder.tvStatus.setBackgroundResource(R.drawable.bg_badge_warning);
            holder.tvStatus.setTextColor(ContextCompat.getColor(context, R.color.status_warning));
            holder.tvScore.setText("--");
        }

        holder.tvTitle.setText(exam.getTitle());
        String subjName = subjectNameById != null ? subjectNameById.get(exam.getSubjectId()) : null;
        String dateText = DateTimeUtils.toDisplay(
                submitted && exam.getSubmittedAt() != null ? exam.getSubmittedAt() : exam.getCreatedAt());
        holder.tvMeta.setText((subjName != null ? subjName : "Môn học")
                + " • " + exam.getTotalQuestions() + " câu • "
                + exam.getDuration() + " phút • " + dateText);

        return convertView;
    }

    private static class ViewHolder {
        TextView tvStatus;
        TextView tvScore;
        TextView tvTitle;
        TextView tvMeta;
    }
}
