package org.example.tunesfx.synth;

public class Compressor {

    private static final double SAMPLE_RATE = Sintetizador.AudioInfo.SAMPLE_RATE;
    private static final double THRESHOLD_DB = -18.0;
    private static final double RATIO = 4.0;
    private static final double ATTACK_MS = 10.0;
    private static final double RELEASE_MS = 120.0;

    private final double attackCoefficient;
    private final double releaseCoefficient;
    private final double makeupDb;
    private final double makeupGain;

    private double amount = 0.0;
    private double envelope = 0.0;

    public Compressor() {
        attackCoefficient = 1.0 - Math.exp(-1.0 / (ATTACK_MS * 0.001 * SAMPLE_RATE));
        releaseCoefficient = 1.0 - Math.exp(-1.0 / (RELEASE_MS * 0.001 * SAMPLE_RATE));

        // Compensa la reducción de un pico a 0 dBFS, con un poco de margen
        makeupDb = -THRESHOLD_DB * (1.0 - 1.0 / RATIO) - 2.0;
        makeupGain = Math.pow(10.0, makeupDb / 20.0);
    }

    /**
     * 0.0 = compresor desactivado (señal intacta), 1.0 = compresión completa
     */
    public void setAmount(double amount) {
        this.amount = Math.max(0.0, Math.min(1.0, amount));
    }

    public double getAmount() {
        return amount;
    }

    public boolean isEnabled() {
        return amount > 0.001;
    }

    public double process(double sample) {
        if (!isEnabled()) {
            return sample;
        }

        double level = Math.abs(sample);
        double coefficient = level > envelope ? attackCoefficient : releaseCoefficient;
        envelope += (level - envelope) * coefficient;

        double levelDb = 20.0 * Math.log10(Math.max(envelope, 1e-6));
        double overDb = levelDb - THRESHOLD_DB;

        double reductionDb = overDb > 0.0 ? overDb * (1.0 - 1.0 / RATIO) : 0.0;
        double gain = Math.pow(10.0, (makeupDb - reductionDb) / 20.0);

        double compressed = sample * gain;
        // Mezcla en paralelo: conserva los transitorios y suena menos artificial
        return sample + amount * (compressed - sample);
    }

    public void reset() {
        envelope = 0.0;
    }
}
