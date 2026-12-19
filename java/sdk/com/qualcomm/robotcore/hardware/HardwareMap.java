package com.qualcomm.robotcore.hardware;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import sim.Runtime;

public class HardwareMap {
    public final Map<String, Object> devices = new LinkedHashMap<>();
    public final DeviceMapping<DcMotor> dcMotor = new DeviceMapping<>(DcMotor.class);
    public final DeviceMapping<Servo> servo = new DeviceMapping<>(Servo.class);
    public final DeviceMapping<CRServo> crservo = new DeviceMapping<>(CRServo.class);
    private final Set<String> configuredNames = new LinkedHashSet<>();

    public void setConfiguredNames(Collection<String> names) {
        configuredNames.clear();
        configuredNames.addAll(names);
    }

    public <T> T get(Class<? extends T> deviceType, String name) {
        boolean created = !devices.containsKey(name);
        Object device = devices.computeIfAbsent(name, key -> create(deviceType, key));
        if (created && device instanceof SimDcMotor motor) {
            Runtime runtime = Runtime.current();
            if (runtime != null) runtime.configureMotor(name, motor);
        }
        if (!deviceType.isInstance(device)) {
            throw new IllegalArgumentException("Hardware name " + name + " already refers to "
                    + device.getClass().getSimpleName() + ", not " + deviceType.getSimpleName());
        }
        return deviceType.cast(device);
    }

    public <T> T tryGet(Class<? extends T> deviceType, String name) {
        if (!devices.containsKey(name)) {
            if (!configuredNames.isEmpty() && !configuredNames.contains(name)) return null;
            Object created = create(deviceType, name);
            devices.put(name, created);
            if (created instanceof SimDcMotor motor) {
                Runtime runtime = Runtime.current();
                if (runtime != null) runtime.configureMotor(name, motor);
            }
        }
        Object device = devices.get(name);
        if (!deviceType.isInstance(device)) {
            throw new IllegalArgumentException("Hardware name " + name + " already refers to "
                    + device.getClass().getSimpleName() + ", not " + deviceType.getSimpleName());
        }
        return deviceType.cast(device);
    }

    private static Object create(Class<?> deviceType, String name) {
        Class<?> implementation = deviceType;
        if (deviceType == DcMotor.class || deviceType == DcMotorEx.class) {
            implementation = SimDcMotor.class;
        } else if (deviceType == Servo.class) {
            implementation = ServoImplEx.class;
        }
        try {
            try {
                return implementation.getConstructor(String.class).newInstance(name);
            } catch (NoSuchMethodException missingNamedConstructor) {
                return implementation.getConstructor().newInstance();
            }
        } catch (ReflectiveOperationException error) {
            throw new IllegalArgumentException("Cannot construct simulated "
                    + deviceType.getSimpleName() + " named " + name, error);
        }
    }

    public final class DeviceMapping<T> {
        private final Class<T> type;

        private DeviceMapping(Class<T> type) {
            this.type = type;
        }

        public T get(String name) {
            return HardwareMap.this.get(type, name);
        }
    }
}
