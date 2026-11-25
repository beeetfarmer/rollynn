package com.cappielloantonio.tempo.ui.adapter;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import com.cappielloantonio.tempo.R;
import com.cappielloantonio.tempo.glide.CustomGlideRequest;
import com.cappielloantonio.tempo.interfaces.ClickCallback;
import com.cappielloantonio.tempo.subsonic.models.AlbumID3;
import com.cappielloantonio.tempo.util.Constants;
import com.cappielloantonio.tempo.util.MusicUtil;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Random;

public class AlbumCatalogueAdapter extends RecyclerView.Adapter<AlbumCatalogueAdapter.ViewHolder> {
    private final ClickCallback click;
    private String currentFilter;
    private boolean showArtist;
    private boolean showYear;
    private java.util.Set<String> downloaded = Collections.emptySet();

    private List<AlbumID3> albums;
    private List<AlbumID3> albumsFull;

    public AlbumCatalogueAdapter(ClickCallback click, boolean showArtist) {
        this.click = click;
        this.albums = Collections.emptyList();
        this.albumsFull = Collections.emptyList();
        this.currentFilter = "";
        this.showArtist = showArtist;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_library_catalogue_album, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(ViewHolder holder, int position) {
        AlbumID3 album = albums.get(position);

        holder.albumNameLabel.setText(album.getName());
        holder.artistNameLabel.setText(showYear && album.getYear() != 0 ? album.getArtist() + " · " + album.getYear() : album.getArtist());
        holder.artistNameLabel.setVisibility(showArtist ? View.VISIBLE : View.GONE);
        boolean isDownloaded = downloaded.contains(album.getId());
        if (holder.downloadedBadge != null) holder.downloadedBadge.setVisibility(isDownloaded ? View.VISIBLE : View.GONE);
        holder.itemView.setContentDescription(isDownloaded
                ? holder.itemView.getContext().getString(R.string.album_downloaded_description, album.getName())
                : album.getName());

        CustomGlideRequest.Builder
                .from(holder.itemView.getContext(), album.getCoverArtId(), CustomGlideRequest.ResourceType.Album)
                .build()
                .into(holder.albumCatalogueCoverImageView);
    }

    @Override
    public int getItemCount() {
        return albums.size();
    }

    public AlbumID3 getItem(int position) {
        return albums.get(position);
    }

    /**
     * Sorting and filtering are synchronous on purpose: android.widget.Filter publishes later, so
     * restoring the filter box could overwrite the list with a result from before it was filled.
     *
     * @param order null keeps the order given
     * @param shuffleSeed keeps the random order the same each time the list is shown
     */
    public void setItems(List<AlbumID3> albums, @Nullable String order, long shuffleSeed) {
        showYear = Constants.ALBUM_ORDER_BY_YEAR.equals(order);
        albumsFull = new ArrayList<>(albums);
        if (order != null) sort(albumsFull, order, shuffleSeed);
        applyFilter();
    }

    public void setQuery(CharSequence query) {
        currentFilter = query.toString().toLowerCase().trim();
        applyFilter();
    }

    private void applyFilter() {
        List<AlbumID3> matching = new ArrayList<>();
        for (AlbumID3 album : albumsFull) {
            String text = (album.getName() != null ? album.getName() : "") + " " + (album.getArtist() != null ? album.getArtist() : "");
            if (currentFilter.isEmpty() || text.toLowerCase().contains(currentFilter)) {
                matching.add(album);
            }
        }
        albums = matching;
        notifyDataSetChanged();
    }

    /** Albums with songs downloaded get a badge on their cover. */
    public void setDownloaded(java.util.Set<String> albumIds) {
        downloaded = albumIds;
        notifyDataSetChanged();
    }

    public class ViewHolder extends RecyclerView.ViewHolder {
        ImageView albumCatalogueCoverImageView;
        TextView albumNameLabel;
        TextView artistNameLabel;
        View downloadedBadge;

        ViewHolder(View itemView) {
            super(itemView);

            albumCatalogueCoverImageView = itemView.findViewById(R.id.album_catalogue_cover_image_view);
            albumNameLabel = itemView.findViewById(R.id.album_name_label);
            artistNameLabel = itemView.findViewById(R.id.artist_name_label);
            downloadedBadge = itemView.findViewById(R.id.album_downloaded);


            itemView.setOnClickListener(v -> onClick());
            itemView.setOnLongClickListener(v -> onLongClick());
        }

        private void onClick() {
            Bundle bundle = new Bundle();
            bundle.putParcelable(Constants.ALBUM_OBJECT, albums.get(getBindingAdapterPosition()));

            click.onAlbumClick(bundle);
        }

        private boolean onLongClick() {
            Bundle bundle = new Bundle();
            bundle.putParcelable(Constants.ALBUM_OBJECT, albums.get(getBindingAdapterPosition()));

            click.onAlbumLongClick(bundle);

            return true;
        }
    }

    private static void sort(List<AlbumID3> albums, String order, long shuffleSeed) {
        switch (order) {
            case Constants.ALBUM_ORDER_BY_NAME:
                albums.sort(Comparator.comparing(
                    album -> album.getName() != null ? album.getName() : "",
                    String.CASE_INSENSITIVE_ORDER
                ));
                break;
            case Constants.ALBUM_ORDER_BY_ARTIST:
                albums.sort(Comparator.comparing(
                    album -> album.getArtist() != null ? album.getArtist() : "",
                    String.CASE_INSENSITIVE_ORDER
                ));
                break;
            case Constants.ALBUM_ORDER_BY_YEAR:
                albums.sort(Comparator.comparing(AlbumID3::getYear).reversed());
                break;
            case Constants.ALBUM_ORDER_BY_RANDOM:
                Collections.shuffle(albums, new Random(shuffleSeed));
                break;
            case Constants.ALBUM_ORDER_BY_RECENTLY_ADDED:
                albums.sort(Comparator.comparing(
                    album -> album.getCreated() != null ? album.getCreated() : new Date(0),
                    Comparator.nullsLast(Date::compareTo)
                ));
                Collections.reverse(albums);
                break;
            case Constants.ALBUM_ORDER_BY_RECENTLY_PLAYED:
                albums.sort(Comparator.comparing(
                    album -> album.getPlayed() != null ? album.getPlayed() : new Date(0),
                    Comparator.nullsLast(Date::compareTo)
                ));
                Collections.reverse(albums);
                break;
            case Constants.ALBUM_ORDER_BY_MOST_PLAYED:
                albums.sort(Comparator.comparing(
                    album -> album.getPlayCount() != null ? album.getPlayCount() : 0L
                ));
                Collections.reverse(albums);
                break;
        }
    }
}