package com.example.studyassistant.adapters;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.example.studyassistant.R;
import com.example.studyassistant.repositories.LearningStatsRepository;
import com.example.studyassistant.utils.DateTimeUtils;

import java.util.List;

/**
 * Adapter hiển thị dòng thời gian hoạt động học tập thực tế trên ListView (BaseAdapter).
 */
public class ActivityHistoryAdapter extends BaseAdapter {

    private final Context context;
    private final List<LearningStatsRepository.ActivityItem> items;

    public ActivityHistoryAdapter(Context context, List<LearningStatsRepository.ActivityItem> items) {
        this.context = context;
        this.items = items;
    }

    @Override
    public int getCount() {
        return items != null ? items.size() : 0;
    }

    @Override
    public LearningStatsRepository.ActivityItem getItem(int position) {
        return items.get(position);
    }

    @Override
    public long getItemId(int position) {
        return position;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        ViewHolder holder;
        if (convertView == null) {
            convertView = LayoutInflater.from(context)
                    .inflate(R.layout.item_activity_history, parent, false);
            holder = new ViewHolder();
            holder.tvBadge = convertView.findViewById(R.id.tvItemActBadge);
            holder.tvTime = convertView.findViewById(R.id.tvItemActTime);
            holder.tvTitle = convertView.findViewById(R.id.tvItemActTitle);
            holder.tvDetail = convertView.findViewById(R.id.tvItemActDetail);
            convertView.setTag(holder);
        } else {
            holder = (ViewHolder) convertView.getTag();
        }

        LearningStatsRepository.ActivityItem item = getItem(position);
        String type = item.activityType != null ? item.activityType : "";

        if ("EXAM".equals(type)) {
            holder.tvBadge.setText("Bài kiểm tra");
            holder.tvBadge.setBackgroundResource(R.drawable.bg_badge_success);
            holder.tvBadge.setTextColor(ContextCompat.getColor(context, R.color.status_success));
        } else if ("CHAT".equals(type)) {
            holder.tvBadge.setText("Hỏi đáp AI");
            holder.tvBadge.setBackgroundResource(R.drawable.bg_badge_blue);
            holder.tvBadge.setTextColor(ContextCompat.getColor(context, R.color.primary_blue_dark));
        } else if ("SUMMARY".equals(type)) {
            holder.tvBadge.setText("Tóm tắt AI");
            holder.tvBadge.setBackgroundResource(R.drawable.bg_badge_warning);
            holder.tvBadge.setTextColor(ContextCompat.getColor(context, R.color.status_warning));
        } else {
            holder.tvBadge.setText("Tài liệu");
            holder.tvBadge.setBackgroundResource(R.drawable.bg_badge_blue);
            holder.tvBadge.setTextColor(ContextCompat.getColor(context, R.color.primary_blue));
        }

        holder.tvTime.setText(DateTimeUtils.toDisplay(item.createdAt));
        holder.tvTitle.setText(item.title != null ? item.title : "--");
        holder.tvDetail.setText(item.detail != null ? item.detail : "--");

        return convertView;
    }

    private static class ViewHolder {
        TextView tvBadge;
        TextView tvTime;
        TextView tvTitle;
        TextView tvDetail;
    }
}
