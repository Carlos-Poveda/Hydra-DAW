package org.example.tunesfx.synth;

import org.example.tunesfx.audio.Audio;
import org.example.tunesfx.utils.Utils;

import java.util.HashMap;

public class Sintetizador {

    private static final HashMap<Character,Double> KEY_FREQUENCIES = new HashMap<>();
    private boolean shouldGenerate;

    // Componentes
    private Oscilator[] oscillators;
    private WaveViewer waveViewer;
    private Filter filtro;
    private LFO lfo;
    private ADSR adsr = new ADSR();
    private boolean noteIsPressed = false;

    // Estados
    private boolean filtroActivado = false;
    private boolean lfoActivado = false;

    // Variables para Modulación Estable
    private double baseFilterCutoff = 1000.0;
    private double baseFilterResonance = 0.5;
    private double lfoVolumeGain = 1.0; // Multiplicador de volumen (1.0 = normal)
    private double currentBaseFrequency = 440.0;

    // Rangos de Modulación ---
    private static final double LFO_CUTOFF_OCTAVES = 2.0; // ±2 octavas
    private static final double LFO_RESONANCE_RANGE = 0.5;
    private static final double LFO_VOLUME_RANGE = 0.8; // Modula el volumen un 80%
    private static final double LFO_PITCH_RANGE = 12.0; // Modulación máxima de Pitch

    // Suavizado de parámetros 

    private static final double PARAM_SMOOTHING = 0.3;
    private double smoothedCutoff = 1000.0;
    private double smoothedResonance = 0.5;

    // --- Etapa de salida ---
    // Drive: saturación suave que genera armónicos (hace audibles los graves).
    private double driveGain = 1.0;
    private static final double MAX_DRIVE = 10.0;
    // Por encima de este nivel la señal se limita de forma progresiva.
    private static final double SOFT_CLIP_THRESHOLD = 0.8;

    // --- Sub-oscilador y compresor ---
    private final SubOscillator subOscillator = new SubOscillator();
    private final DcBlocker dcBlocker = new DcBlocker();
    private final Compressor compressor = new Compressor();
    private double subLevel = 0.0;
    private int subOctave = -1;

    private int controlCounter = 0;
    private static final int CONTROL_RATE_SAMPLES = 64;

    private Runnable updateCallback;
    // Envolvente de Filtro
    private ADSR filterAdsr = new ADSR();
    private double filterEnvelopeAmount = 0.0; // En Hz (Ej: de -10000 a +10000)

    public ADSR getFilterAdsr() { return filterAdsr; }
    public void setFilterEnvelopeAmount(double amount) { this.filterEnvelopeAmount = amount; }
    public double getFilterEnvelopeAmount() { return filterEnvelopeAmount; }

    // Hilo de Audio
    private final Audio hiloAudio = new Audio(() -> {
        if (!noteIsPressed && adsr.isIdle()) {
            return null;
        }
        short[] s = new short[Audio.BUFFER_SIZE];
        for (int i = 0; i < Audio.BUFFER_SIZE; i++) {
            double d = nextSample();
            s[i] = (short) (Short.MAX_VALUE * d);
        }
        return s;
    });

    static {
        final char[] PIANO_KEYS = "-<zsxdcvgbhnjmq2w3er5t6y7ui9o0p".toCharArray();
        final int STARTING_NOTE = 46;
        for (int i = 0; i < PIANO_KEYS.length; i++) {
            int currentNote = STARTING_NOTE + i;
            KEY_FREQUENCIES.put(PIANO_KEYS[i], Utils.getKeyFrequency(currentNote));
        }
    }

    public Sintetizador(Oscilator[] oscillators, WaveViewer waveViewer) {
        this.oscillators = oscillators;
        this.waveViewer = waveViewer;

        this.filtro = new Filter();
        this.lfo = new LFO();

        this.waveViewer.setOscillators(this.oscillators);
    }

    public void updateWaveviewer() {
        if (updateCallback != null) {
            updateCallback.run();
        }
    }

    public void setUpdateCallback(Runnable callback) {
        this.updateCallback = callback;
    }

    // LÓGICA DE AUDIO PRINCIPAL

    public void setFrequency(double frequency) {
        for (Oscilator osc : oscillators) {
            osc.setKeyFrequency(frequency);
        }
    }

    /**
     * Drive / saturación de salida. 1.0 deja la señal limpia; cuanto más alto,
     * más armónicos y más presencia (especialmente en graves).
     */
    public void setDriveGain(double gain) {
        this.driveGain = Math.max(1.0, Math.min(MAX_DRIVE, gain));
    }

    public double getDriveGain() { return driveGain; }

    /**
     * Nivel del sub-oscilador (0.0 a 1.0). Sigue al primer oscilador, una o
     * dos octavas por debajo.
     */
    public void setSubLevel(double level) {
        this.subLevel = Math.max(0.0, Math.min(1.0, level));
    }

    public double getSubLevel() { return subLevel; }

    /**
     * Octava del sub-oscilador respecto al oscilador principal (-1 o -2).
     */
    public void setSubOctave(int octave) {
        this.subOctave = Math.max(-2, Math.min(-1, octave));
        updateSubFrequency();
    }

    public int getSubOctave() { return subOctave; }

    /**
     * Compresión de salida: 0.0 = desactivada, 1.0 = máxima.
     */
    public void setCompressorAmount(double amount) {
        compressor.setAmount(amount);
    }

    public double getCompressorAmount() { return compressor.getAmount(); }

    private void updateSubFrequency() {
        if (oscillators.length == 0) {
            return;
        }
        double octaveMultiplier = Math.pow(2.0, subOctave);
        subOscillator.setFrequency(oscillators[0].getSoundingFrequency() * octaveMultiplier);
    }

    public double nextSample() {
        double ampEnv = adsr.getNextEnvelope();
        double filterEnv = filterAdsr.getNextEnvelope();

        if (controlCounter++ >= CONTROL_RATE_SAMPLES) {
            controlCounter = 0;

            double lfoModValue = 0.0;

            // Procesar LFO
            boolean lfoActive = lfoActivado && lfo.getTarget() != LFO.Target.NONE;
            if (lfoActive) {
                lfoModValue = lfo.getModulationValue(CONTROL_RATE_SAMPLES);

                switch (lfo.getTarget()) {
                    case OSC_VOLUME:
                        double volMod = lfoModValue * LFO_VOLUME_RANGE;
                        lfoVolumeGain = Math.max(0.0, Math.min(1.0, 1.0 - Math.abs(volMod)));
                        break;
                    case PITCH:
                        double pitchMod = lfoModValue * LFO_PITCH_RANGE;
                        double pitchMultiplier = Math.pow(2.0, pitchMod / 12.0);
                        for (Oscilator osc : oscillators) {
                            osc.setPitchModulation(pitchMultiplier);
                        }
                        break;
                    default: break; 
                }
            } else {
                lfoVolumeGain = 1.0;
            }

            double lfoOctaves = 0.0;
            if (lfoActive && lfo.getTarget() == LFO.Target.FILTER_CUTOFF) {
                lfoOctaves = lfoModValue * LFO_CUTOFF_OCTAVES;
            }
            double finalCutoff = (baseFilterCutoff + (filterEnv * filterEnvelopeAmount))
                    * Math.pow(2.0, lfoOctaves);
            finalCutoff = Math.max(20.0, Math.min(20000.0, finalCutoff));
            smoothedCutoff += (finalCutoff - smoothedCutoff) * PARAM_SMOOTHING;
            filtro.setFrecuenciaCorte(smoothedCutoff);

            // RESONANCIA: modulación + suavizado
            double targetResonance = baseFilterResonance;
            if (lfoActive && lfo.getTarget() == LFO.Target.FILTER_RESONANCE) {
                targetResonance += lfoModValue * LFO_RESONANCE_RANGE;
            }
            targetResonance = Math.max(0.1, Math.min(1.0, targetResonance));
            smoothedResonance += (targetResonance - smoothedResonance) * PARAM_SMOOTHING;
            filtro.setResonancia(smoothedResonance);

            // El sub sigue al primer oscilador, incluido su control Tone
            if (subLevel > 0.0) {
                updateSubFrequency();
            }
        }
        // 3. Mezcla y procesamiento de audio
        double totalSample = 0;
        int activeOscillators = 0;
        for (Oscilator osc : oscillators) {
            totalSample += osc.getNextSample();
            if (!osc.isMuted()) {
                activeOscillators++;
            }
        }
        // Solo se divide entre los osciladores que realmente suenan: silenciar
        // uno no debe bajar el nivel del resto.
        double mix = totalSample / Math.max(1, activeOscillators);

        // SUB: seno una o dos octavas por debajo, con su propio nivel
        if (subLevel > 0.0) {
            mix += subOscillator.getNextSample() * subLevel;
        }

        double muestraMezclada = mix * ampEnv;
        if (lfoActivado && lfo.getTarget() == LFO.Target.OSC_VOLUME) {
            muestraMezclada *= lfoVolumeGain;
        }

        // Quitamos la continua antes de filtrar y comprimir
        muestraMezclada = dcBlocker.process(muestraMezclada);

        if (filtroActivado) {
            muestraMezclada = filtro.procesar(muestraMezclada);
        }

        // DRIVE: saturación suave. Genera armónicos, así que un grave se oye
        // mucho más sin necesidad de subir el pico. La normalización evita que
        // el nivel se dispare al subir el control.
        if (driveGain > 1.0) {
            muestraMezclada = Math.tanh(muestraMezclada * driveGain) / Math.tanh(driveGain);
        }

        // COMPRESOR: sube el nivel medio (RMS) antes de limitar los picos
        muestraMezclada = compressor.process(muestraMezclada);

        if (!Double.isFinite(muestraMezclada)) {
            filtro.reset();
            dcBlocker.reset();
            compressor.reset();
            return 0.0;
        }
        return softClip(muestraMezclada);
    }

    /**
     * Limitador suave: deja pasar la señal intacta por debajo del umbral y la
     * comprime de forma progresiva por encima, evitando los armónicos duros
     * del recorte a ±1.
     */
    private double softClip(double sample) {
        double magnitude = Math.abs(sample);
        if (magnitude <= SOFT_CLIP_THRESHOLD) {
            return sample;
        }

        double excess = (magnitude - SOFT_CLIP_THRESHOLD) / (1.0 - SOFT_CLIP_THRESHOLD);
        double limited = SOFT_CLIP_THRESHOLD + (1.0 - SOFT_CLIP_THRESHOLD) * Math.tanh(excess);
        return Math.copySign(limited, sample);
    }

    public short[] generateSample(int numSamples) {
        for (Oscilator osc : oscillators) osc.resetPhase();
        filtro.reset();
        lfo.reset();
        subOscillator.reset();
        dcBlocker.reset();
        compressor.reset();

        updateSubFrequency();

        adsr.noteOn();
        filterAdsr.noteOn(); 

        short[] s = new short[numSamples];
        for (int i = 0; i < numSamples; i++) {
            double d = nextSample();
            s[i] = (short) (Short.MAX_VALUE * d);
        }
        return s;
    }

    // MANEJO DE TECLADO

    public void onKeyPressed(char keyChar) {
        if (!KEY_FREQUENCIES.containsKey(keyChar)) return;
        currentBaseFrequency = KEY_FREQUENCIES.get(keyChar);
        setFrequency(currentBaseFrequency);
        updateSubFrequency();
        noteIsPressed = true;

        adsr.noteOn();
        filterAdsr.noteOn();

        if (hiloAudio.isInitialized() && !hiloAudio.isRunning()) {
            hiloAudio.triggerPlayBack();
        }
    }

    public void onKeyReleased() {
        noteIsPressed = false;
        adsr.noteOff();
        filterAdsr.noteOff(); 
    }

    public ADSR getAdsr() { return adsr; }


    public Oscilator[] getOscillatorsFX() { return oscillators; }
    public WaveViewer getWaveViewerFX() { return waveViewer; }

    // FILTRO
    public void setFiltroActivado(boolean activado) {
        this.filtroActivado = activado;

        filtro.reset();
    }
    public boolean isFiltroActivado() { return filtroActivado; }

    public void setTipoFiltro(Filter.Tipo tipo) {
        filtro.setTipo(tipo);
        filtro.reset();
    }
    public Filter.Tipo getTipoFiltro() { return filtro.getTipo(); }

    public void setFrecuenciaCorteFiltro(double frecuencia) {
        this.baseFilterCutoff = frecuencia;
        if (!lfoActivado || lfo.getTarget() != LFO.Target.FILTER_CUTOFF) {
            smoothedCutoff = Math.max(20.0, Math.min(20000.0, frecuencia));
            filtro.setFrecuenciaCorte(smoothedCutoff);
        }
    }
    public double getFrecuenciaCorteFiltro() { return baseFilterCutoff; } 

    public void setResonanciaFiltro(double resonancia) {
        this.baseFilterResonance = resonancia; // Guardamos la base
        if (!lfoActivado || lfo.getTarget() != LFO.Target.FILTER_RESONANCE) {
            smoothedResonance = Math.max(0.1, Math.min(1.0, resonancia));
            filtro.setResonancia(smoothedResonance);
        }
    }
    public double getResonanciaFiltro() { return baseFilterResonance; } 

    // LFO
    public void setLFOActivado(boolean activado) {
        this.lfoActivado = activado;
        if (!activado) {
            lfo.reset();

            lfoVolumeGain = 1.0;

            setFrequency(currentBaseFrequency);
        }
    }

    public boolean isLFOActivado() { return lfoActivado; }

    public void setLFWaveform(LFO.Waveform waveform) { lfo.setWaveform(waveform); }
    public LFO.Waveform getLFWaveform() { return lfo.getWaveform(); }

    public void setLFORate(double rate) { lfo.setRate(rate); }
    public double getLFORate() { return lfo.getRate(); }

    public void setLFOAmount(double amount) { lfo.setAmount(amount); }
    public double getLFOAmount() { return lfo.getAmount(); }

    public void setLFOTarget(LFO.Target target) {

        if (lfoActivado) {
            lfoVolumeGain = 1.0;

            setFrequency(currentBaseFrequency);
        }
        lfo.setTarget(target);
    }

    public LFO.Target getLFOTarget() { return lfo.getTarget(); }

    // Info interna
    public static class AudioInfo {
        public static final int SAMPLE_RATE = 44100;
    }
}
