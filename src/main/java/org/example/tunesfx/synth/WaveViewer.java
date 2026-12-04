package org.example.tunesfx.synth;

import javafx.fxml.FXML; 
import javafx.fxml.FXMLLoader; 
import javafx.scene.Cursor;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import java.io.IOException; 
import java.util.function.Function;

public class WaveViewer extends StackPane {

    @FXML
    private Canvas canvas;
    private Oscilator[] oscillators;
    private boolean individualMode = false;

    public WaveViewer() {
        // Cargar el FXML
        FXMLLoader fxmlLoader = new FXMLLoader(getClass().getResource("/org/example/tunesfx/waveViewer.fxml"));
        fxmlLoader.setRoot(this);
        fxmlLoader.setController(this);

        try {
            fxmlLoader.load();
        } catch (IOException exception) {
            throw new RuntimeException(exception);
        }

        // Un clic sobre el visualizer alterna entre la mezcla y los osciladores
        setCursor(Cursor.HAND);
        Tooltip.install(this, new Tooltip("Click to switch between mix and individual oscillators"));
        setOnMouseClicked(event -> {
            individualMode = !individualMode;
            draw();
        });
    }

    public void setOscillators(Oscilator[] oscillators) {
        this.oscillators = oscillators;
        draw();
    }

    public void draw() {
        if (oscillators == null || oscillators.length == 0) {
            return;
        }

        GraphicsContext g = canvas.getGraphicsContext2D();

        final double width = canvas.getWidth();
        final double height = canvas.getHeight();

        // Limpiar el canvas
        g.setFill(Color.web("#030707")); // COLOR DE FONDO DEL WAVEVIEWER        
        g.fillRect(0, 0, width, height);

        if (individualMode) {
            drawIndividual(g, width, height);
        } else {
            drawMix(g, width, height);
        }
    }

    private void drawMix(GraphicsContext g, double width, double height) {
        final int PAD = 25;
        int numSamples = (int) (width - PAD * 2);
        double[] mixedSamples = new double[numSamples];
        for (Oscilator oscillator : oscillators) {
            // Un oscilador muteado no suena, así que tampoco debe dibujarse
            if (oscillator.isMuted()) {
                continue;
            }
            double[] samples = oscillator.getSampleWaveform(numSamples);
            for (int i = 0; i < samples.length; i++) {
                mixedSamples[i] += samples[i] / oscillators.length;
            }
        }

        int midY = (int) (height / 2);
        Function<Double, Integer> sampleToYCoord = sample -> (int) (midY + sample * (midY - PAD));

        g.setStroke(Color.WHITE);
        g.setLineWidth(1);

        g.strokeLine(PAD, midY, width - PAD, midY); // Eje X
        g.strokeLine(PAD, PAD, PAD, height - PAD); // Eje Y

        for (int i = 0; i < numSamples - 1; i++) {
            int y1 = sampleToYCoord.apply(mixedSamples[i]);
            int y2 = sampleToYCoord.apply(mixedSamples[i + 1]);
            g.strokeLine(PAD + i, y1, PAD + i + 1, y2);
        }
    }

    private void drawIndividual(GraphicsContext g, double width, double height) {
        final int count = oscillators.length;
        final double laneHeight = height / count;
        final double labelWidth = 22;
        final double pad = 6;

        g.setFont(Font.font("System", 9));

        for (int i = 0; i < count; i++) {
            Oscilator oscillator = oscillators[i];
            double laneTop = i * laneHeight;
            double midY = laneTop + laneHeight / 2;
            Color color = Color.WHITE;
            boolean muted = oscillator.isMuted();

            // Separador entre carriles y eje central
            g.setStroke(Color.web("#222222"));
            g.setLineWidth(1);
            if (i > 0) {
                g.strokeLine(0, laneTop, width, laneTop);
            }
            g.strokeLine(labelWidth, midY, width - pad, midY);

            // Etiqueta del oscilador
            g.setFill(muted ? color.deriveColor(0, 1, 1, 0.35) : color);
            g.fillText(String.valueOf(i + 1), pad, laneTop + 11);

            // Onda del oscilador
            int numSamples = (int) (width - labelWidth - pad);
            double[] samples = oscillator.getSampleWaveform(numSamples);
            double amplitude = (laneHeight - pad * 2) / 2;

            g.setStroke(muted ? color.deriveColor(0, 1, 1, 0.3) : color);
            g.setLineWidth(1);
            for (int s = 0; s < samples.length - 1; s++) {
                double y1 = midY - samples[s] * amplitude;
                double y2 = midY - samples[s + 1] * amplitude;
                g.strokeLine(labelWidth + s, y1, labelWidth + s + 1, y2);
            }
        }
    }
}
