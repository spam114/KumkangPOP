package com.symbol.kumkangpop.view.adapter;

import android.graphics.Color;
import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.databinding.DataBindingUtil;
import androidx.recyclerview.widget.RecyclerView;

import com.symbol.kumkangpop.R;
import com.symbol.kumkangpop.databinding.RowFieldAluminumFormReturnBinding;
import com.symbol.kumkangpop.model.object.StockOut3Detail;

import java.text.DecimalFormat;
import java.util.ArrayList;

public class FieldAluminumFormReturnAdapter extends RecyclerView.Adapter<FieldAluminumFormReturnAdapter.ViewHolder> {
    public interface OnItemLongClickListener {
        void onItemLongClick(StockOut3Detail item);
    }

    private final ArrayList<StockOut3Detail> items;
    private final OnItemLongClickListener onItemLongClickListener;
    private String highlightedItemTag;

    public FieldAluminumFormReturnAdapter(ArrayList<StockOut3Detail> items,
                                          OnItemLongClickListener onItemLongClickListener) {
        this.items = items;
        this.onItemLongClickListener = onItemLongClickListener;
    }

    public void updateAdapter(ArrayList<StockOut3Detail> returnItems, String highlightedItemTag) {
        items.clear();
        items.addAll(returnItems);
        this.highlightedItemTag = highlightedItemTag;
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        RowFieldAluminumFormReturnBinding binding = DataBindingUtil.inflate(
                LayoutInflater.from(parent.getContext()), R.layout.row_field_aluminum_form_return, parent, false);
        return new ViewHolder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        holder.bind(items.get(position), highlightedItemTag, onItemLongClickListener);
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        private final RowFieldAluminumFormReturnBinding binding;
        private final DecimalFormat quantityFormat = new DecimalFormat("###,###.####");

        ViewHolder(RowFieldAluminumFormReturnBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }

        void bind(StockOut3Detail item, String highlightedItemTag,
                  OnItemLongClickListener onItemLongClickListener) {
            binding.tvItemTag.setText(item.ItemTag);
            binding.tvPartName.setText(item.PartName);
            binding.tvPartSpec.setText(item.PartSpec);
            double amount = item.Type == 1 ? item.Qty : item.Weight;
            binding.tvQty.setText(quantityFormat.format(amount));
            binding.getRoot().setOnLongClickListener(view -> {
                onItemLongClickListener.onItemLongClick(item);
                return true;
            });
            if (item.ItemTag.equals(highlightedItemTag)) {
                binding.getRoot().setBackgroundColor(Color.YELLOW);
            } else {
                binding.getRoot().setBackgroundResource(R.drawable.borderline_bottom3);
            }
        }
    }
}
