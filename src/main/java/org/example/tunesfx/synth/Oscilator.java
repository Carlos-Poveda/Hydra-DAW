package org.example.tunesfx.synth;

import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.Slider;
import javafx.scene.layout.HBox;
import javafx.scene.Cursor;
import javafx.scene.control.CheckBox;

import java.io.IOException;
import java.util.Arrays;

public class Oscilator extends HBox {

    private WaveTable waveTable = WaveTable.Sine;

    // --- LÓGICA UNISON ---
    private static final int MAX_VOICES = 7;
    private int activeVoices = 1;
    private double detuneAmount = 0.0; // 0.0 a 0.5 (aprox medio semitono)

    // Usamos double para mayor precisión en la afinación (microtonalidad para unison)
    private double[] voiceIndices = new double[MAX_VOICES];
    private double[] voiceStepSizes = new double[MAX_VOICES];

    private double keyFrequency;
    private double pitchModulation = 1.0; // Multiplicador del LFO de pitch
    private int toneOffset;
    private int volume = 100;

    // --- Key tracking: compensa la pérdida de percepción en notas graves ---
    // La ganancia sube a medida que la nota suena más grave. Se calcula sobre
    // la frecuencia real (incluyendo el control Tone), no sobre la tecla.
    private static final double KEY_TRACK_REFERENCE_HZ = 220.0;
    private static final double MAX_KEY_TRACK_DB = 18.0;
    private double keyTrackDbPerOctave = 2.0;
    private double keyTrackGain = 1.0;

    // UI Interactiva
    private double lastMouseY = -1;
    private double lastMouseYVolume = -1;
    private Runnable updateCallback;
    private static final int TONE_OFFSET_LIMIT = 400;

    @FXML private ComboBox<WaveTable> waveFormComboBox;
    @FXML private Label toneValueLabel;
    @FXML private Label volumeParameter;

    // Nuevos controles FXML
    @FXML private Slider unisonVoicesSlider;
    @FXML private Slider unisonDetuneSlider;
    @FXML private CheckBox muteCheckBox;

    // Mute flag para silenciar la voz de este oscilador individual
    private boolean muted = false;

    public Oscilator() {
        FXMLLoader fxmlLoader = new FXMLLoader(getClass().getResource("/org/example/tunesfx/Oscilador.fxml"));
        fxmlLoader.setRoot(this);
        fxmlLoader.setController(this);
        try { fxmlLoader.load(); } catch (IOException exception) { throw new RuntimeException(exception); }

        inicializarOscilador();
    }

    @FXML
    private void initialize() {
        waveFormComboBox.setItems(FXCollections.observableArrayList(WaveTable.values()));
        waveFormComboBox.setValue(WaveTable.Sine);

        waveFormComboBox.setOnAction(e -> {
            waveTable = waveFormComboBox.getValue();
            if (updateCallback != null) updateCallback.run();
        });

        // --- Configuración Unison UI ---
        unisonVoicesSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            this.activeVoices = newVal.intValue();
            recalculateVoices(); // Recalcular frecuencias al cambiar voces
        });

        unisonDetuneSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            this.detuneAmount = newVal.doubleValue();
            recalculateVoices(); // Recalcular frecuencias al cambiar detune
        });

        // --- Configuración Tone y Volumen (Tu código original intacto) ---
        setupMouseControl(toneValueLabel, (change) -> {
            toneOffset += change;
            if (toneOffset > TONE_OFFSET_LIMIT) toneOffset = TONE_OFFSET_LIMIT;
            else if (toneOffset < -TONE_OFFSET_LIMIT) toneOffset = -TONE_OFFSET_LIMIT;
            recalculateVoices(); // Importante recalcular al cambiar tono
            toneValueLabel.setText("x" + String.format("%.2f", getToneOffset()));
        }, 4);

        setupMouseControl(volumeParameter, (change) -> {
            // Arrastrar el volumen de un oscilador muteado lo desmutea y
            // empieza desde 0 (el mute ya puso el volumen a 0).
            if (muted) {
                muteCheckBox.setSelected(false);
            }
            volume += change;
            if (volume > 100) volume = 100; else if (volume < 0) volume = 0;
            updateVolumeLabel();
        }, 3);
        // Mute binding (nuevo) para este Oscillator
        if (muteCheckBox != null) {
            // Cargar los estilos solo en este control para no cambiar el resto
            // de la ventana del sintetizador.
            muteCheckBox.getStylesheets().add(
                    getClass().getResource("/org/example/tunesfx/styles.css").toExternalForm()
            );
            muteCheckBox.selectedProperty().addListener((obs, oldVal, newVal) -> {
                setMuted(newVal);
                updateVolumeLabel();
                if (updateCallback != null) updateCallback.run();
            });
        }
    }

    // La etiqueta muestra el volumen efectivo: 0% mientras está muteado
    private void updateVolumeLabel() {
        volumeParameter.setText(" " + (muted ? 0 : volume) + "%");
    }

    // Helper para no repetir código de mouse
    private void setupMouseControl(Label label, java.util.function.Consumer<Integer> action, int sensitivity) {
        label.setOnMousePressed(e -> { lastMouseY = e.getScreenY(); setCursor(Cursor.NONE); });
        label.setOnMouseReleased(e -> { setCursor(Cursor.DEFAULT); lastMouseY = -1; });
        label.setOnMouseDragged(e -> {
            if (lastMouseY == -1) { lastMouseY = e.getScreenY(); return; }
            double deltaY = e.getScreenY() - lastMouseY;
            int change = (int)(-deltaY / sensitivity);
            if (change != 0) {
                action.accept(change);
                lastMouseY = e.getScreenY();
                if (updateCallback != null) updateCallback.run();
            }
        });
    }

    private void inicializarOscilador() {
        keyFrequency = 440.0;
        toneOffset = 0;
        Arrays.fill(voiceIndices, 0.0);
        recalculateVoices();
    }

    public void setMuted(boolean muted) {
        this.muted = muted;
        // Al mutear se olvida el volumen anterior: al desmutear se empieza
        // desde 0 y se sube arrastrando.
        if (muted) {
            this.volume = 0;
        }
    }
    public boolean isMuted() {
        return muted;
    }

    public void resetPhase() {
        // Reiniciamos todas las voces a fase 0
        Arrays.fill(voiceIndices, 0.0);
    }

    public double getNextSample() {
        // Si este oscilador está silenciado, no emite señal
        if (muted) return 0.0;
        double totalSample = 0;
        float[] table = waveTable.getSamples();
        int tableSize = WaveTable.SIZE;

        for (int i = 0; i < activeVoices; i++) {
            // Obtenemos el índice actual (casteamos a int para leer el array)
            int index = (int) voiceIndices[i];

            // Sumamos la muestra
            totalSample += table[index];

            // Avanzamos el índice de esta voz específica
            voiceIndices[i] += voiceStepSizes[i];

            // Loop de la tabla (Wrap around)
            if (voiceIndices[i] >= tableSize) {
                voiceIndices[i] -= tableSize;
            }
        }

        // Normalización: las voces del unison están desafinadas entre sí, así
        // que suman energía de forma incoherente. Dividir por la raíz del
        // número de voces mantiene la energía estable sin comerse el unison.
        double divisor = Math.sqrt(activeVoices > 0 ? activeVoices : 1);
        double normalizedSample = totalSample / divisor;

        return normalizedSample * getVolumenMultiplier() * keyTrackGain;
    }

    public void setKeyFrequency(double frequency) {
        this.keyFrequency = frequency;
        // Al fijar una nota nueva, la modulación de pitch vuelve a su base
        this.pitchModulation = 1.0;
        recalculateVoices();
    }

    /**
     * Modulación de pitch del LFO. Se aplica encima de la nota, sin alterar
     * la compensación de graves (que depende de la nota real).
     */
    public void setPitchModulation(double multiplier) {
        this.pitchModulation = multiplier;
        recalculateVoices();
    }

    /**
     * Calcula los pasos (velocidad) de cada voz del Unison
     */
    private void recalculateVoices() {
        double baseRate = (double) WaveTable.SIZE / Sintetizador.AudioInfo.SAMPLE_RATE;
        double baseFreqWithTone = keyFrequency * Math.pow(2, getToneOffset());

        // La compensación de graves depende de la frecuencia que suena de
        // verdad, así que se recalcula aquí junto con el resto de la voz.
        updateKeyTrackGain(baseFreqWithTone);

        double soundingFreq = baseFreqWithTone * pitchModulation;

        // Si solo hay 1 voz, es la frecuencia pura
        if (activeVoices == 1) {
            voiceStepSizes[0] = soundingFreq * baseRate;
            return;
        }

        // Si hay Unison, distribuimos las voces alrededor de la frecuencia central
        for (int i = 0; i < activeVoices; i++) {
            // Calculamos un factor de "spread" entre -1.0 y 1.0
            // Ej con 3 voces: -1.0, 0.0, 1.0
            double spread = -1.0 + (2.0 * i / (activeVoices - 1));

            // Aplicamos el detune.
            // spread * detuneAmount es cuántos semitonos desafinamos
            double detuneMultiplier = Math.pow(2, (spread * detuneAmount) / 12.0); // Dividido por 12 para que sea sutil

            double detunedFreq = soundingFreq * detuneMultiplier;
            voiceStepSizes[i] = detunedFreq * baseRate;
        }
    }

    // --- Getters y Setters ---

    public void setUpdateCallback(Runnable updateCallback) { this.updateCallback = updateCallback; }
    private double getVolumenMultiplier() { return volume / 100.0; }
    private double getToneOffset() { return toneOffset / 100d; }

    /**
     * Frecuencia que está sonando de verdad, incluyendo el control Tone y la
     * modulación del LFO. La usa el sub-oscilador para seguirlas.
     */
    public double getSoundingFrequency() {
        return keyFrequency * Math.pow(2, getToneOffset()) * pitchModulation;
    }

    /**
     * Ajusta cuántos dB se compensan por cada octava que la nota baja de 220 Hz.
     * 0.0 desactiva la compensación.
     */
    public void setKeyTrackDbPerOctave(double dbPerOctave) {
        this.keyTrackDbPerOctave = Math.max(0.0, Math.min(6.0, dbPerOctave));
        recalculateVoices();
    }

    public double getKeyTrackDbPerOctave() { return keyTrackDbPerOctave; }

    private void updateKeyTrackGain(double soundingFrequency) {
        if (keyTrackDbPerOctave <= 0.0 || soundingFrequency <= 0.0) {
            keyTrackGain = 1.0;
            return;
        }

        double octavesBelow = Math.log(KEY_TRACK_REFERENCE_HZ / soundingFrequency) / Math.log(2.0);
        double gainDb = Math.min(MAX_KEY_TRACK_DB, Math.max(0.0, octavesBelow) * keyTrackDbPerOctave);
        keyTrackGain = Math.pow(10.0, gainDb / 20.0);
    }

    // Para la visualización gráfica (simplificada, solo muestra la voz central o suma)
    public double[] getSampleWaveform(int numSamples) {
        // Para dibujar, usamos una lógica simplificada para no sobrecargar la UI
        double[] samples = new double[numSamples];
        double frequency = 1.0 / (numSamples / (double) Sintetizador.AudioInfo.SAMPLE_RATE) * 3.0;
        double idx = 0;
        double step = (WaveTable.SIZE * (frequency * Math.pow(2, getToneOffset())) / Sintetizador.AudioInfo.SAMPLE_RATE);

        for (int i = 0; i < numSamples; i++) {
            samples[i] = waveTable.getSamples()[(int)idx % WaveTable.SIZE] * getVolumenMultiplier();
            idx += step;
        }
        return samples;
    }
}
