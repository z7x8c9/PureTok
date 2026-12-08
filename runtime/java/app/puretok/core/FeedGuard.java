package app.puretok.core;

import com.ss.android.ugc.aweme.base.model.UrlModel;
import com.ss.android.ugc.aweme.feed.model.Aweme;
import com.ss.android.ugc.aweme.feed.model.FeedItemList;
import com.ss.android.ugc.aweme.feed.model.Video;

import java.util.ArrayList;
import java.util.List;

/**
 * Feed ad filtering, clean no-watermark downloads, and Google web login fallback.
 */
public final class FeedGuard {

    private FeedGuard() {}

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static List filterAwemeList(FeedItemList list) {
        List items = list == null ? null : list.getAwemeList();
        return filterItems(items);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static List filterGetItems(FeedItemList list) {
        List items = list == null ? null : list.getItems();
        return filterItems(items);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static List filterItems(List items) {
        if (items == null) return null;
        List out = items;
        if (PureConfig.isRemoveAds()) {
            ArrayList filtered = new ArrayList(items.size());
            for (int i = 0; i < items.size(); i++) {
                Object item = items.get(i);
                if (item instanceof Aweme) {
                    Aweme a = (Aweme) item;
                    if (a.isAd()) continue;
                }
                filtered.add(item);
            }
            out = filtered;
        }
        return PluginManager.dispatchFeed(out);
    }

    public static UrlModel downloadAddr(Video video) {
        if (video == null) return null;
        if (PureConfig.isNoWatermark()) {
            try {
                UrlModel clean = video.getDownloadNoWatermarkAddr();
                if (clean != null) return clean;
            } catch (Throwable ignored) {}
        }
        return video.getDownloadAddr();
    }
}
