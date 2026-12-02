package org.example.tunesfx.synth;

public class DcBlocker {

    private static final double COEFFICIENT = 0.999;

    private double lastInput = 0.0;
    private double lastOutput = 0.0;

    public double process(double sample) {
        double output = sample - lastInput + COEFFICIENT * lastOutput;

        if (!Double.isFinite(output)) {
            reset();
            return 0.0;
        }

        lastInput = sample;
        lastOutput = output;
        return output;
    }

    public void reset() {
        lastInput = 0.0;
        lastOutput = 0.0;
    }
}
