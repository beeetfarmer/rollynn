package com.cappielloantonio.tempo.glide;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.content.res.AppCompatResources;

import com.bumptech.glide.Glide;
import com.bumptech.glide.RequestBuilder;
import com.bumptech.glide.RequestManager;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.load.resource.bitmap.CenterCrop;
import com.bumptech.glide.load.resource.bitmap.RoundedCorners;
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions;
import com.bumptech.glide.request.RequestOptions;
import com.bumptech.glide.request.target.CustomTarget;
import com.bumptech.glide.request.transition.Transition;
import com.bumptech.glide.request.target.Target;
import com.bumptech.glide.request.RequestListener;
import com.bumptech.glide.load.engine.GlideException;
import com.bumptech.glide.load.DataSource;
import com.bumptech.glide.signature.ObjectKey;
import com.cappielloantonio.tempo.App;
import com.cappielloantonio.tempo.R;
import com.cappielloantonio.tempo.util.NetworkUtil;
import com.cappielloantonio.tempo.util.PlayerBackgroundUtil;
import com.cappielloantonio.tempo.util.Preferences;
import com.cappielloantonio.tempo.util.Util;
import com.google.android.material.elevation.SurfaceColors;

import java.util.Map;
import java.util.Objects;
import java.util.function.IntConsumer;

public class CustomGlideRequest {

    public static final int CORNER_RADIUS = Preferences.isCornerRoundingEnabled() ? Preferences.getRoundedCornerSize() : 1;

    /** The size the cover is decoded at to read its edge colour. */
    static final int EDGE_SAMPLE = 200;

    public static final DiskCacheStrategy DEFAULT_DISK_CACHE_STRATEGY = DiskCacheStrategy.ALL;

    public enum ResourceType {
        Unknown,
        Album,
        Artist,
        Folder,
        Directory,
        Playlist,
        Podcast,
        Radio,
        Song,
    }

    public static RequestOptions createRequestOptions(Context context, String item, ResourceType type) {
        return new RequestOptions()
                .placeholder(new ColorDrawable(SurfaceColors.SURFACE_5.getColor(context)))
                .fallback(getPlaceholder(context, type))
                .error(getPlaceholder(context, type))
                .diskCacheStrategy(DEFAULT_DISK_CACHE_STRATEGY)
                .signature(new ObjectKey(item != null ? item : 0))
                .transform(new CenterCrop(), new RoundedCorners(CustomGlideRequest.CORNER_RADIUS));
    }

    @Nullable
    private static Drawable getPlaceholder(Context context, ResourceType type) {
        switch (type) {
            case Album:
                return AppCompatResources.getDrawable(context, R.drawable.ic_placeholder_album);
            case Artist:
                return AppCompatResources.getDrawable(context, R.drawable.ic_placeholder_artist);
            case Folder:
                return AppCompatResources.getDrawable(context, R.drawable.ic_placeholder_folder);
            case Directory:
                return AppCompatResources.getDrawable(context, R.drawable.ic_placeholder_directory);
            case Playlist:
                return AppCompatResources.getDrawable(context, R.drawable.ic_placeholder_playlist);
            case Podcast:
                return AppCompatResources.getDrawable(context, R.drawable.ic_placeholder_podcast);
            case Radio:
                return AppCompatResources.getDrawable(context, R.drawable.ic_placeholder_radio);
            case Song:
                return AppCompatResources.getDrawable(context, R.drawable.ic_placeholder_song);
            default:
            case Unknown:
                return new ColorDrawable(SurfaceColors.SURFACE_5.getColor(context));
        }
    }

    public static String createUrl(String item, int size) {
        Map<String, String> params = App.getSubsonicClientInstance(false).getParams();

        StringBuilder uri = new StringBuilder();

        uri.append(App.getSubsonicClientInstance(false).getUrl());
        uri.append("getCoverArt");

        if (params.containsKey("u") && params.get("u") != null)
            uri.append("?u=").append(Util.encode(params.get("u")));
        if (params.containsKey("p") && params.get("p") != null)
            uri.append("&p=").append(params.get("p"));
        if (params.containsKey("s") && params.get("s") != null)
            uri.append("&s=").append(params.get("s"));
        if (params.containsKey("t") && params.get("t") != null)
            uri.append("&t=").append(params.get("t"));
        if (params.containsKey("v") && params.get("v") != null)
            uri.append("&v=").append(params.get("v"));
        if (params.containsKey("c") && params.get("c") != null)
            uri.append("&c=").append(params.get("c"));
        if (size != -1)
            uri.append("&size=").append(size);

        uri.append("&id=").append(item);


        return uri.toString();
    }

    public static void loadAlbumArtBitmap(Context context,
                                          String coverId,
                                          int size,
                                          CustomTarget<Bitmap> target) {
        // The application's Glide, which keeps loading while the app is in the background,
        // so the player's colours are ready for the next track before the app is reopened.
        RequestManager glide = Glide.with(context.getApplicationContext());
        glide.asBitmap()
                .load(createUrl(coverId, size))
                .apply(createRequestOptions(context, coverId, ResourceType.Album))
                // Offline, only what Glide already cached: a request would stall until it times out.
                .onlyRetrieveFromCache(NetworkUtil.isServerUnreachable())
                .error(glide.asBitmap().load(new EmbeddedCoverArtModel(coverId)))
                .into(target);
    }

    /**
     * A cover load on the application's Glide, so it finishes while the app is in the
     * background, with {@code transformation} applied to the fallback art too.
     */
    private static RequestBuilder<Drawable> backgroundRequest(Context context, String coverId, ResourceType type,
                                                             com.bumptech.glide.load.Transformation<Bitmap> transformation) {
        RequestManager glide = Glide.with(context.getApplicationContext());
        RequestOptions options = createRequestOptions(context, coverId, type).transform(transformation);
        return glide.load(Preferences.isDataSavingMode() ? null : createUrl(coverId, Preferences.getImageSize()))
                .apply(options)
                .onlyRetrieveFromCache(NetworkUtil.isServerUnreachable())
                .error(glide.load(new EmbeddedCoverArtModel(coverId)).apply(options))
                .transition(DrawableTransitionOptions.withCrossFade());
    }

    /**
     * Apple Music style hero art: reads the colour of the art's bottom edge, hands it
     * to {@code onEdgeColor} (to colour the background below), then loads the art into
     * {@code view} blurred and dissolved into that colour so the two join seamlessly.
     * {@code onFailed} runs if the art can't be fetched; null loads it plainly instead.
     */
    public static void loadFadedArt(Context context, String coverId, ResourceType type, ImageView view,
                                    IntConsumer onEdgeColor, @Nullable Runnable onFailed) {
        loadFadedArt(context, coverId, type, view, onEdgeColor, onFailed, 0.5f, 0);
    }

    /**
     * As above, with {@code fadeStart} setting the fraction of the art's height left sharp and
     * {@code extend} the pixels at the bottom of {@code view} that the fade runs on into.
     */
    public static void loadFadedArt(Context context, String coverId, ResourceType type, ImageView view,
                                    IntConsumer onEdgeColor, @Nullable Runnable onFailed,
                                    float fadeStart, int extend) {
        // Drop late results when the view has moved on to another cover.
        view.setTag(coverId);
        if (coverId == null) {
            Builder.from(context, null, type).build().into(view);
            return;
        }
        // The same address as every other cover, so the art already shown in a list or the
        // mini player comes from the cache instead of a server round trip; decoded small.
        loadAlbumArtBitmap(context, coverId, Preferences.getImageSize(), new CustomTarget<Bitmap>(EDGE_SAMPLE, EDGE_SAMPLE) {
            @Override
            public void onResourceReady(@NonNull Bitmap resource, @Nullable Transition<? super Bitmap> transition) {
                if (!Objects.equals(coverId, view.getTag())) return;
                int edge = PlayerBackgroundUtil.edgeColor(resource);
                // The art on screen stays until the new art is ready, rather than a flat
                // placeholder flashing up, and the colour below changes with it, not before.
                Drawable current = snapshot(view);
                backgroundRequest(context, coverId, type,
                        new ArtFadeTransformation(PlayerBackgroundUtil.backgroundTopColor(context, edge), fadeStart, extend))
                        .placeholder(current)
                        .listener(new RequestListener<Drawable>() {
                            @Override
                            public boolean onLoadFailed(@Nullable GlideException e, Object model,
                                                        @NonNull Target<Drawable> target, boolean isFirstResource) {
                                if (Objects.equals(coverId, view.getTag())) onEdgeColor.accept(edge);
                                return false;
                            }

                            @Override
                            public boolean onResourceReady(@NonNull Drawable resource, @NonNull Object model, Target<Drawable> target,
                                                           @NonNull DataSource dataSource, boolean isFirstResource) {
                                if (Objects.equals(coverId, view.getTag())) onEdgeColor.accept(edge);
                                return false;
                            }
                        })
                        .into(view);
            }

            @Override
            public void onLoadFailed(@Nullable Drawable errorDrawable) {
                if (!Objects.equals(coverId, view.getTag())) return;
                if (onFailed != null) onFailed.run();
                else Builder.from(context, coverId, type).build().into(view);
            }

            @Override
            public void onLoadCleared(@Nullable Drawable placeholder) {
            }
        });
    }

    /**
     * A copy of what {@code view} shows now, or null when it shows nothing. A copy, as Glide may
     * recycle the bitmap of the request being replaced while it would still be on screen.
     */
    @Nullable
    static Drawable snapshot(ImageView view) {
        if (view.getDrawable() == null || view.getWidth() <= 0 || view.getHeight() <= 0) return null;
        Bitmap copy = Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);
        android.graphics.Canvas canvas = new android.graphics.Canvas(copy);
        canvas.translate(-view.getScrollX(), -view.getScrollY());
        view.draw(canvas);
        return new android.graphics.drawable.BitmapDrawable(view.getResources(), copy);
    }

    public static class Builder {
        private final RequestManager requestManager;
        private final String coverArtId;
        private String item;

        private Builder(Context context, String item, ResourceType type) {
            this.coverArtId = item;
            this.requestManager = Glide.with(context);

            if (item != null && !Preferences.isDataSavingMode()) {
                this.item = createUrl(item, Preferences.getImageSize());
            }

            requestManager.applyDefaultRequestOptions(createRequestOptions(context, item, type));
        }

        public static Builder from(Context context, String item, ResourceType type) {
            return new Builder(context, item, type);
        }

        public RequestBuilder<Drawable> build() {
            RequestBuilder<Drawable> request = requestManager
                    .load(item)
                    .transition(DrawableTransitionOptions.withCrossFade());

            if (coverArtId != null) {
                // Offline, only what Glide already cached, then the art saved for downloads:
                // a server request would stall until it times out.
                request = request.onlyRetrieveFromCache(NetworkUtil.isServerUnreachable());
                request = request.error(
                        requestManager.load(new EmbeddedCoverArtModel(coverArtId))
                );
            }

            return request;
        }
    }
}
