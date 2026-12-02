package org.example.tunesfx.synth;


public class SubOscillator {

    private static final double SAMPLE_RATE = Sintetizador.AudioInfo.SAMPLE_RATE;
    private static final double MIN_FREQUENCY = 10.0;
    private static final double MAX_FREQUENCY = 4000.0;

    private double phase = 0.0;            // 0.0 .. 1.0
    private double phaseIncrement = 0.0;   // Ciclos por muestra

    public SubOscillator() {
        setFrequency(110.0);
    }

    public void setFrequency(double frequency) {
        double clamped = Math.max(MIN_FREQUENCY, Math.min(MAX_FREQUENCY, frequency));
        phaseIncrement = clamped / SAMPLE_RATE;
    }

    public double getNextSample() {
        double sample = Math.sin(2.0 * Math.PI * phase);

        phase += phaseIncrement;
        if (phase >= 1.0) {
            phase -= 1.0;
        }

        return sample;
    }

    public void reset() {
        phase = 0.0;
    }
}
