package app.puretok.core;

import android.hardware.Sensor;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Handler;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Blocks motion/environment sensors (accelerometer, gyroscope, magnetometer, etc.)
 * to stop hidden telemetry/fingerprinting and reduce sensor-hub battery drain.
 */
public final class SensorGuard {

    private static volatile boolean inCameraScreen = false;

    private SensorGuard() {}

    public static void setCameraScreen(boolean active) {
        inCameraScreen = active;
    }

    public static boolean isBlockedSensorType(int type) {
        if (!PureConfig.isSensorsBlocked()) return false;
        if (inCameraScreen && PureConfig.isSensorsAllowedInCamera()) return false;
        switch (type) {
            case Sensor.TYPE_ACCELEROMETER:
            case Sensor.TYPE_MAGNETIC_FIELD:
            case Sensor.TYPE_ORIENTATION:
            case Sensor.TYPE_GYROSCOPE:
            case Sensor.TYPE_GRAVITY:
            case Sensor.TYPE_LINEAR_ACCELERATION:
            case Sensor.TYPE_ROTATION_VECTOR:
            case Sensor.TYPE_MAGNETIC_FIELD_UNCALIBRATED:
            case Sensor.TYPE_GAME_ROTATION_VECTOR:
            case Sensor.TYPE_GYROSCOPE_UNCALIBRATED:
            case Sensor.TYPE_SIGNIFICANT_MOTION:
            case Sensor.TYPE_STEP_DETECTOR:
            case Sensor.TYPE_STEP_COUNTER:
            case Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR:
            case Sensor.TYPE_ACCELEROMETER_UNCALIBRATED:
                return true;
            default:
                return false;
        }
    }

    private static boolean allow(int type, String method) {
        if (isBlockedSensorType(type)) {
            return false;
        }
        return PluginManager.dispatchSensorRequest(type, method);
    }

    public static Sensor getDefaultSensor(SensorManager sm, int type) {
        if (sm == null || !allow(type, "getDefaultSensor")) return null;
        return sm.getDefaultSensor(type);
    }

    public static Sensor getDefaultSensor(SensorManager sm, int type, boolean wakeUp) {
        if (sm == null || !allow(type, "getDefaultSensorWake")) return null;
        return sm.getDefaultSensor(type, wakeUp);
    }

    public static List<Sensor> getSensorList(SensorManager sm, int type) {
        if (sm == null) return Collections.emptyList();
        if (!PureConfig.isSensorsBlocked() || (inCameraScreen && PureConfig.isSensorsAllowedInCamera())) {
            return sm.getSensorList(type);
        }
        if (type != Sensor.TYPE_ALL && !allow(type, "getSensorList")) {
            return Collections.emptyList();
        }
        List<Sensor> orig = sm.getSensorList(type);
        List<Sensor> filtered = new ArrayList<Sensor>(orig.size());
        for (Sensor s : orig) {
            if (!isBlockedSensorType(s.getType())) filtered.add(s);
        }
        return filtered;
    }

    public static boolean registerListener(SensorManager sm, SensorEventListener listener, Sensor sensor, int rate) {
        if (sm == null || sensor == null || !allow(sensor.getType(), "registerListener3")) return false;
        return sm.registerListener(listener, sensor, rate);
    }

    public static boolean registerListener(SensorManager sm, SensorEventListener listener, Sensor sensor, int rate, Handler handler) {
        if (sm == null || sensor == null || !allow(sensor.getType(), "registerListener4h")) return false;
        return sm.registerListener(listener, sensor, rate, handler);
    }

    public static boolean registerListener(SensorManager sm, SensorEventListener listener, Sensor sensor, int rate, int maxReportLatencyUs) {
        if (sm == null || sensor == null || !allow(sensor.getType(), "registerListener4i")) return false;
        return sm.registerListener(listener, sensor, rate, maxReportLatencyUs);
    }

    public static boolean registerListener(SensorManager sm, SensorEventListener listener, Sensor sensor, int rate, int maxReportLatencyUs, Handler handler) {
        if (sm == null || sensor == null || !allow(sensor.getType(), "registerListener5")) return false;
        return sm.registerListener(listener, sensor, rate, maxReportLatencyUs, handler);
    }
}
