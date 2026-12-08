package app.puretok.core;

import android.telephony.SubscriptionManager;
import android.telephony.TelephonyManager;

/**
 * Spoofs SIM/carrier region answers while preserving device UI language.
 */
public final class RegionGuard {

    private RegionGuard() {}

    private static boolean hasRealCard(TelephonyManager tm) {
        if (tm == null) return false;
        try {
            return tm.hasIccCard() || tm.getSimState() == TelephonyManager.SIM_STATE_READY;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static String getSimCountryIso(TelephonyManager tm) {
        String val = PureConfig.isRegionSpoof()
                ? PureConfig.regionIso()
                : (tm == null ? "" : tm.getSimCountryIso());
        return PluginManager.dispatchRegion("sim_country", val);
    }

    public static String getNetworkCountryIso(TelephonyManager tm) {
        String val = PureConfig.isRegionSpoof()
                ? PureConfig.regionIso()
                : (tm == null ? "" : tm.getNetworkCountryIso());
        return PluginManager.dispatchRegion("network_country", val);
    }

    public static String getSimOperator(TelephonyManager tm) {
        String val = PureConfig.isRegionSpoof()
                ? PureConfig.regionMccMnc()
                : (tm == null ? "" : tm.getSimOperator());
        return PluginManager.dispatchRegion("sim_operator", val);
    }

    public static String getNetworkOperator(TelephonyManager tm) {
        String val = PureConfig.isRegionSpoof()
                ? PureConfig.regionMccMnc()
                : (tm == null ? "" : tm.getNetworkOperator());
        return PluginManager.dispatchRegion("network_operator", val);
    }

    public static String getSimOperatorName(TelephonyManager tm) {
        String val = PureConfig.isRegionSpoof()
                ? PureConfig.regionCarrier()
                : (tm == null ? "" : tm.getSimOperatorName());
        return PluginManager.dispatchRegion("sim_operator_name", val);
    }

    public static String getNetworkOperatorName(TelephonyManager tm) {
        String val = PureConfig.isRegionSpoof()
                ? PureConfig.regionCarrier()
                : (tm == null ? "" : tm.getNetworkOperatorName());
        return PluginManager.dispatchRegion("network_operator_name", val);
    }

    public static int getSimState(TelephonyManager tm) {
        if (!PureConfig.isRegionSpoof() || hasRealCard(tm)) {
            return tm == null ? TelephonyManager.SIM_STATE_UNKNOWN : tm.getSimState();
        }
        return TelephonyManager.SIM_STATE_READY;
    }

    public static int getSimState(TelephonyManager tm, int slot) {
        if (!PureConfig.isRegionSpoof() || hasRealCard(tm)) {
            return tm == null ? TelephonyManager.SIM_STATE_UNKNOWN : tm.getSimState(slot);
        }
        return slot == 0 ? TelephonyManager.SIM_STATE_READY : TelephonyManager.SIM_STATE_UNKNOWN;
    }

    public static boolean hasIccCard(TelephonyManager tm) {
        if (!PureConfig.isRegionSpoof() || hasRealCard(tm)) {
            return tm != null && tm.hasIccCard();
        }
        return true;
    }

    public static boolean isNetworkRoaming(TelephonyManager tm) {
        if (!PureConfig.isRegionSpoof()) return tm != null && tm.isNetworkRoaming();
        return false;
    }

    public static int getPhoneCount(TelephonyManager tm) {
        if (!PureConfig.isRegionSpoof() || hasRealCard(tm)) {
            return tm == null ? 0 : tm.getPhoneCount();
        }
        return 1;
    }

    public static int getActiveModemCount(TelephonyManager tm) {
        if (!PureConfig.isRegionSpoof() || hasRealCard(tm)) {
            return tm == null ? 0 : tm.getActiveModemCount();
        }
        return 1;
    }

    public static int getPhoneType(TelephonyManager tm) {
        if (!PureConfig.isRegionSpoof() || hasRealCard(tm)) {
            return tm == null ? TelephonyManager.PHONE_TYPE_NONE : tm.getPhoneType();
        }
        return TelephonyManager.PHONE_TYPE_GSM;
    }

    public static int getActiveSubscriptionInfoCount(SubscriptionManager sm) {
        if (!PureConfig.isRegionSpoof()) return sm == null ? 0 : sm.getActiveSubscriptionInfoCount();
        return 1;
    }

    public static int getDefaultDataSubscriptionId() {
        if (!PureConfig.isRegionSpoof()) return SubscriptionManager.getDefaultDataSubscriptionId();
        return 1;
    }
}
