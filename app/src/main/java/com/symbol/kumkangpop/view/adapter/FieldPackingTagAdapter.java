package com.symbol.kumkangpop.view.adapter;

import android.graphics.Color;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.databinding.DataBindingUtil;
import androidx.recyclerview.widget.RecyclerView;

import com.symbol.kumkangpop.R;
import com.symbol.kumkangpop.databinding.RowFieldPackingTagBinding;
import com.symbol.kumkangpop.model.object.StockOut3Detail;
import com.symbol.kumkangpop.model.object.Users;

import java.text.DecimalFormat;
import java.util.ArrayList;

public class FieldPackingTagAdapter extends RecyclerView.Adapter<FieldPackingTagAdapter.ViewHolder> {
    public interface OnTagLongClickListener {
        void onTagLongClicked(StockOut3Detail tag);
    }

    private final ArrayList<StockOut3Detail> items;
    private final OnTagLongClickListener onTagLongClickListener;
    private String highlightedItemTag;

    public FieldPackingTagAdapter(ArrayList<StockOut3Detail> items,
                                  OnTagLongClickListener onTagLongClickListener) {
        this.items = items;
        this.onTagLongClickListener = onTagLongClickListener;
    }

    public void updateAdapter(ArrayList<StockOut3Detail> issuedTags, String highlightedItemTag) {
        items.clear();
        items.addAll(issuedTags);
        this.highlightedItemTag = highlightedItemTag;
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        RowFieldPackingTagBinding binding = DataBindingUtil.inflate(inflater, R.layout.row_field_packing_tag, parent, false);
        return new ViewHolder(binding, onTagLongClickListener);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        holder.bind(items.get(position), highlightedItemTag);
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        private final RowFieldPackingTagBinding binding;
        private final DecimalFormat issuedAmountFormat = new DecimalFormat("###,###.####");
        private final OnTagLongClickListener onTagLongClickListener;

        ViewHolder(RowFieldPackingTagBinding binding,
                   OnTagLongClickListener onTagLongClickListener) {
            super(binding.getRoot());
            this.binding = binding;
            this.onTagLongClickListener = onTagLongClickListener;
        }

        void bind(StockOut3Detail item, String highlightedItemTag) {
            binding.tvItemTag.setText(item.ItemTag);
            binding.tvTagType.setText(getTagTypeName(item.Type));
            binding.tvPartName.setText(item.PartName);
            binding.tvPartSpec.setText(item.PartSpec);
            double issuedAmount = item.Type == 1 ? item.Qty : item.Weight;
            binding.tvQty.setText(issuedAmountFormat.format(issuedAmount));
            if (item.ItemTag.equals(highlightedItemTag)) {
                binding.getRoot().setBackgroundColor(Color.YELLOW);
            } else {
                binding.getRoot().setBackgroundResource(R.drawable.borderline_bottom3);
            }
            binding.getRoot().setOnLongClickListener(view -> {
                if (onTagLongClickListener != null) {
                    onTagLongClickListener.onTagLongClicked(item);
                }
                return true;
            });
        }

        private String getTagTypeName(int type) {
            switch (type) {
                case 1:
                    return Users.Language == 0 ? "규격" : "Standard";
                case 2:
                    return Users.Language == 0 ? "비규격" : "Non-standard";
                case 3:
                    return Users.Language == 0 ? "스크랩" : "Scrap";
                default:
                    return "";
            }
        }
    }
}
