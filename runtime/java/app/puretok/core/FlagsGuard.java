package app.puretok.core;

import com.ss.android.ugc.aweme.comment.model.PollInfo;

import java.lang.reflect.Field;
import java.util.Arrays;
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

        // Multi-photo comments, editing, comment translation, unlimited hashtags
        OVERRIDES.put("comment_multi_photo_group", Integer.valueOf(2));
        OVERRIDES.put("comment_photo_publish", one);
        OVERRIDES.put("comment_photo_support_editing_v3", one);
        OVERRIDES.put("studio_publish_limit_hashtag_switch", zero);
        OVERRIDES.put("comment_auto_translation_enabled", one);
        OVERRIDES.put("comment_auto_translation_consumer_style", Integer.valueOf(2));
        OVERRIDES.put("comment_auto_translation_creator_style", Integer.valueOf(2));
        OVERRIDES.put("comment_auto_translation_display_button_under_dnt", one);
        OVERRIDES.put("tt_comment_auto_translation_v2", zero);

        // Profile banners (keep stock header layout without overlapping left_align flags)
        OVERRIDES.put("profile_bg_in_allow_list", one);
        OVERRIDES.put("profile_bg_enable_consumption_group", Integer.valueOf(3));
        OVERRIDES.put("profile_bg_delete_enable", Boolean.TRUE);
        OVERRIDES.put("profile_bg_image_preview", Boolean.TRUE);

        // TikTok new emojis (2/3 required by LX/0L5o, LX/0HUE and LX/0Gd3 for official_emoji/sets)
        Integer two = Integer.valueOf(2);
        OVERRIDES.put("tt_cmt_new_emoji", two);
        OVERRIDES.put("tt_im_new_emoji", two);
        OVERRIDES.put("tt_repost_new_emoji", two);
        OVERRIDES.put("tt_im_new_emoji_image_url_refresh", one);
        OVERRIDES.put("im_story_use_new_emoji", Boolean.TRUE);
        OVERRIDES.put("tt_im_big_emoji_static_inset", one);
        OVERRIDES.put("tt_quick_comment_emoji_extension", one);
        OVERRIDES.put("reverse_comment_exposed_emoji", zero);
        OVERRIDES.put("comment_input_hide_emoji_bar", zero);

        // Seekbar thumbnails, photo-mode tap clear, captions in 2x/clear, camera tools
        OVERRIDES.put("enable_video_seekbar_visible", one);
        OVERRIDES.put("seekbar_show_thumbnail_when_drag", one);
        OVERRIDES.put("enable_caption_in_long_press_speed_up_and_clear_mode", one);
        OVERRIDES.put("photo_mode_tap_clear_screen_enable", one);
        OVERRIDES.put("camera_teleprompter_mode", one);
        OVERRIDES.put("fyp_auto_scroll", one);
        OVERRIDES.put("enable_pip_feed", one);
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
                    || "search_enable_mix_adgap".equals(key)) {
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

        // 3b. Wi-Fi & CDN stability: allow Cronet HTTP/2 fallback & Fresco MIO fallback, stop IPv6 stalls
        if (PureConfig.isWifiFix()) {
            if ("network_disable_cronet_fallback".equals(key)
                    || "player_medialoader_ipv6_num".equals(key)) {
                return Integer.valueOf(0);
            }
            if ("enable_fresco_pure_ttnet_exp".equals(key)) {
                return Boolean.FALSE;
            }
            if ("pipo_disable_quic_switch".equals(key)) {
                return Integer.valueOf(1);
            }
        }

        // 3c. Experimental TikTok features (each has its own toggle in PureSettings)
        if (PureConfig.isBackgroundPlay()) {
            if ("background_play_enable".equals(key) || "background_play_collection_enable".equals(key)) {
                return Boolean.TRUE;
            }
        }
        if (PureConfig.isPinchClear()) {
            if ("pinch_to_clear_mode".equals(key)
                    || "full_page_clear_mode_enable".equals(key)
                    || "immersive_clear_mode_exp".equals(key)) {
                return Integer.valueOf(1);
            }
        }
        if (PureConfig.isOfflineMode()) {
            if ("offline_mode_enable".equals(key)
                    || "offline_mode_expand_entrance".equals(key)
                    || "offline_mode_default_enable".equals(key)) {
                return Integer.valueOf(1);
            }
        }
        if (PureConfig.isHdUpload()) {
            // Bypass ByteBench device downgrades so 1080p/bitrate/HD flags apply cleanly
            if ("enable_creative_byte_bench".equals(key)
                    || "studio_enable_creative_byte_bench_v2".equals(key)) {
                return Boolean.FALSE;
            }
            if ("enable_1080p_photo_to_video".equals(key)
                    || "enable_high_quality_video".equals(key)
                    || "enable_default_open_hd_video_switch".equals(key)
                    || "avtools_enable_hd_import_resolution".equals(key)
                    || "avtools_enable_hd_record_resolution".equals(key)
                    || "fast_import_1080p_higher_benchmark_enable".equals(key)
                    || "fast_import_1080p_lower_benchmark_enable".equals(key)
                    || "enable_4k_import_benchmark".equals(key)
                    || "studio_enable_remux_video_and_audio_compile".equals(key)) {
                return Boolean.TRUE;
            }
            if ("studio_ep_fix_720_to_1080".equals(key)
                    || "enable_1080p_allowlist_priority".equals(key)) {
                return Integer.valueOf(1);
            }
            // LX/0ODO (upload_video_size_category)[4] == "1080x1920"; LX/0ODC (video_size_category)[7] == "1080x1920"
            if ("upload_video_size_index".equals(key)) {
                return Integer.valueOf(4);
            }
            if ("compile_video_size_index".equals(key)
                    || "high_quality_compile_video_size_index".equals(key)
                    || "video_size_index".equals(key)) {
                return Integer.valueOf(7);
            }
            // LX/1Ito multiplies synthetic_video_bitrate * 4 Mbps (5.0f -> 20 Mbps), capped by maxrate
            if ("synthetic_video_bitrate".equals(key)) {
                return Float.valueOf(5.0f);
            }
            if ("synthetic_video_maxrate".equals(key)) {
                return Long.valueOf(35000000L);
            }
            if ("synthetic_video_quality".equals(key)) {
                return Integer.valueOf(15);
            }
            if ("bitrate_of_recode_threshold".equals(key)
                    || "high_quality_bitrate_of_recode_threshold".equals(key)) {
                return Integer.valueOf(50000000);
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

        // 5. Reduced UI animations & Lottie FPS (battery optimization)
        if (PureConfig.isReduceAnimations()) {
            if ("lottie_frame_rate_gap".equals(key)) return Integer.valueOf(2);
            if ("feed_animation_simplification".equals(key)
                    || "feed_live_card_fps_opt".equals(key)) {
                return Integer.valueOf(1);
            }
            if ("search_key_frame_disable_animation".equals(key)) return Boolean.TRUE;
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

        if (type == null) return null;

        if ("image_mio_fallback_ttnet".equals(key) && PureConfig.isWifiFix()) {
            return buildConfig(type, new String[]{"enableFallback"}, new Object[]{Boolean.TRUE});
        }

        if (!PureConfig.isUnlockFeatures()) return null;

        if ("tt_cmt_new_emoji_surfaces".equals(key)) {
            return buildConfig(type,
                    new String[]{"longPressQuickComment", "emojiBar", "quickComment"},
                    new Object[]{Boolean.TRUE, Boolean.TRUE, Boolean.TRUE});
        }
        if ("tt_im_new_emoji_surfaces".equals(key)) {
            return buildConfig(type,
                    new String[]{"halfPageReply", "quickReply", "feedReaction", "messageReaction", "sharePanel"},
                    new Object[]{Boolean.TRUE, Boolean.TRUE, Boolean.TRUE, Boolean.TRUE, Boolean.TRUE});
        }
        if ("comment_poll_consumer_config".equals(key)) {
            return buildConfig(type, new String[]{"enable", "badgeEnable"}, new Object[]{Boolean.TRUE, Boolean.TRUE});
        }
        if ("comment_poll_publish_config".equals(key)) {
            return buildConfig(type,
                    new String[]{"enable", "maxOptions", "maxOptionLength", "maxTitleLength", "tooltipLimitDays"},
                    new Object[]{Boolean.TRUE, Integer.valueOf(4), Integer.valueOf(50), Integer.valueOf(120), Integer.valueOf(7)});
        }
        if ("comment_sticker_config".equals(key)) {
            return buildConfig(type,
                    new String[]{"stickerSendEnable", "stickerClickEnable", "stickerHotEnable"},
                    new Object[]{Integer.valueOf(1), Integer.valueOf(1), Integer.valueOf(1)});
        }
        if ("seekbar_show_thumbnail_when_drag_v2".equals(key)) {
            return buildConfig(type,
                    new String[]{"avoidMultiTimeDownload", "threshHold", "scenes"},
                    new Object[]{Boolean.TRUE, Long.valueOf(0L),
                            Arrays.asList("homepage_hot", "homepage_follow", "homepage_friends", "personal_homepage", "others_homepage")});
        }
        return null;
    }

    private static Object buildConfig(Class<?> type, String[] fields, Object[] values) {
        try {
            Object obj = type.getDeclaredConstructor().newInstance();
            int applied = 0;
            for (int i = 0; i < fields.length; i++) {
                try {
                    Field f = type.getDeclaredField(fields[i]);
                    f.setAccessible(true);
                    f.set(obj, values[i]);
                    applied++;
                } catch (Throwable ignored) {}
            }
            // Do not override TikTok's default config with an unpopulated object when fields are obfuscated
            return applied > 0 ? obj : null;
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
