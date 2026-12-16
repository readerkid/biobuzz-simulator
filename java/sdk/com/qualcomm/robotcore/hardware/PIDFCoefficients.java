package com.qualcomm.robotcore.hardware;

public class PIDFCoefficients {
    public double p, i, d, f;

    public PIDFCoefficients(double p, double i, double d, double f) {
        this.p = p;
        this.i = i;
        this.d = d;
        this.f = f;
    }

    public PIDFCoefficients(PIDFCoefficients coefficients) {
        this(coefficients.p, coefficients.i, coefficients.d, coefficients.f);
    }
}
