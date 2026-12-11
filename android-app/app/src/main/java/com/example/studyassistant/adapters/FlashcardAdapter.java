package com.example.studyassistant.adapters;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.example.studyassistant.R;
import com.example.studyassistant.models.Flashcard;
import com.example.studyassistant.utils.DateTimeUtils;

import java.util.List;
import java.util.Map;

/**
 * Adapter hiển thị danh sách Thẻ ghi nhớ Flashcard trên ListView (BaseAdapter).
 */
public class FlashcardAdapter extends BaseAdapter {

    public interface OnFlashcardActionListener {
        void onEditCard(Flashcard card);

        void onDeleteCard(Flashcard card);
    }

    private final Context context;
    private final List<Flashcard> cards;
    private final Map<Long, String> subjectNameById;
    private final OnFlashcardActionListener listener;

    public FlashcardAdapter(Context context,
                            List<Flashcard> cards,
                            Map<Long, String> subjectNameById,
                            OnFlashcardActionListener listener) {
        this.context = context;
        this.cards = cards;
        this.subjectNameById = subjectNameById;
        this.listener = listener;
    }

    @Override
    public int getCount() {
        return cards != null ? cards.size() : 0;
    }

    @Override
    public Flashcard getItem(int position) {
        return cards.get(position);
    }

    @Override
    public long getItemId(int position) {
        return cards.get(position).getId();
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        ViewHolder holder;
        if (convertView == null) {
            convertView = LayoutInflater.from(context)
                    .inflate(R.layout.item_flashcard, parent, false);
            holder = new ViewHolder();
            holder.tvStatus = convertView.findViewById(R.id.tvItemCardStatus);
            holder.tvFront = convertView.findViewById(R.id.tvItemCardFront);
            holder.tvBack = convertView.findViewById(R.id.tvItemCardBack);
            holder.tvMeta = convertView.findViewById(R.id.tvItemCardMeta);
            holder.btnEdit = convertView.findViewById(R.id.btnItemCardEdit);
            holder.btnDelete = convertView.findViewById(R.id.btnItemCardDelete);
            convertView.setTag(holder);
        } else {
            holder = (ViewHolder) convertView.getTag();
        }

        Flashcard card = getItem(position);
        String status = card.getReviewStatus() != null ? card.getReviewStatus() : Flashcard.STATUS_NEW;
        String diff = card.getDifficulty() != null ? card.getDifficulty() : "MEDIUM";

        if (Flashcard.STATUS_REMEMBERED.equals(status)) {
            holder.tvStatus.setText("Đã nhớ • " + diff);
            holder.tvStatus.setBackgroundResource(R.drawable.bg_badge_success);
            holder.tvStatus.setTextColor(ContextCompat.getColor(context, R.color.status_success));
        } else if (Flashcard.STATUS_LEARNING.equals(status)) {
            holder.tvStatus.setText("Cần ôn lại • " + diff);
            holder.tvStatus.setBackgroundResource(R.drawable.bg_badge_warning);
            holder.tvStatus.setTextColor(ContextCompat.getColor(context, R.color.status_warning));
        } else {
            holder.tvStatus.setText("Thẻ mới • " + diff);
            holder.tvStatus.setBackgroundResource(R.drawable.bg_badge_blue);
            holder.tvStatus.setTextColor(ContextCompat.getColor(context, R.color.primary_blue_dark));
        }

        holder.tvFront.setText(card.getFrontContent());
        holder.tvBack.setText(card.getBackContent());

        String subjName = subjectNameById != null ? subjectNameById.get(card.getSubjectId()) : null;
        String nextDate = card.getNextReviewDate() != null
                ? DateTimeUtils.toDisplay(card.getNextReviewDate()) : "Ngay bây giờ";
        holder.tvMeta.setText((subjName != null ? subjName : "Môn học") + " • Ôn tiếp: " + nextDate);

        holder.btnEdit.setOnClickListener(v -> {
            if (listener != null) listener.onEditCard(card);
        });
        holder.btnDelete.setOnClickListener(v -> {
            if (listener != null) listener.onDeleteCard(card);
        });

        return convertView;
    }

    private static class ViewHolder {
        TextView tvStatus;
        TextView tvFront;
        TextView tvBack;
        TextView tvMeta;
        Button btnEdit;
        Button btnDelete;
    }
}
