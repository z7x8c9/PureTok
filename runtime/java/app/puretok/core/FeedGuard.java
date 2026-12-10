package app.puretok.core;

import com.ss.android.ugc.aweme.base.model.UrlModel;
import com.ss.android.ugc.aweme.feed.model.Aweme;
import com.ss.android.ugc.aweme.feed.model.FeedItemList;
import com.ss.android.ugc.aweme.feed.model.Video;

import java.util.ArrayList;
import java.util.List;

/**
 * Feed filtering (ads, LIVE streams, Shop/commerce, stop-words) and watermark-free downloads.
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

    private static boolean shouldDrop(Aweme a, boolean dropAds, boolean dropLive, boolean dropShop, String[] words) {
        if (dropAds && a.isAd()) return true;
        if (dropLive && (a.getAwemeType() == 101 || a.getRoomFeedCellStruct() != null || a.getRoom() != null)) {
            return true;
        }
        if (dropShop) {
            if (a.getCommerceVideoAuthInfo() != null || a.getGeccContentSellingPoint() != null) return true;
            List cc = a.getCommerceConfigDataList();
            if (cc != null && !cc.isEmpty()) return true;
            String extras = a.getAnchorsExtras();
            if (extras != null && (extras.contains("shop") || extras.contains("product") || extras.contains("ecom"))) {
                return true;
            }
        }
        if (words.length > 0) {
            String desc = a.getDesc();
            if (desc == null || desc.isEmpty()) desc = a.getContentDesc();
            if (desc != null && !desc.isEmpty()) {
                String low = desc.toLowerCase();
                for (String w : words) {
                    if (low.contains(w)) return true;
                }
            }
        }
        return false;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static List filterItems(List items) {
        if (items == null) return null;
        boolean dropAds = PureConfig.isRemoveAds();
        boolean dropLive = PureConfig.isHideLive();
        boolean dropShop = PureConfig.isHideShop();
        String[] words = PureConfig.stopWords();

        List out = items;
        if (dropAds || dropLive || dropShop || words.length > 0) {
            try {
                // Filter in-place so TikTok's feed list mutations (addAll/clear/pagination) stay intact
                for (int i = items.size() - 1; i >= 0; i--) {
                    Object item = items.get(i);
                    if (item instanceof Aweme && shouldDrop((Aweme) item, dropAds, dropLive, dropShop, words)) {
                        items.remove(i);
                    }
                }
            } catch (UnsupportedOperationException unmod) {
                ArrayList filtered = new ArrayList(items.size());
                for (int i = 0; i < items.size(); i++) {
                    Object item = items.get(i);
                    if (item instanceof Aweme && shouldDrop((Aweme) item, dropAds, dropLive, dropShop, words)) {
                        continue;
                    }
                    filtered.add(item);
                }
                out = filtered;
            }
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
