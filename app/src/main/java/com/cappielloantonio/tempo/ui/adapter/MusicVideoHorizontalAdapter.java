package com.cappielloantonio.tempo.ui.adapter;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.cappielloantonio.tempo.R;
import com.cappielloantonio.tempo.interfaces.ClickCallback;
import com.cappielloantonio.tempo.popinn.PopinnVideo;
import com.cappielloantonio.tempo.util.Constants;
import com.cappielloantonio.tempo.util.MusicVideoUtil;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class MusicVideoHorizontalAdapter extends RecyclerView.Adapter<MusicVideoHorizontalAdapter.ViewHolder> {
    private final ClickCallback click;
    private List<PopinnVideo> videos;

    public MusicVideoHorizontalAdapter(ClickCallback click) {
        this.click = click;
        this.videos = Collections.emptyList();
    }

    /** Rows with a small 16:9 picture instead of the grid's tiles. */
    private boolean list;

    public void setList(boolean list) {
        if (this.list == list) return;
        this.list = list;
        notifyDataSetChanged();
    }

    public boolean isList() {
        return list;
    }

    @Override
    public int getItemViewType(int position) {
        return list ? R.layout.item_playlist_row : R.layout.item_search_video_tile;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(viewType, parent, false);
        if (viewType == R.layout.item_playlist_row) {
            MediaRows.prepare(view, true);
        } else {
            // A gap between the two columns of the See all grid.
            int gap = Math.round(6 * parent.getResources().getDisplayMetrics().density);
            view.setPadding(gap, view.getPaddingTop(), gap, view.getPaddingBottom());
        }
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        PopinnVideo video = videos.get(position);

        holder.title.setText(video.getTitle());
        MusicVideoUtil.bindSubtitle(holder.subtitle, video, true);
        if (holder.duration != null) bindDuration(holder.duration, video);
        MusicVideoUtil.loadThumbnail(holder.art, video);
    }

    private void bindDuration(TextView label, PopinnVideo video) {
        String duration = MusicVideoUtil.formatDuration(video);
        label.setText(duration);
        label.setVisibility(duration != null ? View.VISIBLE : View.GONE);
    }

    @Override
    public int getItemCount() {
        return videos.size();
    }

    public void setItems(List<PopinnVideo> videos) {
        this.videos = videos != null ? videos : Collections.emptyList();
        notifyDataSetChanged();
    }

    /** Appends the next page, keeping the scroll position stable. */
    public void addItems(List<PopinnVideo> more) {
        if (more == null || more.isEmpty()) return;

        List<PopinnVideo> combined = new ArrayList<>(videos);
        int insertedAt = combined.size();
        combined.addAll(more);
        this.videos = combined;
        notifyItemRangeInserted(insertedAt, more.size());
    }

    /** Drops everything, for when the sort changes and paging restarts. */
    public void clear() {
        int previousCount = videos.size();
        this.videos = Collections.emptyList();
        notifyItemRangeRemoved(0, previousCount);
    }

    public int getLoadedCount() {
        return videos.size();
    }

    public class ViewHolder extends RecyclerView.ViewHolder {
        final TextView title;
        final TextView subtitle;
        final TextView duration;
        final ImageView art;

        ViewHolder(View view) {
            super(view);
            boolean row = view.findViewById(R.id.row_cover) != null;
            title = view.findViewById(row ? R.id.row_title : R.id.search_card_title);
            subtitle = view.findViewById(row ? R.id.row_subtitle : R.id.search_card_subtitle);
            duration = row ? null : view.findViewById(R.id.search_card_duration);
            art = view.findViewById(row ? R.id.row_cover : R.id.search_card_art);

            itemView.setOnClickListener(v -> {
                if (getBindingAdapterPosition() == RecyclerView.NO_POSITION) return;
                Bundle bundle = new Bundle();
                bundle.putParcelable(Constants.MUSIC_VIDEO_OBJECT, videos.get(getBindingAdapterPosition()));
                click.onMusicVideoClick(bundle);
            });
        }
    }
}
