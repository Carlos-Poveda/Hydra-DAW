package org.example.tunesfx.controller;

import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.Pane;
import javafx.scene.layout.StackPane;
import javafx.collections.FXCollections;
import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory;
import org.example.tunesfx.synth.Filter;
import org.example.tunesfx.synth.Oscilator;
import org.example.tunesfx.synth.Sintetizador;
import org.example.tunesfx.synth.WaveViewer;
import org.example.tunesfx.audio.Sample;
import org.example.tunesfx.audio.SampleBank;
import javafx.scene.control.*;
import javafx.util.StringConverter;
import org.example.tunesfx.synth.LFO;

public class SintetizadorController {
    @FXML private Slider filterEnvAmountSlider;
    @FXML private Slider filterEnvAttackSlider;
    @FXML private Slider filterEnvDecaySlider;
    @FXML private Slider filterEnvSustainSlider;
    @FXML private Slider filterEnvReleaseSlider;
    @FXML private Slider adsrAttackSlider;
    @FXML private Slider adsrDecaySlider;
    @FXML private Slider adsrSustainSlider;
    @FXML private Slider adsrReleaseSlider;
    @FXML private Pane rootPane;
    @FXML private Spinner<Double> sampleLengthSpinner;
    @FXML private Button guardarSample;
    @FXML private Button helpButton;
    @FXML private StackPane tutorialOverlay;
    @FXML private Button closeTutorialButton;
    @FXML private Oscilator oscilador1;
    @FXML private Oscilator oscilador2;
    @FXML private Oscilator oscilador3;
    @FXML private Oscilator oscilador4;
    @FXML private Oscilator oscilador5;
    @FXML private WaveViewer waveViewer;
    @FXML private ComboBox<Filter.Tipo> filterTypeCombo;
    @FXML private Slider filterCutoffSlider;
    @FXML private Slider filterResonanceSlider;
    @FXML private ToggleButton filterToggleButton;
    @FXML private Label filterCutoffLabel;
    @FXML private Label filterResonanceLabel;
    @FXML private ComboBox<LFO.Waveform> lfoWaveformCombo;
    @FXML private ComboBox<LFO.Target> lfoTargetCombo;
    @FXML private Slider lfoRateSlider;
    @FXML private Slider lfoAmountSlider;
    @FXML private ToggleButton lfoToggleButton;
    @FXML private Label lfoRateLabel;
    @FXML private Label lfoAmountLabel;
    @FXML private Slider keyTrackSlider;
    @FXML private Label keyTrackLabel;
    @FXML private Slider driveSlider;
    @FXML private Label driveLabel;
    @FXML private Slider subLevelSlider;
    @FXML private Label subLevelLabel;
    @FXML private Slider compSlider;
    @FXML private Label compLabel;
    @FXML private ComboBox<Integer> subOctaveCombo;

    private Oscilator[] oscillators;
    private Sintetizador logic;
    @FXML
    public void initialize() {
        guardarSample.setText("Save sample");
        guardarSample.setOnAction(e -> handleSaveSample());
        helpButton.setOnAction(e -> showTutorial());
        closeTutorialButton.setOnAction(e -> hideTutorial());
        tutorialOverlay.setOnMouseClicked(e -> {
            if (e.getTarget() == tutorialOverlay) {
                hideTutorial();
            }
        });

        // Anclar el botón y el overlay al tamaño real de la ventana, que puede
        // ser menor que el tamaño preferido por la barra de título y la pantalla.
        helpButton.translateYProperty().bind(
                rootPane.heightProperty().subtract(helpButton.heightProperty()).subtract(5));
        tutorialOverlay.prefWidthProperty().bind(rootPane.widthProperty());
        tutorialOverlay.prefHeightProperty().bind(rootPane.heightProperty());
        oscillators = new Oscilator[] {
                oscilador1, oscilador2, oscilador3, oscilador4, oscilador5
        };
// 1. Crear la instancia de la lógica del sintetizador
        
        logic = new Sintetizador(oscillators, waveViewer);
// 2. Configurar los callbacks

        logic.setUpdateCallback(waveViewer::draw);
        for (Oscilator osc : oscillators) {
            osc.setUpdateCallback(logic::updateWaveviewer);
        }
        
// Mín: 0.1s, Máx: 10.0s, Valor inicial: 1.0s, Incremento: 0.1s
        
        SpinnerValueFactory<Double> valueFactory =
                new SpinnerValueFactory.DoubleSpinnerValueFactory(0.1, 10.0, 1.0, 0.1);
        
// Para pillar el foco del spinner
        
        rootPane.setFocusTraversable(true);
        rootPane.setOnMouseClicked(e -> {
            rootPane.requestFocus();
            e.consume();
        });
        sampleLengthSpinner.setValueFactory(valueFactory);
        guardarSample.setOnAction(e -> handleSaveSample());
        configurarFiltro();
        configurarLFO();
        configurarADSR();
        configurarFilterADSR();
        configurarOutput();
    }

    private void configurarADSR() {
        var adsr = logic.getAdsr();

        adsrSustainSlider.setValue(adsrSustainSlider.getMax());
        adsr.setSustainLevel(adsrSustainSlider.getValue());
        
        adsrAttackSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            adsr.setAttackTime(newVal.doubleValue());
        });

        adsrDecaySlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            adsr.setDecayTime(newVal.doubleValue());
        });

        adsrSustainSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            adsr.setSustainLevel(newVal.doubleValue());
        });

        adsrReleaseSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            adsr.setReleaseTime(newVal.doubleValue());
        });
    }

    private void configurarLFO() {
// Configurar ComboBox de waveform y target
        lfoWaveformCombo.setItems(FXCollections.observableArrayList(LFO.Waveform.values()));
        lfoWaveformCombo.setValue(LFO.Waveform.SINE);
        lfoTargetCombo.setItems(FXCollections.observableArrayList(LFO.Target.values()));
        lfoTargetCombo.setValue(LFO.Target.FILTER_CUTOFF);

// Configurar sliders
        lfoRateSlider.setMin(0.1);
        lfoRateSlider.setMax(20.0);
        lfoRateSlider.setValue(1.0);
        lfoRateSlider.setShowTickLabels(true);
        lfoRateSlider.setShowTickMarks(true);
        lfoAmountSlider.setMin(0.0);
        lfoAmountSlider.setMax(1.0);
        lfoAmountSlider.setValue(0.5);
        lfoAmountSlider.setShowTickLabels(true);
        lfoAmountSlider.setShowTickMarks(true);
// Actualizar labels
        actualizarLabelsLFO();
// Listeners
        lfoWaveformCombo.valueProperty().addListener((obs, oldVal, newVal) -> {
            logic.setLFWaveform(newVal);
        });
        lfoTargetCombo.valueProperty().addListener((obs, oldVal, newVal) -> {
            logic.setLFOTarget(newVal);
            lfoToggleButton.setSelected(newVal != LFO.Target.NONE);
            logic.setLFOActivado(newVal != LFO.Target.NONE);
        });

        lfoRateSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            logic.setLFORate(newVal.doubleValue());
            actualizarLabelsLFO();
        });

        lfoAmountSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            logic.setLFOAmount(newVal.doubleValue());
            actualizarLabelsLFO();
        });

        lfoToggleButton.selectedProperty().addListener((obs, oldVal, newVal) -> {
            if (newVal && lfoTargetCombo.getValue() == LFO.Target.NONE) {
                lfoTargetCombo.setValue(LFO.Target.FILTER_CUTOFF);
            } else if (!newVal) {
                lfoTargetCombo.setValue(LFO.Target.NONE);
            }
            logic.setLFOActivado(newVal);
        });
    }

    private void actualizarLabelsLFO() {
        lfoRateLabel.setText(String.format("%.1f Hz", lfoRateSlider.getValue()));
        lfoAmountLabel.setText(String.format("%.2f", lfoAmountSlider.getValue()));
    }

    private void configurarFiltro() {
// Configurar ComboBox de tipos de filtro
        filterTypeCombo.setItems(FXCollections.observableArrayList(Filter.Tipo.values()));
        filterTypeCombo.setValue(Filter.Tipo.OFF);
// Configurar sliders
        filterCutoffSlider.setMin(20);
        filterCutoffSlider.setMax(20000);
        filterCutoffSlider.setValue(1000);
        filterCutoffSlider.setShowTickLabels(true);
        filterCutoffSlider.setShowTickMarks(true);
        filterResonanceSlider.setMin(0.1);
        filterResonanceSlider.setMax(1.0);
        filterResonanceSlider.setValue(0.5);
        filterResonanceSlider.setShowTickLabels(true);
        filterResonanceSlider.setShowTickMarks(true);
// Actualizar labels iniciales
        actualizarLabelsFiltro();
// Listeners para los controles del filtro
        filterTypeCombo.valueProperty().addListener((obs, oldVal, newVal) -> {
            logic.setTipoFiltro(newVal);

            if (newVal != Filter.Tipo.OFF) {
// Obtener los valores actuales del filtro y actualizar los sliders
                filterCutoffSlider.setValue(logic.getFrecuenciaCorteFiltro());
                filterResonanceSlider.setValue(logic.getResonanciaFiltro());
            }

// Sincronizar el toggle button con el tipo de filtro
            filterToggleButton.setSelected(newVal != Filter.Tipo.OFF);
            logic.setFiltroActivado(newVal != Filter.Tipo.OFF);

// Actualizar los labels
            actualizarLabelsFiltro();
        });

        filterCutoffSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            logic.setFrecuenciaCorteFiltro(newVal.doubleValue());
            actualizarLabelsFiltro();
        });

        filterResonanceSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            logic.setResonanciaFiltro(newVal.doubleValue());
            actualizarLabelsFiltro();
        });

        filterToggleButton.selectedProperty().addListener((obs, oldVal, newVal) -> {
            if (newVal && filterTypeCombo.getValue() == Filter.Tipo.OFF) {
                filterTypeCombo.setValue(Filter.Tipo.LOW_PASS);
            }
            else if (!newVal) {
                filterTypeCombo.setValue(Filter.Tipo.OFF);
            }
            logic.setFiltroActivado(newVal);
        });
    }

    private void configurarFilterADSR() {
        var filterAdsr = logic.getFilterAdsr();

        filterEnvAmountSlider.setMin(-10000);
        filterEnvAmountSlider.setMax(10000);
        filterEnvAmountSlider.setValue(0); 
        filterEnvAmountSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            logic.setFilterEnvelopeAmount(newVal.doubleValue());
        });

        // Sliders de tiempo y nivel del ADSR
        filterEnvAttackSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            filterAdsr.setAttackTime(newVal.doubleValue());
        });
        filterEnvDecaySlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            filterAdsr.setDecayTime(newVal.doubleValue());
        });
        filterEnvSustainSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            filterAdsr.setSustainLevel(newVal.doubleValue());
        });
        filterEnvReleaseSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            filterAdsr.setReleaseTime(newVal.doubleValue());
        });
    }

    private void configurarOutput() {
        keyTrackSlider.setMin(0.0);
        keyTrackSlider.setMax(6.0);
        keyTrackSlider.setValue(2.0);

        driveSlider.setMin(1.0);
        driveSlider.setMax(10.0);
        driveSlider.setValue(1.0);

        subLevelSlider.setMin(0.0);
        subLevelSlider.setMax(100.0);
        subLevelSlider.setValue(0.0);

        compSlider.setMin(0.0);
        compSlider.setMax(100.0);
        compSlider.setValue(0.0);

        subOctaveCombo.setConverter(new StringConverter<Integer>() {
            @Override
            public String toString(Integer value) {
                // "-1 oct" se lee de un vistazo; con "-1" a secas la celda
                // quedaba tan estrecha que JavaFX lo cortaba con "..."
                return value == null ? "" : value + " oct";
            }

            @Override
            public Integer fromString(String text) {
                return text != null && text.startsWith("-2") ? -2 : -1;
            }
        });
        subOctaveCombo.setItems(FXCollections.observableArrayList(-1, -2));
        subOctaveCombo.setValue(-1);

        // Aplicar los valores iniciales
        applyKeyTrack(keyTrackSlider.getValue());
        logic.setDriveGain(driveSlider.getValue());
        logic.setSubLevel(subLevelSlider.getValue() / 100.0);
        logic.setSubOctave(subOctaveCombo.getValue());
        logic.setCompressorAmount(compSlider.getValue() / 100.0);
        updateOutputLabels();

        keyTrackSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            applyKeyTrack(newVal.doubleValue());
            updateOutputLabels();
        });

        driveSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            logic.setDriveGain(newVal.doubleValue());
            updateOutputLabels();
        });

        subLevelSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            logic.setSubLevel(newVal.doubleValue() / 100.0);
            updateOutputLabels();
        });

        compSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            logic.setCompressorAmount(newVal.doubleValue() / 100.0);
            updateOutputLabels();
        });

        subOctaveCombo.valueProperty().addListener((obs, oldVal, newVal) -> {
            if (newVal != null) {
                logic.setSubOctave(newVal);
            }
        });
    }

    private void applyKeyTrack(double dbPerOctave) {
        for (Oscilator osc : oscillators) {
            osc.setKeyTrackDbPerOctave(dbPerOctave);
        }
    }

    private void updateOutputLabels() {
        keyTrackLabel.setText(String.format("%.1f", keyTrackSlider.getValue()));
        driveLabel.setText(String.format("x%.1f", driveSlider.getValue()));
        subLevelLabel.setText(String.format("%.0f%%", subLevelSlider.getValue()));
        compLabel.setText(String.format("%.0f%%", compSlider.getValue()));
    }

    private void actualizarLabelsFiltro() {
        filterCutoffLabel.setText(String.format("%.0f Hz", filterCutoffSlider.getValue()));
        filterResonanceLabel.setText(String.format("%.2f", filterResonanceSlider.getValue()));
    }

    private void handleSaveSample() {
        double durationSeconds = sampleLengthSpinner.getValue();
        int sampleLength = (int) (durationSeconds * Sintetizador.AudioInfo.SAMPLE_RATE);

        logic.getAdsr().noteOn();

        int releaseStartSample = (int) (sampleLength * 0.8);

        short[] sampleData = logic.generateSample(sampleLength);

        Sample newSample = new Sample(sampleData);
        SampleBank.getInstance().setCurrentSample(newSample);
    }

    public void handleKeyPressed(KeyEvent e) {
        if (tutorialOverlay.isVisible()) {
            if (e.getCode() == KeyCode.ESCAPE) {
                hideTutorial();
            }
            e.consume();
            return;
        }
        String keyString = e.getText();
        if (keyString.isEmpty()) {
            if (e.getCode().isLetterKey() || e.getCode().isDigitKey()) {
                keyString = e.getCode().toString().toLowerCase();
            }
        }
        if (keyString.length() == 1) {
            logic.onKeyPressed(keyString.charAt(0));
        }
        e.consume();
    }

    public void handleKeyReleased(KeyEvent e) {
        logic.onKeyReleased();
    }

    private void showTutorial() {
        tutorialOverlay.setVisible(true);
        tutorialOverlay.toFront();
    }

    private void hideTutorial() {
        tutorialOverlay.setVisible(false);
    }
}