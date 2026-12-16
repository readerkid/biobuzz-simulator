package com.qualcomm.robotcore.hardware;

import java.util.LinkedHashMap;
import java.util.Map;

public class HardwareMap {
    public final Map<String, Object> devices = new LinkedHashMap<>();
    public final DeviceMapping<DcMotor> dcMotor = new DeviceMapping<>(DcMotor.class);
    public final DeviceMapping<Servo> servo = new DeviceMapping<>(Servo.class);
    public final DeviceMapping<CRServo> crservo = new DeviceMapping<>(CRServo.class);

    public <T> T get(Class<? extends T> deviceType, String name) {
        Object device = devices.computeIfAbsent(name, key -> create(deviceType, key));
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
