package com.stickersonoro.editor;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Componente autocontenido de controles para el editor de stickers animados con sonido.
 *
 * <p>Diseñado siguiendo las pautas de UI/UX Pro Max y la paleta del editor existente:
 * superficies oscuras (#121313 / #202222), texto crema (#F4F4ED), acento lima (#F4FF85),
 * controles nativos de Android Views, objetivos táctiles mínimos de 48 dp y etiquetas
 * completas de accesibilidad para TalkBack.</p>
 *
 * <p>Proporciona un selector contextual con tres herramientas:
 * <ul>
 *     <li><b>Forma:</b> selector de máscara (cuadrada, redondeada, circular) y deslizador
 *         de radio de curvatura (0 a 64 dp).</li>
 *     <li><b>Encuadre:</b> deslizador de zoom (100% a 300%), cuatro botones discretos de
 *         desplazamiento (arriba, abajo, izquierda, derecha) y botón para restablecer.</li>
 *     <li><b>Borde:</b> interruptor de activación, deslizador de grosor (0 a 16 dp) y paleta
 *         de fichas de color de alto contraste.</li>
 * </ul>
 * </p>
 *
 * <p>Expone una interfaz de escucha con tipos primitivos y métodos de acceso para que el
 * coordinador pueda enlazarlo fácilmente con el modelo de transformación compartido.</p>
 */
public class StickerEditorControlsView extends LinearLayout {

    // Identificadores de herramientas del selector contextual
    public static final int TOOL_SHAPE = 0;
    public static final int TOOL_FRAMING = 1;
    public static final int TOOL_BORDER = 2;

    // Identificadores de forma (compatibles con el modelo de transformación)
    public static final int SHAPE_SQUARE = 0;
    public static final int SHAPE_ROUNDED = 1;
    public static final int SHAPE_CIRCLE = 2;

    // Constantes de desplazamiento discreto
    public static final int PAN_LEFT = -1;
    public static final int PAN_RIGHT = 1;
    public static final int PAN_UP = -1;
    public static final int PAN_DOWN = 1;

    // Límites y valores por omisión
    public static final int MIN_ZOOM_PERCENT = 100;
    public static final int MAX_ZOOM_PERCENT = 300;
    public static final int DEFAULT_ZOOM_PERCENT = 100;

    public static final int MIN_CORNER_RADIUS_DP = 0;
    public static final int MAX_CORNER_RADIUS_DP = 64;
    public static final int DEFAULT_CORNER_RADIUS_DP = 16;

    public static final int MIN_BORDER_WIDTH_DP = 0;
    public static final int MAX_BORDER_WIDTH_DP = 16;
    public static final int DEFAULT_BORDER_WIDTH_DP = 4;
    public static final int DEFAULT_BORDER_COLOR = 0xFFF4FF85;

    // Paleta visual (UI/UX Pro Max)
    private static final int COLOR_BACKGROUND = 0xFF121313;
    private static final int COLOR_PANEL = 0xFF202222;
    private static final int COLOR_PANEL_STROKE = 0xFF3A4035;
    private static final int COLOR_TEXT = 0xFFF4F4ED;
    private static final int COLOR_MUTED = 0xFFB7BBB3;
    private static final int COLOR_ACCENT = 0xFFF4FF85;
    private static final int COLOR_BTN_SURFACE = 0xFF2C3129;
    private static final int COLOR_BTN_PRESSED = 0xFF404638;
    private static final int COLOR_BTN_DISABLED = 0xFF252823;

    // Fichas de colores de alto contraste para bordes
    public static final int[] PRESET_BORDER_COLORS = new int[]{
            0xFFFFFFFF, // Blanco
            0xFFF4FF85, // Lima neón (Acento)
            0xFFFFEB3B, // Amarillo
            0xFF00E5FF, // Cian neón
            0xFFFF1744, // Rojo vibrante
            0xFF00E676, // Verde neón
            0xFFFF9100, // Naranja
            0xFFFF4081, // Rosa vibrante
            0xFF000000  // Negro
    };

    public static final String[] PRESET_BORDER_COLOR_NAMES = new String[]{
            "Blanco",
            "Lima neón",
            "Amarillo",
            "Cian neón",
            "Rojo vibrante",
            "Verde neón",
            "Naranja",
            "Rosa vibrante",
            "Negro"
    };

    /**
     * Interfaz de escucha para eventos de cambio en los controles.
     */
    public interface OnControlsChangeListener {
        /**
         * Se ejecuta al seleccionar una herramienta contextual en la barra superior.
         * @param tool {@link #TOOL_SHAPE}, {@link #TOOL_FRAMING} o {@link #TOOL_BORDER}
         */
        void onToolSelected(int tool);

        /**
         * Se ejecuta al cambiar la forma geométrica o el radio de curvatura.
         * @param shapeType {@link #SHAPE_SQUARE}, {@link #SHAPE_ROUNDED} o {@link #SHAPE_CIRCLE}
         * @param cornerRadiusDp radio de esquina en dp (0 a 64)
         */
        void onShapeChanged(int shapeType, int cornerRadiusDp);

        /**
         * Se ejecuta al cambiar el nivel de zoom.
         * @param zoomScale factor de ampliación (1.0f a 3.0f)
         */
        void onZoomChanged(float zoomScale);

        /**
         * Se ejecuta al pulsar uno de los botones discretos de desplazamiento.
         * @param stepX paso horizontal: -1 (izquierda), 1 (derecha) o 0
         * @param stepY paso vertical: -1 (arriba), 1 (abajo) o 0
         */
        void onPanStep(int stepX, int stepY);

        /**
         * Se ejecuta al pulsar el botón de restablecer encuadre y zoom.
         */
        void onResetFraming();

        /**
         * Se ejecuta al activar/desactivar o ajustar el borde exterior.
         * @param enabled si el borde está activado
         * @param widthDp grosor en dp (0 a 16)
         * @param color color ARGB seleccionado
         */
        void onBorderChanged(boolean enabled, int widthDp, int color);

        /**
         * Se ejecuta al iniciar un ajuste continuo (por ejemplo al tocar un deslizador).
         */
        default void onEditGestureStarted() {}

        /**
         * Se ejecuta al finalizar un ajuste continuo (por ejemplo al soltar un deslizador).
         */
        default void onEditGestureEnded() {}
    }

    /**
     * Adaptador para implementar solo los métodos necesarios de la interfaz de escucha.
     */
    public static class SimpleOnControlsChangeListener implements OnControlsChangeListener {
        @Override public void onToolSelected(int tool) {}
        @Override public void onShapeChanged(int shapeType, int cornerRadiusDp) {}
        @Override public void onZoomChanged(float zoomScale) {}
        @Override public void onPanStep(int stepX, int stepY) {}
        @Override public void onResetFraming() {}
        @Override public void onBorderChanged(boolean enabled, int widthDp, int color) {}
        @Override public void onEditGestureStarted() {}
        @Override public void onEditGestureEnded() {}
    }

    // Estado interno
    private int selectedTool = TOOL_SHAPE;
    private int shapeType = SHAPE_SQUARE;
    private int cornerRadiusDp = DEFAULT_CORNER_RADIUS_DP;
    private int zoomPercent = DEFAULT_ZOOM_PERCENT;
    private boolean borderEnabled = false;
    private int borderWidthDp = DEFAULT_BORDER_WIDTH_DP;
    private int borderColor = DEFAULT_BORDER_COLOR;

    private boolean suppressCallbacks = false;
    private OnControlsChangeListener listener;

    // Vistas - Selector de herramientas
    private Button tabShape;
    private Button tabFraming;
    private Button tabBorder;

    // Vistas - Contenedores contextuales
    private LinearLayout shapePanel;
    private LinearLayout framingPanel;
    private LinearLayout borderPanel;

    // Vistas - Herramienta Forma
    private Button btnSquare;
    private Button btnRounded;
    private Button btnCircle;
    private TextView radiusLabel;
    private SeekBar radiusSlider;

    // Vistas - Herramienta Encuadre
    private TextView zoomLabel;
    private SeekBar zoomSlider;
    private Button btnPanLeft;
    private Button btnPanUp;
    private Button btnPanDown;
    private Button btnPanRight;
    private Button btnResetFraming;

    // Vistas - Herramienta Borde
    private Switch borderSwitch;
    private TextView borderWidthLabel;
    private SeekBar borderWidthSlider;
    private final List<FrameLayout> colorChipViews = new ArrayList<>();

    public StickerEditorControlsView(Context context) {
        super(context);
        init(context);
    }

    public StickerEditorControlsView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public StickerEditorControlsView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    private void init(Context context) {
        setOrientation(VERTICAL);
        setBackground(createRoundedDrawable(COLOR_PANEL, 18, COLOR_PANEL_STROKE, 1));
        setPadding(dp(14), dp(14), dp(14), dp(14));

        buildToolTabs(context);
        buildContextualPanels(context);

        // Sincronizar UI inicial
        updateToolTabsUi();
        updatePanelVisibility();
        updateShapeUi();
        updateZoomUi();
        updateBorderUi();
    }

    // =========================================================================
    // Construcción de la interfaz
    // =========================================================================

    private void buildToolTabs(Context context) {
        LinearLayout tabsRow = new LinearLayout(context);
        tabsRow.setOrientation(HORIZONTAL);
        tabsRow.setGravity(Gravity.CENTER_VERTICAL);

        tabShape = createTabButton(context, "Forma", () -> selectTool(TOOL_SHAPE));
        tabFraming = createTabButton(context, "Encuadre", () -> selectTool(TOOL_FRAMING));
        tabBorder = createTabButton(context, "Borde", () -> selectTool(TOOL_BORDER));

        LinearLayout.LayoutParams p1 = new LinearLayout.LayoutParams(0, -2, 1f);
        p1.setMarginEnd(dp(6));
        tabsRow.addView(tabShape, p1);

        LinearLayout.LayoutParams p2 = new LinearLayout.LayoutParams(0, -2, 1f);
        p2.setMarginEnd(dp(6));
        tabsRow.addView(tabFraming, p2);

        LinearLayout.LayoutParams p3 = new LinearLayout.LayoutParams(0, -2, 1f);
        tabsRow.addView(tabBorder, p3);

        addView(tabsRow, new LinearLayout.LayoutParams(-1, -2));
    }

    private void buildContextualPanels(Context context) {
        FrameLayout container = new FrameLayout(context);
        LinearLayout.LayoutParams containerParams = new LinearLayout.LayoutParams(-1, -2);
        containerParams.topMargin = dp(14);
        addView(container, containerParams);

        // 1. Panel de Forma
        shapePanel = new LinearLayout(context);
        shapePanel.setOrientation(VERTICAL);
        buildShapePanel(context, shapePanel);
        container.addView(shapePanel, new FrameLayout.LayoutParams(-1, -2));

        // 2. Panel de Encuadre
        framingPanel = new LinearLayout(context);
        framingPanel.setOrientation(VERTICAL);
        buildFramingPanel(context, framingPanel);
        container.addView(framingPanel, new FrameLayout.LayoutParams(-1, -2));

        // 3. Panel de Borde
        borderPanel = new LinearLayout(context);
        borderPanel.setOrientation(VERTICAL);
        buildBorderPanel(context, borderPanel);
        container.addView(borderPanel, new FrameLayout.LayoutParams(-1, -2));
    }

    private void buildShapePanel(Context context, LinearLayout parent) {
        TextView sectionTitle = createLabel(context, "Forma de la máscara", 14, COLOR_TEXT, true);
        parent.addView(sectionTitle, new LinearLayout.LayoutParams(-1, -2));

        // Botones de formas
        LinearLayout shapesRow = new LinearLayout(context);
        shapesRow.setOrientation(HORIZONTAL);
        shapesRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
        rowParams.topMargin = dp(8);
        parent.addView(shapesRow, rowParams);

        btnSquare = createActionButton(context, "Cuadrada", () -> setShapeInternal(SHAPE_SQUARE, cornerRadiusDp));
        btnRounded = createActionButton(context, "Redondeada", () -> setShapeInternal(SHAPE_ROUNDED, cornerRadiusDp));
        btnCircle = createActionButton(context, "Circular", () -> setShapeInternal(SHAPE_CIRCLE, cornerRadiusDp));

        LinearLayout.LayoutParams p1 = new LinearLayout.LayoutParams(0, -2, 1f);
        p1.setMarginEnd(dp(6));
        shapesRow.addView(btnSquare, p1);

        LinearLayout.LayoutParams p2 = new LinearLayout.LayoutParams(0, -2, 1f);
        p2.setMarginEnd(dp(6));
        shapesRow.addView(btnRounded, p2);

        LinearLayout.LayoutParams p3 = new LinearLayout.LayoutParams(0, -2, 1f);
        shapesRow.addView(btnCircle, p3);

        // Deslizador de radio de esquinas
        radiusLabel = createLabel(context, "Radio de curvatura · " + cornerRadiusDp + " dp", 13, COLOR_MUTED, false);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(-1, -2);
        labelParams.topMargin = dp(12);
        parent.addView(radiusLabel, labelParams);

        radiusSlider = createSlider(context, "Radio de esquinas redondeadas", MAX_CORNER_RADIUS_DP, cornerRadiusDp);
        radiusSlider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!fromUser) return;
                cornerRadiusDp = progress;
                // Si el usuario desliza el radio, seleccionar automáticamente forma redondeada
                if (shapeType != SHAPE_ROUNDED) {
                    shapeType = SHAPE_ROUNDED;
                }
                updateShapeUi();
                notifyShapeChanged();
            }

            @Override public void onStartTrackingTouch(SeekBar seekBar) {
                notifyGestureStarted();
            }

            @Override public void onStopTrackingTouch(SeekBar seekBar) {
                notifyGestureEnded();
            }
        });
        LinearLayout.LayoutParams sliderParams = new LinearLayout.LayoutParams(-1, -2);
        sliderParams.topMargin = dp(2);
        parent.addView(radiusSlider, sliderParams);
    }

    private void buildFramingPanel(Context context, LinearLayout parent) {
        TextView sectionTitle = createLabel(context, "Escala y encuadre", 14, COLOR_TEXT, true);
        parent.addView(sectionTitle, new LinearLayout.LayoutParams(-1, -2));

        // Deslizador de Zoom
        zoomLabel = createLabel(context, "Zoom · 100% (1.0×)", 13, COLOR_MUTED, false);
        LinearLayout.LayoutParams zoomLabelParams = new LinearLayout.LayoutParams(-1, -2);
        zoomLabelParams.topMargin = dp(8);
        parent.addView(zoomLabel, zoomLabelParams);

        // Rango de 100% a 300% (progreso de 0 a 200)
        zoomSlider = createSlider(context, "Nivel de zoom del video", MAX_ZOOM_PERCENT - MIN_ZOOM_PERCENT, 0);
        zoomSlider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!fromUser) return;
                zoomPercent = MIN_ZOOM_PERCENT + progress;
                updateZoomUi();
                notifyZoomChanged();
            }

            @Override public void onStartTrackingTouch(SeekBar seekBar) {
                notifyGestureStarted();
            }

            @Override public void onStopTrackingTouch(SeekBar seekBar) {
                notifyGestureEnded();
            }
        });
        LinearLayout.LayoutParams zoomSliderParams = new LinearLayout.LayoutParams(-1, -2);
        zoomSliderParams.topMargin = dp(2);
        parent.addView(zoomSlider, zoomSliderParams);

        // Desplazamiento discreto
        TextView panTitle = createLabel(context, "Desplazamiento fino", 13, COLOR_MUTED, false);
        LinearLayout.LayoutParams panTitleParams = new LinearLayout.LayoutParams(-1, -2);
        panTitleParams.topMargin = dp(12);
        parent.addView(panTitle, panTitleParams);

        LinearLayout panRow = new LinearLayout(context);
        panRow.setOrientation(HORIZONTAL);
        panRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams panRowParams = new LinearLayout.LayoutParams(-1, -2);
        panRowParams.topMargin = dp(6);
        parent.addView(panRow, panRowParams);

        btnPanLeft = createDirectionButton(context, "◄", "Desplazar hacia la izquierda", () -> notifyPanStep(PAN_LEFT, 0));
        btnPanUp = createDirectionButton(context, "▲", "Desplazar hacia arriba", () -> notifyPanStep(0, PAN_UP));
        btnPanDown = createDirectionButton(context, "▼", "Desplazar hacia abajo", () -> notifyPanStep(0, PAN_DOWN));
        btnPanRight = createDirectionButton(context, "►", "Desplazar hacia la derecha", () -> notifyPanStep(PAN_RIGHT, 0));

        LinearLayout.LayoutParams p1 = new LinearLayout.LayoutParams(0, -2, 1f);
        p1.setMarginEnd(dp(6));
        panRow.addView(btnPanLeft, p1);

        LinearLayout.LayoutParams p2 = new LinearLayout.LayoutParams(0, -2, 1f);
        p2.setMarginEnd(dp(6));
        panRow.addView(btnPanUp, p2);

        LinearLayout.LayoutParams p3 = new LinearLayout.LayoutParams(0, -2, 1f);
        p3.setMarginEnd(dp(6));
        panRow.addView(btnPanDown, p3);

        LinearLayout.LayoutParams p4 = new LinearLayout.LayoutParams(0, -2, 1f);
        panRow.addView(btnPanRight, p4);

        // Botón de restablecer encuadre
        btnResetFraming = createActionButton(context, "Restablecer encuadre", this::resetFraming);
        btnResetFraming.setContentDescription("Restablecer encuadre original y escala al 100%");
        LinearLayout.LayoutParams resetParams = new LinearLayout.LayoutParams(-1, -2);
        resetParams.topMargin = dp(10);
        parent.addView(btnResetFraming, resetParams);
    }

    private void buildBorderPanel(Context context, LinearLayout parent) {
        // Fila de activación del borde con Switch
        LinearLayout switchRow = new LinearLayout(context);
        switchRow.setOrientation(HORIZONTAL);
        switchRow.setGravity(Gravity.CENTER_VERTICAL);
        parent.addView(switchRow, new LinearLayout.LayoutParams(-1, -2));

        TextView switchTitle = createLabel(context, "Borde exterior", 14, COLOR_TEXT, true);
        switchRow.addView(switchTitle, new LinearLayout.LayoutParams(0, -2, 1f));

        borderSwitch = new Switch(context);
        borderSwitch.setContentDescription("Activar o desactivar borde exterior");
        borderSwitch.setMinHeight(dp(48));
        int[][] states = new int[][]{
                new int[]{-android.R.attr.state_checked},
                new int[]{android.R.attr.state_checked}
        };
        int[] thumbColors = new int[]{COLOR_MUTED, COLOR_ACCENT};
        int[] trackColors = new int[]{0xFF3A4035, 0xFF8F9640};
        borderSwitch.setThumbTintList(new ColorStateList(states, thumbColors));
        borderSwitch.setTrackTintList(new ColorStateList(states, trackColors));
        borderSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            borderEnabled = isChecked;
            updateBorderUi();
            notifyBorderChanged();
        });
        switchRow.addView(borderSwitch, new LinearLayout.LayoutParams(-2, -2));

        // Deslizador de grosor del borde
        borderWidthLabel = createLabel(context, "Grosor del borde · " + borderWidthDp + " dp", 13, COLOR_MUTED, false);
        LinearLayout.LayoutParams widthLabelParams = new LinearLayout.LayoutParams(-1, -2);
        widthLabelParams.topMargin = dp(8);
        parent.addView(borderWidthLabel, widthLabelParams);

        borderWidthSlider = createSlider(context, "Grosor del borde del sticker", MAX_BORDER_WIDTH_DP, borderWidthDp);
        borderWidthSlider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!fromUser) return;
                borderWidthDp = progress;
                // Si el usuario desliza para dar grosor, activar borde automáticamente
                if (borderWidthDp > 0 && !borderEnabled) {
                    borderEnabled = true;
                }
                updateBorderUi();
                notifyBorderChanged();
            }

            @Override public void onStartTrackingTouch(SeekBar seekBar) {
                notifyGestureStarted();
            }

            @Override public void onStopTrackingTouch(SeekBar seekBar) {
                notifyGestureEnded();
            }
        });
        LinearLayout.LayoutParams widthSliderParams = new LinearLayout.LayoutParams(-1, -2);
        widthSliderParams.topMargin = dp(2);
        parent.addView(borderWidthSlider, widthSliderParams);

        // Paleta de colores de alto contraste
        TextView colorLabel = createLabel(context, "Color del borde", 13, COLOR_MUTED, false);
        LinearLayout.LayoutParams colorLabelParams = new LinearLayout.LayoutParams(-1, -2);
        colorLabelParams.topMargin = dp(12);
        parent.addView(colorLabel, colorLabelParams);

        HorizontalScrollView scroll = new HorizontalScrollView(context);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout.LayoutParams scrollParams = new LinearLayout.LayoutParams(-1, -2);
        scrollParams.topMargin = dp(6);
        parent.addView(scroll, scrollParams);

        LinearLayout chipsContainer = new LinearLayout(context);
        chipsContainer.setOrientation(HORIZONTAL);
        chipsContainer.setGravity(Gravity.CENTER_VERTICAL);
        scroll.addView(chipsContainer, new FrameLayout.LayoutParams(-2, -2));

        colorChipViews.clear();
        for (int i = 0; i < PRESET_BORDER_COLORS.length; i++) {
            int color = PRESET_BORDER_COLORS[i];
            String name = PRESET_BORDER_COLOR_NAMES[i];
            FrameLayout chip = createColorChip(context, color, name);
            LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(dp(48), dp(48));
            if (i > 0) chipParams.setMarginStart(dp(6));
            chipsContainer.addView(chip, chipParams);
            colorChipViews.add(chip);
        }
    }

    // =========================================================================
    // Factorías de vistas y utilidades de estilo
    // =========================================================================

    private Button createTabButton(Context context, String title, Runnable action) {
        Button button = new Button(context);
        button.setText(title);
        button.setAllCaps(false);
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        button.setMinHeight(dp(48));
        button.setMinWidth(dp(48));
        button.setPadding(dp(8), dp(4), dp(8), dp(4));
        button.setStateListAnimator(null);
        button.setOnClickListener(v -> action.run());
        return button;
    }

    private Button createActionButton(Context context, String title, Runnable action) {
        Button button = new Button(context);
        button.setText(title);
        button.setAllCaps(false);
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        button.setMinHeight(dp(48));
        button.setMinWidth(dp(48));
        button.setPadding(dp(6), dp(4), dp(6), dp(4));
        button.setStateListAnimator(null);
        button.setOnClickListener(v -> action.run());
        return button;
    }

    private Button createDirectionButton(Context context, String symbol, String description, Runnable action) {
        Button button = new Button(context);
        button.setText(symbol);
        button.setContentDescription(description);
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        button.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        button.setMinHeight(dp(48));
        button.setMinWidth(dp(48));
        button.setPadding(dp(4), dp(4), dp(4), dp(4));
        button.setStateListAnimator(null);
        button.setTextColor(COLOR_TEXT);
        button.setBackground(createButtonDrawable(COLOR_BTN_SURFACE, COLOR_BTN_PRESSED, 10));
        button.setOnClickListener(v -> action.run());
        return button;
    }

    private SeekBar createSlider(Context context, String description, int max, int progress) {
        SeekBar seekBar = new SeekBar(context);
        seekBar.setContentDescription(description);
        seekBar.setMax(max);
        seekBar.setProgress(progress);
        seekBar.setProgressTintList(ColorStateList.valueOf(COLOR_ACCENT));
        seekBar.setThumbTintList(ColorStateList.valueOf(COLOR_ACCENT));
        seekBar.setMinimumHeight(dp(48));
        return seekBar;
    }

    private FrameLayout createColorChip(Context context, int color, String name) {
        FrameLayout frame = new FrameLayout(context);
        frame.setClickable(true);
        frame.setFocusable(true);
        frame.setBackground(createChipDrawable(false));
        frame.setContentDescription("Color " + name);

        View innerCircle = new View(context);
        // Swatch circular con borde fino para contraste si es oscuro
        GradientDrawable swatch = new GradientDrawable();
        swatch.setShape(GradientDrawable.OVAL);
        swatch.setColor(color);
        int borderStroke = (color == 0xFF000000 || color == COLOR_BACKGROUND) ? 0xFF555555 : 0x33000000;
        swatch.setStroke(dp(1), borderStroke);
        innerCircle.setBackground(swatch);

        FrameLayout.LayoutParams innerParams = new FrameLayout.LayoutParams(dp(30), dp(30), Gravity.CENTER);
        frame.addView(innerCircle, innerParams);

        frame.setOnClickListener(v -> {
            borderColor = color;
            if (!borderEnabled) {
                borderEnabled = true;
            }
            updateBorderUi();
            notifyBorderChanged();
        });

        return frame;
    }

    private StateListDrawable createChipDrawable(boolean isSelected) {
        StateListDrawable states = new StateListDrawable();
        int radiusDp = 24;

        if (isSelected) {
            // Foco con teclado cuando está seleccionado: realce lima más grueso y fondo translúcido
            states.addState(
                    new int[]{android.R.attr.state_focused},
                    createRoundedDrawable(0x33F4FF85, radiusDp, COLOR_ACCENT, 3));
            // Estado presionado cuando está seleccionado
            states.addState(
                    new int[]{android.R.attr.state_pressed},
                    createRoundedDrawable(0x4DF4FF85, radiusDp, COLOR_ACCENT, 2));
            // Estado por omisión seleccionado: anillo de acento lima
            states.addState(
                    new int[]{},
                    createRoundedDrawable(0x00000000, radiusDp, COLOR_ACCENT, 2));
        } else {
            // Foco con teclado cuando no está seleccionado: anillo crema visible y fondo translúcido
            states.addState(
                    new int[]{android.R.attr.state_focused},
                    createRoundedDrawable(0x26FFFFFF, radiusDp, COLOR_TEXT, 2));
            // Estado presionado cuando no está seleccionado: anillo apagado y fondo translúcido
            states.addState(
                    new int[]{android.R.attr.state_pressed},
                    createRoundedDrawable(0x33FFFFFF, radiusDp, COLOR_MUTED, 2));
            // Estado por omisión no seleccionado: transparente
            states.addState(
                    new int[]{},
                    createRoundedDrawable(0x00000000, radiusDp, 0, 0));
        }
        return states;
    }

    private TextView createLabel(Context context, String text, int sizeSp, int color, boolean bold) {
        TextView textView = new TextView(context);
        textView.setText(text);
        textView.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
        textView.setTextColor(color);
        if (bold) {
            textView.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        } else {
            textView.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        }
        return textView;
    }

    private GradientDrawable createRoundedDrawable(int fill, int radiusDp, int strokeColor, int strokeWidthDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setCornerRadius(dp(radiusDp));
        if (strokeWidthDp > 0 && strokeColor != 0) {
            drawable.setStroke(dp(strokeWidthDp), strokeColor);
        }
        return drawable;
    }

    private StateListDrawable createButtonDrawable(int normalColor, int pressedColor, int radiusDp) {
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_pressed}, createRoundedDrawable(pressedColor, radiusDp, 0, 0));
        states.addState(new int[]{-android.R.attr.state_enabled}, createRoundedDrawable(COLOR_BTN_DISABLED, radiusDp, 0, 0));
        states.addState(new int[]{}, createRoundedDrawable(normalColor, radiusDp, 0, 0));
        return states;
    }

    private int dp(int value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics()));
    }

    private static int clamp(int val, int min, int max) {
        return Math.max(min, Math.min(val, max));
    }

    // =========================================================================
    // Actualización de estado y sincronización de vistas
    // =========================================================================

    private void updateToolTabsUi() {
        applyTabStyle(tabShape, selectedTool == TOOL_SHAPE, "Forma");
        applyTabStyle(tabFraming, selectedTool == TOOL_FRAMING, "Encuadre");
        applyTabStyle(tabBorder, selectedTool == TOOL_BORDER, "Borde");
    }

    private void applyTabStyle(Button tab, boolean selected, String toolName) {
        if (selected) {
            tab.setBackground(createButtonDrawable(COLOR_ACCENT, 0xFFC6D163, 10));
            tab.setTextColor(COLOR_BACKGROUND);
            tab.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
            tab.setContentDescription("Herramienta " + toolName + ", seleccionada");
        } else {
            tab.setBackground(createButtonDrawable(COLOR_BTN_SURFACE, COLOR_BTN_PRESSED, 10));
            tab.setTextColor(COLOR_TEXT);
            tab.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            tab.setContentDescription("Herramienta " + toolName);
        }
    }

    private void updatePanelVisibility() {
        shapePanel.setVisibility(selectedTool == TOOL_SHAPE ? VISIBLE : GONE);
        framingPanel.setVisibility(selectedTool == TOOL_FRAMING ? VISIBLE : GONE);
        borderPanel.setVisibility(selectedTool == TOOL_BORDER ? VISIBLE : GONE);
    }

    private void updateShapeUi() {
        applyOptionButtonStyle(btnSquare, shapeType == SHAPE_SQUARE, "Forma cuadrada");
        applyOptionButtonStyle(btnRounded, shapeType == SHAPE_ROUNDED, "Forma esquinas redondeadas");
        applyOptionButtonStyle(btnCircle, shapeType == SHAPE_CIRCLE, "Forma circular");

        if (shapeType == SHAPE_ROUNDED) {
            radiusLabel.setText("Radio de curvatura · " + cornerRadiusDp + " dp");
            radiusLabel.setTextColor(COLOR_TEXT);
            radiusSlider.setEnabled(true);
            radiusSlider.setAlpha(1.0f);
        } else if (shapeType == SHAPE_SQUARE) {
            radiusLabel.setText("Radio de curvatura · 0 dp (cuadrada)");
            radiusLabel.setTextColor(COLOR_MUTED);
            radiusSlider.setEnabled(true);
            radiusSlider.setAlpha(0.6f);
        } else if (shapeType == SHAPE_CIRCLE) {
            radiusLabel.setText("Radio de curvatura · Círculo completo");
            radiusLabel.setTextColor(COLOR_MUTED);
            radiusSlider.setEnabled(true);
            radiusSlider.setAlpha(0.6f);
        }
        radiusSlider.setProgress(cornerRadiusDp);
        radiusSlider.setContentDescription("Radio de esquinas redondeadas, " + cornerRadiusDp + " dp");
    }

    private void applyOptionButtonStyle(Button button, boolean selected, String desc) {
        if (selected) {
            button.setBackground(createButtonDrawable(COLOR_ACCENT, 0xFFC6D163, 10));
            button.setTextColor(COLOR_BACKGROUND);
            button.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
            button.setContentDescription(desc + ", seleccionada");
        } else {
            button.setBackground(createButtonDrawable(COLOR_BTN_SURFACE, COLOR_BTN_PRESSED, 10));
            button.setTextColor(COLOR_TEXT);
            button.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            button.setContentDescription(desc);
        }
    }

    private void updateZoomUi() {
        float scale = zoomPercent / 100.0f;
        zoomLabel.setText(String.format(Locale.getDefault(), "Zoom · %d%% (%.1f×)", zoomPercent, scale));
        zoomSlider.setProgress(zoomPercent - MIN_ZOOM_PERCENT);
        zoomSlider.setContentDescription(String.format(Locale.getDefault(), "Nivel de zoom, %d por ciento", zoomPercent));
    }

    private void updateBorderUi() {
        borderSwitch.setChecked(borderEnabled);
        borderWidthLabel.setText("Grosor del borde · " + borderWidthDp + " dp");
        borderWidthSlider.setProgress(borderWidthDp);
        borderWidthSlider.setEnabled(borderEnabled);
        borderWidthSlider.setAlpha(borderEnabled ? 1.0f : 0.45f);
        borderWidthSlider.setContentDescription("Grosor del borde, " + borderWidthDp + " dp");

        // Actualizar chips de color
        for (int i = 0; i < PRESET_BORDER_COLORS.length; i++) {
            int color = PRESET_BORDER_COLORS[i];
            String name = PRESET_BORDER_COLOR_NAMES[i];
            FrameLayout chip = colorChipViews.get(i);
            boolean isSelected = borderEnabled && (color == borderColor);

            chip.setBackground(createChipDrawable(isSelected));
            if (isSelected) {
                chip.setContentDescription("Color " + name + ", seleccionado");
            } else {
                chip.setContentDescription("Color " + name);
            }
            chip.setAlpha(borderEnabled ? 1.0f : 0.5f);
        }
    }

    // =========================================================================
    // Despacho de eventos a la escucha
    // =========================================================================

    private void selectTool(int tool) {
        if (selectedTool == tool) return;
        selectedTool = tool;
        updateToolTabsUi();
        updatePanelVisibility();
        if (!suppressCallbacks && listener != null) {
            listener.onToolSelected(tool);
        }
    }

    private void setShapeInternal(int shape, int radius) {
        this.shapeType = shape;
        this.cornerRadiusDp = clamp(radius, MIN_CORNER_RADIUS_DP, MAX_CORNER_RADIUS_DP);
        updateShapeUi();
        notifyShapeChanged();
    }

    private void notifyShapeChanged() {
        if (!suppressCallbacks && listener != null) {
            listener.onShapeChanged(shapeType, cornerRadiusDp);
        }
    }

    private void notifyZoomChanged() {
        if (!suppressCallbacks && listener != null) {
            listener.onZoomChanged(getZoomScale());
        }
    }

    private void notifyPanStep(int stepX, int stepY) {
        if (!suppressCallbacks && listener != null) {
            listener.onPanStep(stepX, stepY);
        }
    }

    private void notifyBorderChanged() {
        if (!suppressCallbacks && listener != null) {
            listener.onBorderChanged(borderEnabled, borderWidthDp, borderColor);
        }
    }

    private void notifyGestureStarted() {
        if (!suppressCallbacks && listener != null) {
            listener.onEditGestureStarted();
        }
    }

    private void notifyGestureEnded() {
        if (!suppressCallbacks && listener != null) {
            listener.onEditGestureEnded();
        }
    }

    // =========================================================================
    // API pública para integración y enlaces
    // =========================================================================

    /**
     * Asigna el listener para recibir cambios producidos por la interacción del usuario.
     */
    public void setOnControlsChangeListener(OnControlsChangeListener listener) {
        this.listener = listener;
    }

    /**
     * Selecciona la herramienta activa programáticamente.
     * @param tool {@link #TOOL_SHAPE}, {@link #TOOL_FRAMING} o {@link #TOOL_BORDER}
     * @throws IllegalArgumentException si tool no corresponde a una herramienta válida
     */
    public void setSelectedTool(int tool) {
        if (tool != TOOL_SHAPE && tool != TOOL_FRAMING && tool != TOOL_BORDER) {
            throw new IllegalArgumentException("Herramienta no soportada: " + tool
                    + ". Debe ser TOOL_SHAPE (" + TOOL_SHAPE + "), TOOL_FRAMING ("
                    + TOOL_FRAMING + ") o TOOL_BORDER (" + TOOL_BORDER + ").");
        }
        this.selectedTool = tool;
        updateToolTabsUi();
        updatePanelVisibility();
    }

    /**
     * Retorna la herramienta actualmente seleccionada.
     */
    public int getSelectedTool() {
        return selectedTool;
    }

    /**
     * Configura la forma geométrica y radio de esquinas programáticamente.
     * @param shape {@link #SHAPE_SQUARE}, {@link #SHAPE_ROUNDED} o {@link #SHAPE_CIRCLE}
     * @param cornerRadiusDp radio en dp (0 a 64)
     * @throws IllegalArgumentException si la forma o el radio son inválidos
     */
    public void setShape(int shape, int cornerRadiusDp) {
        if (shape != SHAPE_SQUARE && shape != SHAPE_ROUNDED && shape != SHAPE_CIRCLE) {
            throw new IllegalArgumentException("Forma no soportada: " + shape
                    + ". Debe ser SHAPE_SQUARE (" + SHAPE_SQUARE + "), SHAPE_ROUNDED ("
                    + SHAPE_ROUNDED + ") o SHAPE_CIRCLE (" + SHAPE_CIRCLE + ").");
        }
        if (cornerRadiusDp < MIN_CORNER_RADIUS_DP || cornerRadiusDp > MAX_CORNER_RADIUS_DP) {
            throw new IllegalArgumentException("Radio de curvatura fuera de rango: " + cornerRadiusDp
                    + ". Debe estar entre " + MIN_CORNER_RADIUS_DP + " y " + MAX_CORNER_RADIUS_DP + " dp.");
        }
        suppressCallbacks = true;
        try {
            this.shapeType = shape;
            this.cornerRadiusDp = cornerRadiusDp;
            updateShapeUi();
        } finally {
            suppressCallbacks = false;
        }
    }

    public int getShapeType() {
        return shapeType;
    }

    public int getCornerRadiusDp() {
        return cornerRadiusDp;
    }

    public void setCornerRadiusDp(int radiusDp) {
        setShape(shapeType, radiusDp);
    }

    /**
     * Configura el factor de escala de zoom programáticamente (1.0f a 3.0f).
     * @throws IllegalArgumentException si zoomScale no es finito o está fuera del rango [1.0, 3.0]
     */
    public void setZoom(float zoomScale) {
        if (!Float.isFinite(zoomScale) || zoomScale < 1.0f || zoomScale > 3.0f) {
            throw new IllegalArgumentException("Escala de zoom fuera de rango: " + zoomScale
                    + ". Debe ser un número finito entre 1.0 y 3.0.");
        }
        suppressCallbacks = true;
        try {
            this.zoomPercent = Math.round(zoomScale * 100.0f);
            updateZoomUi();
        } finally {
            suppressCallbacks = false;
        }
    }

    /**
     * Retorna el factor multiplicador de escala (1.0f a 3.0f).
     */
    public float getZoomScale() {
        return zoomPercent / 100.0f;
    }

    /**
     * Retorna el nivel de zoom en porcentaje entero (100 a 300).
     */
    public int getZoomPercent() {
        return zoomPercent;
    }

    /**
     * Restablece el encuadre (zoom al 100% y centrado) notificando a la escucha.
     */
    public void resetFraming() {
        setZoom(1.0f);
        if (!suppressCallbacks && listener != null) {
            listener.onResetFraming();
        }
    }

    /**
     * Configura las propiedades del borde exterior programáticamente.
     * @param enabled si el borde está activo
     * @param widthDp grosor en dp (0 a 16)
     * @param color color en formato ARGB
     * @throws IllegalArgumentException si widthDp está fuera del rango [0, 16]
     */
    public void setBorder(boolean enabled, int widthDp, int color) {
        if (widthDp < MIN_BORDER_WIDTH_DP || widthDp > MAX_BORDER_WIDTH_DP) {
            throw new IllegalArgumentException("Grosor de borde fuera de rango: " + widthDp
                    + ". Debe estar entre " + MIN_BORDER_WIDTH_DP + " y " + MAX_BORDER_WIDTH_DP + " dp.");
        }
        suppressCallbacks = true;
        try {
            this.borderEnabled = enabled;
            this.borderWidthDp = widthDp;
            this.borderColor = color;
            updateBorderUi();
        } finally {
            suppressCallbacks = false;
        }
    }

    public boolean isBorderEnabled() {
        return borderEnabled;
    }

    public void setBorderEnabled(boolean enabled) {
        setBorder(enabled, borderWidthDp, borderColor);
    }

    public int getBorderWidthDp() {
        return borderWidthDp;
    }

    public void setBorderWidthDp(int widthDp) {
        setBorder(borderEnabled, widthDp, borderColor);
    }

    public int getBorderColor() {
        return borderColor;
    }

    public void setBorderColor(int color) {
        setBorder(borderEnabled, borderWidthDp, color);
    }
}
