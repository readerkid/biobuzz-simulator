package com.qualcomm.robotcore.hardware;

public class ServoImplEx extends Servo {
    private boolean pwmEnabled = true;

    public void setPwmEnable() {
        pwmEnabled = true;
    }

    public void setPwmDisable() {
        pwmEnabled = false;
    }

    public boolean isPwmEnabled() {
        return pwmEnabled;
    }

    @Override
    public void setPosition(double position) {
        super.setPosition(position);
        setPwmEnable();
    }
}
