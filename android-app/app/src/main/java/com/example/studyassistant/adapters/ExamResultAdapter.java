package com.example.studyassistant.adapters;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.example.studyassistant.R;
import com.example.studyassistant.models.ExamQuestion;

import java.util.List;

/**
 * Adapter hiển thị chi tiết từng câu hỏi sau khi chấm bài thi trên ListView (BaseAdapter).
 */
public class ExamResultAdapter extends BaseAdapter {

    private final Context context;
    private final List<ExamQuestion> questions;

    public ExamResultAdapter(Context context, List<ExamQuestion> questions) {
        this.context = context;
        this.questions = questions;
    }

    @Override
    public int getCount() {
        return questions != null ? questions.size() : 0;
    }

    @Override
    public ExamQuestion getItem(int position) {
        return questions.get(position);
    }

    @Override
    public long getItemId(int position) {
        return questions.get(position).getId();
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        ViewHolder holder;
        if (convertView == null) {
            convertView = LayoutInflater.from(context)
                    .inflate(R.layout.item_exam_result_question, parent, false);
            holder = new ViewHolder();
            holder.tvIndex = convertView.findViewById(R.id.tvResQIndex);
            holder.tvStatus = convertView.findViewById(R.id.tvResQStatusBadge);
            holder.tvText = convertView.findViewById(R.id.tvResQText);
            holder.tvUserAns = convertView.findViewById(R.id.tvResUserAnswer);
            holder.tvCorrectAns = convertView.findViewById(R.id.tvResCorrectAnswer);
            holder.tvAiFeedback = convertView.findViewById(R.id.tvResAiFeedback);
            holder.tvExplanation = convertView.findViewById(R.id.tvResExplanation);
            holder.tvSource = convertView.findViewById(R.id.tvResSource);
            convertView.setTag(holder);
        } else {
            holder = (ViewHolder) convertView.getTag();
        }

        ExamQuestion q = getItem(position);
        holder.tvIndex.setText("Câu " + (position + 1) + " • " + q.getQuestionType());
        if (q.isCorrect()) {
            holder.tvStatus.setText("Đúng");
            holder.tvStatus.setBackgroundResource(R.drawable.bg_badge_success);
            holder.tvStatus.setTextColor(ContextCompat.getColor(context, R.color.status_success));
        } else {
            holder.tvStatus.setText("Sai");
            holder.tvStatus.setBackgroundResource(R.drawable.bg_badge_error);
            holder.tvStatus.setTextColor(ContextCompat.getColor(context, R.color.status_error));
        }

        holder.tvText.setText(q.getQuestionText());
        String uAns = (q.getUserAnswer() != null && !q.getUserAnswer().trim().isEmpty())
                ? q.getUserAnswer() : "(Chưa trả lời)";
        holder.tvUserAns.setText("Câu trả lời của bạn: " + uAns);
        holder.tvCorrectAns.setText("Đáp án chuẩn: "
                + (q.getCorrectAnswer() != null ? q.getCorrectAnswer() : "--"));

        if (q.getAiFeedback() != null && !q.getAiFeedback().trim().isEmpty()) {
            holder.tvAiFeedback.setText(q.getAiFeedback());
            holder.tvAiFeedback.setVisibility(View.VISIBLE);
        } else {
            holder.tvAiFeedback.setVisibility(View.GONE);
        }

        holder.tvExplanation.setText("Giải thích: "
                + (q.getExplanation() != null ? q.getExplanation() : "--"));

        if (q.getSourceDocument() != null && !q.getSourceDocument().trim().isEmpty()) {
            String pageStr = q.getSourcePage() > 0 ? (" • Trang " + q.getSourcePage()) : "";
            holder.tvSource.setText("Nguồn: " + q.getSourceDocument() + pageStr);
            holder.tvSource.setVisibility(View.VISIBLE);
        } else {
            holder.tvSource.setVisibility(View.GONE);
        }

        return convertView;
    }

    private static class ViewHolder {
        TextView tvIndex;
        TextView tvStatus;
        TextView tvText;
        TextView tvUserAns;
        TextView tvCorrectAns;
        TextView tvAiFeedback;
        TextView tvExplanation;
        TextView tvSource;
    }
}
