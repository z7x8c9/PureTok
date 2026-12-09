package app.puretok.core;

import com.ss.android.ugc.aweme.comment.model.PollInfo;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Map;

/**
 * Unlocks hidden TikTok feature flags, disables splash/ad experiments,
 * applies power-saving experiment overrides, and routes flags to PureTok plugins.
 */
public final class FlagsGuard {

    private static final Map<String, Object> OVERRIDES = new HashMap<String, Object>();

    static {
        Integer one = Integer.valueOf(1);
        Integer zero = Integer.valueOf(0);

        // Voice comments & comment reposts
        OVERRIDES.put("audio_comment_publish", one);
        OVERRIDES.put("tt_audio_comment_repost", one);
        OVERRIDES.put("tt_comment_repost", one);
        OVERRIDES.put("tt_comment_repost_interaction", one);
        OVERRIDES.put("enable_self_repost", one);

        // Multi-photo comments, comment translation, unlimited hashtags
        OVERRIDES.put("comment_multi_photo_group", Integer.valueOf(2));
        OVERRIDES.put("studio_publish_limit_hashtag_switch", zero);
        OVERRIDES.put("comment_auto_translation_enabled", one);
        OVERRIDES.put("comment_auto_translation_consumer_style", Integer.valueOf(2));
        OVERRIDES.put("comment_auto_translation_creator_style", Integer.valueOf(2));
        OVERRIDES.put("comment_auto_translation_display_button_under_dnt", one);
        OVERRIDES.put("tt_comment_auto_translation_v2", zero);

        // Profile banners & layout fixes (48.1.3)
        OVERRIDES.put("profile_bg_in_allow_list", one);
        OVERRIDES.put("profile_bg_enable_consumption_group", Integer.valueOf(3));
        OVERRIDES.put("profile_bg_delete_enable", Boolean.TRUE);
        OVERRIDES.put("profile_bg_image_preview", Boolean.TRUE);
        OVERRIDES.put("profile_bg_status_bar_immersive_fix", Boolean.TRUE);
        OVERRIDES.put("profile_bg_translation_range_fix", Boolean.TRUE);
        OVERRIDES.put("profile_left_align", one);
        OVERRIDES.put("profile_left_align_ab_group", Integer.valueOf(11));

        // TikTok new emojis (comments, DM, reposts, stories)
        OVERRIDES.put("tt_cmt_new_emoji", one);
        OVERRIDES.put("tt_im_new_emoji", one);
        OVERRIDES.put("tt_repost_new_emoji", one);
        OVERRIDES.put("im_story_use_new_emoji", Boolean.TRUE);
        OVERRIDES.put("tt_im_big_emoji_static_inset", one);
        OVERRIDES.put("tt_quick_comment_emoji_extension", one);
        OVERRIDES.put("reverse_comment_exposed_emoji", zero);
        OVERRIDES.put("comment_input_hide_emoji_bar", zero);

        // Feed UX & camera tools
        OVERRIDES.put("fyp_auto_scroll", one);
        OVERRIDES.put("enable_pip_feed", one);
        OVERRIDES.put("feed_pip_show_condition_exp", Boolean.FALSE);
        OVERRIDES.put("camera_teleprompter_mode", one);
        OVERRIDES.put("long_press_speed_up_lock", one);
        OVERRIDES.put("circle_search_block", zero);
    }

    private FlagsGuard() {}

    public static Object lookup(String key, Object current) {
        if (key == null) return current;

        // 1. Plugin overrides always win
        Object pluginVal = PluginManager.dispatchExperiment(key, current);
        if (pluginVal != null) return pluginVal;

        // 2. Ad removal flags
        if (PureConfig.isRemoveAds()) {
            if ("enable_normal_splash_ad".equals(key)
                    || "enable_normal_splash_ad_ab".equals(key)
                    || "splash_ad_enable".equals(key)
                    || "enable_live_splash".equals(key)
                    || "search_ad_refactor_enable".equals(key)
                    || "search_enable_mix_adgap".equals(key)
                    || "commerce_enable".equals(key)) {
                return Boolean.FALSE;
            }
        }

        // 3. Power-efficiency & zero-telemetry experiment flags
        if (PureConfig.isTelemetryBlocked()) {
            if ("enable_settings_consumption_track".equals(key)
                    || "enable_send_staging_adlog".equals(key)) {
                return Boolean.FALSE;
            }
        }
        if (PureConfig.isPowerSaver()) {
            if ("ug_incentive_preprefetch_fission_enable".equals(key)
                    || "preload_uninstall_opt".equals(key)) {
                return Boolean.FALSE;
            }
        }

        // 4. Forced hardware H.264 codec (disables heavy ByteVC1 decoding)
        if (PureConfig.isForceH264()) {
            if ("enable_bytevc1".equals(key)) return Boolean.FALSE;
            if ("enable_h264_hw_decoder".equals(key) || "enable_hd_h264_hw_decoder".equals(key)) {
                return Boolean.TRUE;
            }
            if ("player_v3_single_reuse_h264_enable".equals(key)) return Integer.valueOf(1);
            if ("bytevc1_play_addr_policy_unify".equals(key) || "player_v3_mtk_bytevc1_reuse_enable".equals(key)) {
                return Integer.valueOf(0);
            }
        }

        // 5. Unlocked TikTok features
        if (PureConfig.isUnlockFeatures()) {
            Object v = OVERRIDES.get(key);
            if (v != null) return v;
        }
        return null;
    }

    public static Boolean checkBool(String key) {
        Object o = lookup(key, null);
        if (o instanceof Boolean) return (Boolean) o;
        if (o instanceof Number) return Boolean.valueOf(((Number) o).intValue() != 0);
        return null;
    }

    public static Integer checkInt(String key) {
        Object o = lookup(key, null);
        if (o instanceof Number) return Integer.valueOf(((Number) o).intValue());
        if (o instanceof Boolean) return Integer.valueOf(((Boolean) o).booleanValue() ? 1 : 0);
        return null;
    }

    public static Long checkLong(String key) {
        Object o = lookup(key, null);
        return o instanceof Number ? Long.valueOf(((Number) o).longValue()) : null;
    }

    public static Float checkFloat(String key) {
        Object o = lookup(key, null);
        return o instanceof Number ? Float.valueOf(((Number) o).floatValue()) : null;
    }

    public static Double checkDouble(String key) {
        Object o = lookup(key, null);
        return o instanceof Number ? Double.valueOf(((Number) o).doubleValue()) : null;
    }

    public static String checkString(String key) {
        Object o = lookup(key, null);
        return o instanceof String ? (String) o : null;
    }

    /**
     * Handles object experiments such as comment_poll_consumer_config & comment_poll_publish_config.
     */
    public static Object checkObject(String key, Class<?> type) {
        if (key == null) return null;
        Object pluginVal = PluginManager.dispatchExperiment(key, null);
        if (pluginVal != null && (type == null || type.isInstance(pluginVal))) return pluginVal;

        if (!PureConfig.isUnlockFeatures() || type == null) return null;

        if ("comment_poll_consumer_config".equals(key)) {
            return buildConfig(type, new String[]{"enable", "badgeEnable"}, new Object[]{Boolean.TRUE, Boolean.TRUE});
        }
        if ("comment_poll_publish_config".equals(key)) {
            return buildConfig(type,
                    new String[]{"enable", "maxOptions", "maxOptionLength", "maxTitleLength", "tooltipLimitDays"},
                    new Object[]{Boolean.TRUE, Integer.valueOf(4), Integer.valueOf(50), Integer.valueOf(120), Integer.valueOf(7)});
        }
        return null;
    }

    private static Object buildConfig(Class<?> type, String[] fields, Object[] values) {
        try {
            Object obj = type.getDeclaredConstructor().newInstance();
            for (int i = 0; i < fields.length; i++) {
                try {
                    Field f = type.getDeclaredField(fields[i]);
                    f.setAccessible(true);
                    f.set(obj, values[i]);
                } catch (Throwable ignored) {}
            }
            return obj;
        } catch (Throwable error) {
            Diary.log("Flags", "buildConfig failed for " + type.getName() + ": " + error);
            return null;
        }
    }

    /** Allows viewing comment poll results without voting when PollCell reads userPollOption. */
    public static Integer pollOptionPeek(PollInfo info) {
        if (info == null) return null;
        if (info.userPollOption != null) return info.userPollOption;
        return PureConfig.isPollPeek() && PureConfig.isUnlockFeatures() ? Integer.valueOf(0) : null;
    }
}
