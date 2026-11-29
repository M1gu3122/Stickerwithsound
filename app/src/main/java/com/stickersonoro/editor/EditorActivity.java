package com.stickersonoro.editor;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.core.content.FileProvider;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.effect.Presentation;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.transformer.Composition;
import androidx.media3.transformer.EditedMediaItem;
import androidx.media3.transformer.Effects;
import androidx.media3.transformer.ExportException;
import androidx.media3.transformer.ExportResult;
import androidx.media3.transformer.ProgressHolder;
import androidx.media3.transformer.Transformer;
import androidx.media3.ui.PlayerView;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

@UnstableApi
public final class EditorActivity extends Activity {
    private static final int ADD_PACK = 103;
    private static final int PICK_VIDEO = 101;
    private static final int SAVE_VIDEO = 102;
    private static final int SIZE = 512;
    private static final long EXPORT_SAMPLE_TIMEOUT_MS = 90_000;
    private static final int BACKGROUND = 0xff121313;
    private static final int PANEL = 0xff202222;
    private static final int PANEL_BORDER = 0xff3a4035;
    private static final int TEXT = 0xfff4f4ed;
    private static final int MUTED = 0xffb7bbb3;
    private static final int ACCENT = 0xfff4ff85;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();

    // Vistas - Vista previa del sticker (Canvas 512x512 renderizado)
    private ImageView stickerPreview;
    private TextView stickerEmpty;
    private TextView stickerTransformInfo;

    // Vistas - Controles de edición contextuales
    private StickerEditorControlsView controlsView;

    // Vistas - Reproductor audiovisual original (ExoPlayer)
    private PlayerView playerView;
    private ExoPlayer player;
    private TextView empty;
    private TextView fileName;
    private TextView audioBadge;

    // Vistas - Selección de fragmento
    private TextView clipRange;
    private TextView startLabel;
    private TextView durationLabel;
    private SeekBar startSlider;
    private SeekBar durationSlider;

    // Vistas - Acciones y estado
    private Button undoButton;
    private Button redoButton;
    private Button importButton;
    private Button previewButton;
    private Button exportButton;
    private Button shareButton;
    private Button saveButton;
    private Button addPackButton;
    private ProgressBar progress;
    private TextView status;

    // Estado del video y recorte
    private Source source;
    private ClipBounds bounds = ClipBounds.forDuration(0);
    private int startMs;
    private int lengthMs;
    private boolean busy;
    private Transformer transformer;
    private File pendingExport;
    private File exported;

    // Estado visual del sticker e historial
    private StickerEditTransform transform = StickerEditTransform.defaults();
    private StickerEditorHistory history = new StickerEditorHistory(StickerEditTransform.defaults());
    private Bitmap cachedFrameBitmap;
    private int cachedFrameRotation = 0;
    private AtomicBoolean currentExtractorCancel;

    @Override
    protected void onCreate(Bundle savedState) {
        super.onCreate(savedState);
        buildLayout();
        refresh();
        if (savedState != null) {
            restoreState(savedState);
        } else {
            history = new StickerEditorHistory(transform);
            updateUndoRedoButtons();
        }
    }

    private void restoreState(Bundle savedState) {
        String uri = savedState.getString("source");
        String path = savedState.getString("exported");
        float scale = savedState.getFloat("transform_scale", 1.0f);
        float panX = savedState.getFloat("transform_pan_x", 0.0f);
        float panY = savedState.getFloat("transform_pan_y", 0.0f);
        int shapeOrdinal = savedState.getInt("transform_shape", 0);
        float radius = savedState.getFloat("transform_radius_fraction", 0.125f);
        float borderWidth = savedState.getFloat("transform_border_width_fraction", 0.0f);
        int borderColor = savedState.getInt("transform_border_color", 0xfff4ff85);
        int activeTool = savedState.getInt("controls_tool", StickerEditorControlsView.TOOL_SHAPE);

        StickerEditTransform.Shape shape;
        if (shapeOrdinal >= 0 && shapeOrdinal < StickerEditTransform.Shape.values().length) {
            shape = StickerEditTransform.Shape.values()[shapeOrdinal];
        } else {
            shape = StickerEditTransform.Shape.SQUARE;
        }

        transform = StickerEditTransform.defaults()
                .withScale(scale)
                .withPan(panX, panY)
                .withShape(shape)
                .withCornerRadiusFraction(radius)
                .withBorderWidthFraction(borderWidth)
                .withBorderColorArgb(borderColor);

        // Sincronizar UI de los controles
        syncControlsToTransform(transform);
        controlsView.setSelectedTool(activeTool);

        // Restaurar historial de transformaciones acotado
        ArrayList<Bundle> undoBundles = savedState.getParcelableArrayList("history_undo_list");
        java.util.List<StickerEditTransform> undoList = new java.util.ArrayList<>();
        if (undoBundles != null) {
            for (Bundle b : undoBundles) {
                undoList.add(transformFromBundle(b));
            }
        }
        ArrayList<Bundle> redoBundles = savedState.getParcelableArrayList("history_redo_list");
        java.util.List<StickerEditTransform> redoList = new java.util.ArrayList<>();
        if (redoBundles != null) {
            for (Bundle b : redoBundles) {
                redoList.add(transformFromBundle(b));
            }
        }
        history = StickerEditorHistory.restore(
                StickerEditorHistory.DEFAULT_MAX_CAPACITY, transform, undoList, redoList);
        updateUndoRedoButtons();

        if (uri != null) {
            loadVideo(Uri.parse(uri), savedState.getInt("start"), savedState.getInt("length"),
                    path == null ? null : new File(path));
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        player = new ExoPlayer.Builder(this).build();
        playerView.setPlayer(player);
        player.addListener(new Player.Listener() {
            @Override
            public void onIsPlayingChanged(boolean isPlaying) {
                refresh();
            }

            @Override
            public void onPlayerError(PlaybackException error) {
                Log.w("StickerSonoro", "Error de previsualización", error);
                showStatus("Este video no se pudo reproducir en tu dispositivo.");
            }
        });
        if (source != null && transformer == null) {
            preparePreview();
        }
        refresh();
    }

    @Override
    protected void onStop() {
        playerView.setPlayer(null);
        player.release();
        player = null;
        super.onStop();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (history != null && history.isGestureActive()) {
            history.endGesture(transform);
        }
        if (source != null) {
            out.putString("source", source.uri.toString());
            out.putInt("start", startMs);
            out.putInt("length", lengthMs);
            if (exported != null) out.putString("exported", exported.getAbsolutePath());
        }
        out.putFloat("transform_scale", transform.getScale());
        out.putFloat("transform_pan_x", transform.getPanX());
        out.putFloat("transform_pan_y", transform.getPanY());
        out.putInt("transform_shape", transform.getShape().ordinal());
        out.putFloat("transform_radius_fraction", transform.getCornerRadiusFraction());
        out.putFloat("transform_border_width_fraction", transform.getBorderWidthFraction());
        out.putInt("transform_border_color", transform.getBorderColorArgb());
        out.putInt("controls_tool", controlsView.getSelectedTool());

        if (history != null) {
            ArrayList<Bundle> undoBundles = new ArrayList<>();
            for (StickerEditTransform item : history.getUndoList()) {
                undoBundles.add(bundleForTransform(item));
            }
            out.putParcelableArrayList("history_undo_list", undoBundles);

            ArrayList<Bundle> redoBundles = new ArrayList<>();
            for (StickerEditTransform item : history.getRedoList()) {
                redoBundles.add(bundleForTransform(item));
            }
            out.putParcelableArrayList("history_redo_list", redoBundles);
        }
    }

    @Override
    protected void onDestroy() {
        if (currentExtractorCancel != null) currentExtractorCancel.set(true);
        if (transformer != null) transformer.cancel();
        if (pendingExport != null) pendingExport.delete();
        if (cachedFrameBitmap != null && !cachedFrameBitmap.isRecycled()) {
            cachedFrameBitmap.recycle();
            cachedFrameBitmap = null;
        }
        main.removeCallbacksAndMessages(null);
        worker.shutdownNow();
        super.onDestroy();
    }

    private void buildLayout() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BACKGROUND);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        scroll.setPadding(dp(16), dp(16), dp(16), dp(24));

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        FrameLayout shell = new FrameLayout(this);
        shell.addView(column, new FrameLayout.LayoutParams(
                Math.min(dp(540), getResources().getDisplayMetrics().widthPixels - dp(32)),
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        scroll.addView(shell, new ScrollView.LayoutParams(-1, -2));

        // 1. Cabecera principal con acciones accesibles de Deshacer y Rehacer
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);

        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);

        TextView appTitle = label("Sticker Sonoro", 28, TEXT, true);
        topBar.addView(appTitle, new LinearLayout.LayoutParams(0, -2, 1f));

        undoButton = button("Deshacer", false, this::undo);
        undoButton.setContentDescription("Deshacer último cambio de edición");
        undoButton.setMinimumWidth(dp(48));
        undoButton.setMinimumHeight(dp(48));

        redoButton = button("Rehacer", false, this::redo);
        redoButton.setContentDescription("Rehacer cambio de edición deshecho");
        redoButton.setMinimumWidth(dp(48));
        redoButton.setMinimumHeight(dp(48));

        LinearLayout.LayoutParams undoParams = new LinearLayout.LayoutParams(-2, -2);
        undoParams.setMarginEnd(dp(8));
        topBar.addView(undoButton, undoParams);
        topBar.addView(redoButton, new LinearLayout.LayoutParams(-2, -2));

        header.addView(topBar, new LinearLayout.LayoutParams(-1, -2));

        TextView subtitle = label("Editor de stickers animados con audio sincronizado.", 14, MUTED, false);
        LinearLayout.LayoutParams subParams = new LinearLayout.LayoutParams(-1, -2);
        subParams.topMargin = dp(4);
        header.addView(subtitle, subParams);

        add(column, header, 0);

        // 2. Tarjeta de vista previa del sticker (Canvas 512x512 con transparencia)
        LinearLayout stickerCard = createCard();
        add(column, stickerCard, 14);

        add(stickerCard, label("Vista previa del sticker", 18, TEXT, true), 0);
        TextView stickerNotice = label("Vista previa de fotograma editado. Las transformaciones de forma, encuadre y borde se reflejan aquí; la exportación animada con sonido se integrará en la siguiente fase.", 12, MUTED, false);
        add(stickerCard, stickerNotice, 4);

        // Marco del lienzo con tablero de transparencia
        FrameLayout canvasFrame = new FrameLayout(this);
        canvasFrame.setBackground(createCheckerboardDrawable());
        canvasFrame.setClipToOutline(true);
        LinearLayout.LayoutParams canvasParams = new LinearLayout.LayoutParams(dp(220), dp(220));
        canvasParams.gravity = Gravity.CENTER_HORIZONTAL;
        canvasParams.topMargin = dp(12);
        canvasParams.bottomMargin = dp(8);
        stickerCard.addView(canvasFrame, canvasParams);

        stickerPreview = new ImageView(this);
        stickerPreview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        stickerPreview.setContentDescription("Lienzo de vista previa del sticker con forma, encuadre y borde aplicados");
        setupCanvasTouchGestures(stickerPreview);
        canvasFrame.addView(stickerPreview, new FrameLayout.LayoutParams(-1, -1));

        stickerEmpty = label("Importa un video para ver la vista previa del sticker", 14, ACCENT, true);
        stickerEmpty.setGravity(Gravity.CENTER);
        stickerEmpty.setPadding(dp(16), dp(16), dp(16), dp(16));
        canvasFrame.addView(stickerEmpty, new FrameLayout.LayoutParams(-1, -1));

        stickerTransformInfo = label("Forma: Cuadrada · Zoom: 1.0× · Borde: Desactivado", 12, MUTED, false);
        stickerTransformInfo.setGravity(Gravity.CENTER_HORIZONTAL);
        add(stickerCard, stickerTransformInfo, 4);

        // 3. Controles de personalización (Forma, Encuadre, Borde)
        controlsView = new StickerEditorControlsView(this);
        setupControlsListener();
        add(column, controlsView, 12);

        // 4. Tarjeta del reproductor audiovisual original (ExoPlayer)
        LinearLayout playerCard = createCard();
        add(column, playerCard, 12);

        add(playerCard, label("Reproductor audiovisual original", 18, TEXT, true), 0);
        add(playerCard, label("Comprueba el video y la sincronización del audio en bucle.", 12, MUTED, false), 4);

        FrameLayout preview = new FrameLayout(this);
        preview.setBackground(shape(0xff181b16, 16, PANEL_BORDER));
        preview.setClipToOutline(true);
        LinearLayout.LayoutParams previewParams = new LinearLayout.LayoutParams(-1, dp(190));
        previewParams.topMargin = dp(10);
        playerCard.addView(preview, previewParams);

        playerView = new PlayerView(this);
        playerView.setUseController(false);
        playerView.setVisibility(View.INVISIBLE);
        preview.addView(playerView, new FrameLayout.LayoutParams(-1, -1));

        empty = label("Video en pausa o no importado", 15, ACCENT, true);
        empty.setGravity(Gravity.CENTER);
        preview.addView(empty, new FrameLayout.LayoutParams(-1, -1));

        fileName = label("", 13, MUTED, false);
        fileName.setSingleLine(true);
        fileName.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        add(playerCard, fileName, 8);

        audioBadge = label("Pista de audio: Comprobando…", 12, MUTED, false);
        add(playerCard, audioBadge, 2);

        LinearLayout inputActions = row();
        importButton = button("Importar video", false, this::pickVideo);
        previewButton = button("Reproducir", false, this::togglePreview);
        pair(inputActions, importButton, previewButton);
        add(playerCard, inputActions, 8);

        // 5. Tarjeta de recorte de fragmento (Timeline / Sliders)
        LinearLayout clipPanel = createCard();
        add(column, clipPanel, 12);

        add(clipPanel, label("Fragmento", 18, TEXT, true), 0);
        clipRange = label("", 13, MUTED, false);
        add(clipPanel, clipRange, 2);

        startLabel = label("Inicio", 14, TEXT, false);
        add(clipPanel, startLabel, 10);
        startSlider = slider("Inicio del fragmento", true);
        add(clipPanel, startSlider, 0);

        durationLabel = label("Duración", 14, TEXT, false);
        add(clipPanel, durationLabel, 6);
        durationSlider = slider("Duración del fragmento", false);
        add(clipPanel, durationSlider, 0);

        // 6. Tarjeta de exportación y WhatsApp
        LinearLayout exportCard = createCard();
        add(column, exportCard, 12);

        add(exportCard, label("Exportación y WhatsApp", 18, TEXT, true), 0);
        add(exportCard, label("El clip MP4 es un intermedio audiovisual para verificar y compartir el fragmento con sonido. El paquete Reacciones es la integración visual estándar de WhatsApp.", 12, MUTED, false), 4);

        exportButton = button("Crear clip con sonido (MP4 intermedio)", true, this::exportVideo);
        add(exportCard, exportButton, 8);

        LinearLayout outputActions = row();
        shareButton = button("Compartir", false, this::shareVideo);
        saveButton = button("Guardar MP4", false, this::chooseSaveLocation);
        pair(outputActions, shareButton, saveButton);
        add(exportCard, outputActions, 8);

        addPackButton = button("Añadir Reacciones a WhatsApp (Paquete visual)", false, this::addPack);
        add(exportCard, addPackButton, 8);

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setVisibility(View.GONE);
        add(column, progress, 10);

        status = label("", 13, MUTED, false);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        status.setVisibility(View.GONE);
        add(column, status, 8);

        setContentView(scroll);
    }

    private void setupControlsListener() {
        controlsView.setOnControlsChangeListener(new StickerEditorControlsView.OnControlsChangeListener() {
            @Override
            public void onToolSelected(int tool) {
                // Herramienta activa cambiada en la barra de pestañas
            }

            @Override
            public void onEditGestureStarted() {
                history.beginGesture();
            }

            @Override
            public void onEditGestureEnded() {
                history.endGesture(transform);
                updateUndoRedoButtons();
            }

            @Override
            public void onShapeChanged(int shapeType, int cornerRadiusDp) {
                transform = EditorTransformBridge.applyShape(transform, shapeType, cornerRadiusDp);
                if (history.isGestureActive()) {
                    history.updateIntermediate(transform);
                } else {
                    history.push(transform);
                    updateUndoRedoButtons();
                }
                renderStickerPreview();
            }

            @Override
            public void onZoomChanged(float zoomScale) {
                transform = EditorTransformBridge.applyZoom(transform, zoomScale);
                if (history.isGestureActive()) {
                    history.updateIntermediate(transform);
                } else {
                    history.push(transform);
                    updateUndoRedoButtons();
                }
                renderStickerPreview();
            }

            @Override
            public void onPanStep(int stepX, int stepY) {
                transform = EditorTransformBridge.applyPanStep(transform, stepX, stepY, EditorTransformBridge.DEFAULT_PAN_STEP);
                history.push(transform);
                updateUndoRedoButtons();
                renderStickerPreview();
            }

            @Override
            public void onResetFraming() {
                transform = EditorTransformBridge.resetFraming(transform);
                history.push(transform);
                updateUndoRedoButtons();
                renderStickerPreview();
            }

            @Override
            public void onBorderChanged(boolean enabled, int widthDp, int color) {
                transform = EditorTransformBridge.applyBorder(transform, enabled, widthDp, color);
                if (history.isGestureActive()) {
                    history.updateIntermediate(transform);
                } else {
                    history.push(transform);
                    updateUndoRedoButtons();
                }
                renderStickerPreview();
            }
        });
    }

    private void setupCanvasTouchGestures(View canvas) {
        canvas.setOnTouchListener(new View.OnTouchListener() {
            private float lastX, lastY;
            private float lastPinchDistance;
            private boolean isDragging;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (cachedFrameBitmap == null) return false;
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        lastX = event.getX();
                        lastY = event.getY();
                        lastPinchDistance = 0.0f;
                        isDragging = true;
                        v.getParent().requestDisallowInterceptTouchEvent(true);
                        history.beginGesture();
                        return true;
                    case MotionEvent.ACTION_POINTER_DOWN:
                        if (event.getPointerCount() >= 2) {
                            lastPinchDistance = pointerDistance(event);
                            isDragging = false;
                            return true;
                        }
                        return false;
                    case MotionEvent.ACTION_MOVE:
                        if (event.getPointerCount() >= 2) {
                            float distance = pointerDistance(event);
                            if (lastPinchDistance > 0.0f && distance > 0.0f) {
                                transform = EditorTransformBridge.applyPinchZoom(
                                        transform, lastPinchDistance, distance);
                                history.updateIntermediate(transform);
                                renderStickerPreview();
                            }
                            lastPinchDistance = distance;
                            isDragging = false;
                            return true;
                        }
                        if (!isDragging) return false;
                        float dx = event.getX() - lastX;
                        float dy = event.getY() - lastY;
                        lastX = event.getX();
                        lastY = event.getY();
                        float width = v.getWidth();
                        float height = v.getHeight();
                        if (width > 0 && height > 0) {
                            float deltaX = dx / width;
                            float deltaY = dy / height;
                            transform = EditorTransformBridge.applyPanDelta(transform, deltaX, deltaY);
                            history.updateIntermediate(transform);
                            renderStickerPreview();
                        }
                        return true;
                    case MotionEvent.ACTION_POINTER_UP:
                        if (event.getPointerCount() > 1) {
                            int remainingPointer = event.getActionIndex() == 0 ? 1 : 0;
                            lastX = event.getX(remainingPointer);
                            lastY = event.getY(remainingPointer);
                            lastPinchDistance = 0.0f;
                            isDragging = true;
                            return true;
                        }
                        return false;
                    case MotionEvent.ACTION_UP:
                        isDragging = false;
                        lastPinchDistance = 0.0f;
                        v.getParent().requestDisallowInterceptTouchEvent(false);
                        history.endGesture(transform);
                        syncControlsToTransform(transform);
                        updateUndoRedoButtons();
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                        isDragging = false;
                        lastPinchDistance = 0.0f;
                        v.getParent().requestDisallowInterceptTouchEvent(false);
                        history.cancelGesture();
                        transform = history.getCurrent();
                        renderStickerPreview();
                        syncControlsToTransform(transform);
                        updateUndoRedoButtons();
                        return true;
                }
                return false;
            }

            private float pointerDistance(MotionEvent event) {
                float dx = event.getX(0) - event.getX(1);
                float dy = event.getY(0) - event.getY(1);
                return (float) Math.hypot(dx, dy);
            }
        });
    }

    private void renderStickerPreview() {
        if (cachedFrameBitmap == null || cachedFrameBitmap.isRecycled()) {
            stickerPreview.setImageDrawable(null);
            stickerEmpty.setVisibility(View.VISIBLE);
            updateTransformInfo();
            return;
        }
        stickerEmpty.setVisibility(View.GONE);
        try {
            Bitmap rendered = StickerFrameRenderer.render(cachedFrameBitmap, cachedFrameRotation, transform);
            stickerPreview.setImageBitmap(rendered);
            updateTransformInfo();
        } catch (Exception error) {
            Log.w("StickerSonoro", "Error al renderizar el sticker", error);
        }
    }

    private void updateTransformInfo() {
        if (stickerTransformInfo == null) return;
        String shapeName;
        switch (transform.getShape()) {
            case ROUNDED:
                shapeName = String.format(Locale.getDefault(), "Redondeada (%.0f px)",
                        transform.getCornerRadiusFraction() * StickerFrameGeometry.OUTPUT_SIZE);
                break;
            case CIRCLE:
                shapeName = "Circular";
                break;
            case SQUARE:
            default:
                shapeName = "Cuadrada";
                break;
        }
        String zoomText = String.format(Locale.getDefault(), "%.1f×", transform.getScale());
        String borderText = transform.getBorderWidthFraction() > 0.0f
                ? String.format(Locale.getDefault(), "%.0f px",
                        transform.getBorderWidthFraction() * StickerFrameGeometry.OUTPUT_SIZE)
                : "Desactivado";
        stickerTransformInfo.setText("Forma: " + shapeName + "  ·  Zoom: " + zoomText + "  ·  Borde: " + borderText);
    }

    private void extractCurrentFrame() {
        if (source == null) return;
        final Uri uri = source.uri;
        final int timestampMs = startMs;
        final long startUs = (long) timestampMs * 1_000L;
        final long durationUs = (long) source.durationMs * 1_000L;
        final long endUs = Math.min(startUs + 100_000L, Math.max(startUs + 50_000L, durationUs));
        if (endUs <= startUs) return;

        if (currentExtractorCancel != null) {
            currentExtractorCancel.set(true);
        }
        final AtomicBoolean cancel = new AtomicBoolean(false);
        currentExtractorCancel = cancel;

        worker.execute(() -> {
            try {
                FrameSamplingConfig config = new FrameSamplingConfig(startUs, endUs, 10, StickerFrameGeometry.OUTPUT_SIZE);
                VideoFrameExtractor.extract(this, uri, config, cancel::get, frame -> {
                    if (cancel.get()) return;
                    Bitmap raw = frame.getBitmap();
                    Bitmap copy = raw.copy(Bitmap.Config.ARGB_8888, false);
                    raw.recycle();
                    final int rotation = frame.getRotationDegrees();
                    cancel.set(true); // Se detiene la extracción tras obtener el fotograma

                    main.post(() -> {
                        if (isDestroyed() || currentExtractorCancel != cancel) {
                            copy.recycle();
                            return;
                        }
                        if (cachedFrameBitmap != null && !cachedFrameBitmap.isRecycled()) {
                            cachedFrameBitmap.recycle();
                        }
                        cachedFrameBitmap = copy;
                        cachedFrameRotation = rotation;
                        renderStickerPreview();
                    });
                });
            } catch (Exception error) {
                Log.w("StickerSonoro", "No se pudo extraer fotograma para vista previa", error);
                main.post(() -> {
                    if (!isDestroyed() && currentExtractorCancel == cancel && cachedFrameBitmap == null) {
                        stickerEmpty.setText("No se pudo obtener el fotograma de vista previa.");
                        stickerEmpty.setVisibility(View.VISIBLE);
                    }
                });
            }
        });
    }

    private void addPack() {
        Intent intent = new Intent("com.whatsapp.intent.action.ENABLE_STICKER_PACK")
                .setPackage("com.whatsapp")
                .putExtra("sticker_pack_id", StickerProvider.PACK)
                .putExtra("sticker_pack_name", StickerProvider.TITLE)
                .putExtra("sticker_pack_authority", getPackageName() + ".stickers");
        try {
            startActivityForResult(intent, ADD_PACK);
        } catch (android.content.ActivityNotFoundException error) {
            showStatus("Instala o actualiza WhatsApp Messenger para añadir el paquete Reacciones.");
        }
    }

    private void pickVideo() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("video/*");
        startActivityForResult(intent, PICK_VIDEO);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == ADD_PACK) {
            if (result == RESULT_OK) {
                showStatus("Reacciones está disponible en la bandeja de stickers de WhatsApp (paquete visual).");
            } else if (data != null && data.hasExtra("validation_error")) {
                showStatus("WhatsApp rechazó el paquete: " + data.getStringExtra("validation_error"));
            } else {
                showStatus("Se canceló la importación. Puedes volver a intentarlo.");
            }
            return;
        }
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (request == PICK_VIDEO) {
            try {
                getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (SecurityException error) {
                Log.d("StickerSonoro", "El proveedor solo otorga acceso temporal", error);
            }
            loadVideo(uri, 0, ClipBounds.MAX_CLIP_MS, null);
        } else if (request == SAVE_VIDEO && exported != null) {
            saveCopy(uri, exported);
        }
    }

    private void loadVideo(Uri uri, int start, int length, File restoredExport) {
        if (player != null) player.pause();
        setBusy(true);
        showStatus("Abriendo video…");
        worker.execute(() -> {
            try {
                Source loaded = readSource(uri);
                main.post(() -> {
                    if (isDestroyed()) return;
                    if (currentExtractorCancel != null) {
                        currentExtractorCancel.set(true);
                        currentExtractorCancel = null;
                    }
                    if (cachedFrameBitmap != null && !cachedFrameBitmap.isRecycled()) {
                        cachedFrameBitmap.recycle();
                    }
                    cachedFrameBitmap = null;
                    stickerPreview.setImageDrawable(null);
                    stickerEmpty.setText("Generando vista previa del sticker…");
                    stickerEmpty.setVisibility(View.VISIBLE);
                    source = loaded;
                    bounds = ClipBounds.forDuration(loaded.durationMs);
                    startMs = bounds.clampStart(start);
                    lengthMs = bounds.clampLength(startMs, length);
                    exported = restoredExport != null && restoredExport.isFile() ? restoredExport : null;
                    setBusy(false);
                    preparePreview();
                    extractCurrentFrame();
                    showStatus(loaded.hasAudio ? "" : "El video original no tiene pista de audio.");
                });
            } catch (Exception error) {
                Log.w("StickerSonoro", "Error al abrir el video", error);
                main.post(() -> {
                    if (isDestroyed()) return;
                    setBusy(false);
                    showStatus("No pude abrir el video. Prueba con un MP4 guardado en el teléfono.");
                });
            }
        });
    }

    private Source readSource(Uri uri) throws IOException {
        MediaMetadataRetriever metadata = new MediaMetadataRetriever();
        try {
            metadata.setDataSource(this, uri);
            String duration = metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            boolean video = "yes".equals(metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO));
            boolean audio = "yes".equals(metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO));
            long durationMs = duration == null ? 0 : Long.parseLong(duration);
            if (!video || durationMs <= 0 || durationMs > Integer.MAX_VALUE) {
                throw new IOException("El archivo no contiene un video de duración compatible");
            }
            return new Source(uri, displayName(uri), (int) durationMs, audio);
        } finally {
            metadata.release();
        }
    }

    private String displayName(Uri uri) {
        try (android.database.Cursor cursor = getContentResolver().query(
                uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst() && cursor.getString(0) != null) {
                return cursor.getString(0);
            }
        } catch (RuntimeException error) {
            Log.d("StickerSonoro", "Nombre de archivo no disponible", error);
        }
        return "Video importado";
    }

    private int minLength() {
        return bounds.minLengthMs();
    }

    private int maxStart() {
        return bounds.maxStartMs();
    }

    private int maxLength() {
        return bounds.maxLengthMs(startMs);
    }

    private MediaItem clip() {
        return new MediaItem.Builder()
                .setUri(source.uri)
                .setClippingConfiguration(new MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(startMs).setEndPositionMs(startMs + lengthMs).build())
                .build();
    }

    private void preparePreview() {
        if (player == null || source == null) return;
        player.setPlayWhenReady(false);
        player.setRepeatMode(Player.REPEAT_MODE_ONE);
        player.setMediaItem(exported != null
                ? MediaItem.fromUri(Uri.fromFile(exported)) : clip());
        player.prepare();
    }

    private void togglePreview() {
        if (player == null || source == null) return;
        if (player.isPlaying()) {
            player.pause();
        } else {
            if (player.getPlaybackState() == Player.STATE_ENDED) player.seekTo(0);
            player.play();
        }
    }

    private SeekBar slider(String description, boolean start) {
        SeekBar bar = new SeekBar(this);
        bar.setContentDescription(description);
        bar.setKeyProgressIncrement(100);
        bar.setProgressTintList(ColorStateList.valueOf(ACCENT));
        bar.setThumbTintList(ColorStateList.valueOf(ACCENT));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            private boolean dragging;

            @Override
            public void onProgressChanged(SeekBar seekBar, int value, boolean fromUser) {
                if (!fromUser || source == null) return;
                if (start) {
                    startMs = value;
                    lengthMs = Math.min(lengthMs, maxLength());
                } else {
                    lengthMs = minLength() + value;
                }
                exported = null;
                showStatus(source.hasAudio ? "" : "El video original no tiene pista de audio.");
                refresh();
                if (!dragging) {
                    preparePreview();
                    if (start) extractCurrentFrame();
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
                dragging = true;
                if (player != null) player.pause();
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                dragging = false;
                preparePreview();
                if (start) extractCurrentFrame();
            }
        });
        return bar;
    }

    private void exportVideo() {
        if (source == null || busy) return;
        File directory = new File(getCacheDir(), "exportaciones");
        if (!directory.isDirectory() && !directory.mkdirs()) {
            showStatus("No hay espacio disponible para crear el archivo.");
            return;
        }
        long oldest = System.currentTimeMillis() - 86_400_000L;
        File[] cached = directory.listFiles();
        if (cached != null) {
            for (File file : cached) {
                if (!file.equals(exported) && file.lastModified() < oldest) file.delete();
            }
        }
        if (player != null) {
            player.stop();
            player.clearMediaItems();
        }
        File output = new File(directory, "StickerSonoro-" + UUID.randomUUID() + ".mp4");
        pendingExport = output;
        progress.setIndeterminate(true);
        progress.setVisibility(View.VISIBLE);
        setBusy(true);
        showStatus("Creando el fragmento audiovisual con sonido…");

        EditedMediaItem edited = new EditedMediaItem.Builder(clip())
                .setEffects(new Effects(Collections.emptyList(), Collections.singletonList(
                        Presentation.createForWidthAndHeight(SIZE, SIZE, Presentation.LAYOUT_SCALE_TO_FIT))))
                .build();
        try {
            transformer = new Transformer.Builder(this)
                    .setVideoMimeType(MimeTypes.VIDEO_H264)
                    .setAudioMimeType(MimeTypes.AUDIO_AAC)
                    .setMaxDelayBetweenMuxerSamplesMs(EXPORT_SAMPLE_TIMEOUT_MS)
                    .addListener(new Transformer.Listener() {
                        @Override
                        public void onCompleted(Composition composition, ExportResult result) {
                            if (!output.isFile() || output.length() == 0 || result.videoMimeType == null) {
                                output.delete();
                                finishExport("La exportación no generó un video válido.");
                                return;
                            }
                            if (source.hasAudio && result.audioMimeType == null) {
                                output.delete();
                                finishExport("No se pudo conservar el audio. Prueba con un MP4 con audio AAC.");
                                return;
                            }
                            exported = output;
                            finishExport(result.audioMimeType != null
                                    ? "Clip con sonido listo para compartir (intermedio audiovisual)."
                                    : "Clip listo. El video original no tenía audio.");
                        }

                        @Override
                        public void onError(Composition composition, ExportResult result, ExportException error) {
                            Log.w("StickerSonoro", "Error de exportación", error);
                            output.delete();
                            finishExport("No se pudo crear el clip. Prueba con otro video o un fragmento más corto.");
                        }
                    }).build();
            transformer.start(edited, output.getAbsolutePath());
            main.post(updateProgress);
        } catch (RuntimeException error) {
            Log.w("StickerSonoro", "No se pudo iniciar la exportación", error);
            if (transformer != null) transformer.cancel();
            output.delete();
            finishExport("No se pudo iniciar la exportación.");
        }
    }

    private final Runnable updateProgress = new Runnable() {
        private final ProgressHolder holder = new ProgressHolder();

        @Override
        public void run() {
            if (transformer == null) return;
            if (transformer.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) {
                progress.setIndeterminate(false);
                progress.setProgress(holder.progress);
            }
            main.postDelayed(this, 250);
        }
    };

    private void finishExport(String message) {
        transformer = null;
        pendingExport = null;
        main.removeCallbacks(updateProgress);
        progress.setVisibility(View.GONE);
        setBusy(false);
        preparePreview();
        showStatus(message);
    }

    private void shareVideo() {
        if (exported == null) return;
        if (player != null) player.pause();
        Uri uri = FileProvider.getUriForFile(
                this, getPackageName() + ".files", exported, "StickerSonoro.mp4");
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("video/mp4");
        send.putExtra(Intent.EXTRA_STREAM, uri);
        send.setClipData(ClipData.newRawUri("Sticker Sonoro", uri));
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(send, "Compartir clip con sonido"));
    }

    private void chooseSaveLocation() {
        if (exported == null) return;
        Intent save = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        save.addCategory(Intent.CATEGORY_OPENABLE);
        save.setType("video/mp4");
        save.putExtra(Intent.EXTRA_TITLE, "StickerSonoro.mp4");
        startActivityForResult(save, SAVE_VIDEO);
    }

    private void saveCopy(Uri destination, File file) {
        setBusy(true);
        showStatus("Guardando video…");
        worker.execute(() -> {
            String message;
            try (InputStream input = new FileInputStream(file);
                 OutputStream output = getContentResolver().openOutputStream(destination, "wt")) {
                if (output == null) throw new IOException("No se pudo abrir el destino");
                byte[] buffer = new byte[64 * 1024];
                int count;
                while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
                message = "Video guardado.";
            } catch (IOException | RuntimeException error) {
                Log.w("StickerSonoro", "Error al guardar", error);
                message = "No se pudo guardar el archivo.";
            }
            String result = message;
            main.post(() -> {
                if (isDestroyed()) return;
                setBusy(false);
                showStatus(result);
            });
        });
    }

    private void undo() {
        if (history == null || !history.canUndo()) return;
        transform = history.undo();
        renderStickerPreview();
        syncControlsToTransform(transform);
        updateUndoRedoButtons();
    }

    private void redo() {
        if (history == null || !history.canRedo()) return;
        transform = history.redo();
        renderStickerPreview();
        syncControlsToTransform(transform);
        updateUndoRedoButtons();
    }

    private void updateUndoRedoButtons() {
        if (undoButton != null) {
            undoButton.setEnabled(!busy && history != null && history.canUndo());
        }
        if (redoButton != null) {
            redoButton.setEnabled(!busy && history != null && history.canRedo());
        }
    }

    private void syncControlsToTransform(StickerEditTransform t) {
        if (controlsView == null || t == null) return;
        int shapeType = t.getShape() == StickerEditTransform.Shape.ROUNDED
                ? StickerEditorControlsView.SHAPE_ROUNDED
                : (t.getShape() == StickerEditTransform.Shape.CIRCLE
                ? StickerEditorControlsView.SHAPE_CIRCLE
                : StickerEditorControlsView.SHAPE_SQUARE);
        int radiusDp = Math.round(t.getCornerRadiusFraction() * StickerFrameGeometry.OUTPUT_SIZE);
        int borderDp = Math.round(t.getBorderWidthFraction() * StickerFrameGeometry.OUTPUT_SIZE);

        controlsView.setShape(shapeType, Math.min(StickerEditorControlsView.MAX_CORNER_RADIUS_DP, radiusDp));
        controlsView.setZoom(t.getScale());
        controlsView.setBorder(t.getBorderWidthFraction() > 0.0f,
                Math.min(StickerEditorControlsView.MAX_BORDER_WIDTH_DP, borderDp), t.getBorderColorArgb());
    }

    private static Bundle bundleForTransform(StickerEditTransform t) {
        Bundle b = new Bundle();
        b.putFloat("scale", t.getScale());
        b.putFloat("pan_x", t.getPanX());
        b.putFloat("pan_y", t.getPanY());
        b.putInt("shape", t.getShape().ordinal());
        b.putFloat("radius", t.getCornerRadiusFraction());
        b.putFloat("border_width", t.getBorderWidthFraction());
        b.putInt("border_color", t.getBorderColorArgb());
        return b;
    }

    private static StickerEditTransform transformFromBundle(Bundle b) {
        if (b == null) return StickerEditTransform.defaults();
        float scale = b.getFloat("scale", 1.0f);
        float panX = b.getFloat("pan_x", 0.0f);
        float panY = b.getFloat("pan_y", 0.0f);
        int shapeOrdinal = b.getInt("shape", 0);
        float radius = b.getFloat("radius", 0.125f);
        float borderWidth = b.getFloat("border_width", 0.0f);
        int borderColor = b.getInt("border_color", 0xfff4ff85);
        StickerEditTransform.Shape shape;
        if (shapeOrdinal >= 0 && shapeOrdinal < StickerEditTransform.Shape.values().length) {
            shape = StickerEditTransform.Shape.values()[shapeOrdinal];
        } else {
            shape = StickerEditTransform.Shape.SQUARE;
        }
        return StickerEditTransform.defaults()
                .withScale(scale)
                .withPan(panX, panY)
                .withShape(shape)
                .withCornerRadiusFraction(radius)
                .withBorderWidthFraction(borderWidth)
                .withBorderColorArgb(borderColor);
    }

    private void refresh() {
        boolean loaded = source != null;
        boolean ready = loaded && !busy;
        boolean hasExport = exported != null;

        importButton.setEnabled(!busy);
        previewButton.setEnabled(ready && player != null);
        previewButton.setText(player != null && player.isPlaying() ? "Pausar" : "Reproducir");
        exportButton.setEnabled(ready);
        shareButton.setEnabled(hasExport && !busy);
        saveButton.setEnabled(hasExport && !busy);
        addPackButton.setEnabled(!busy);
        updateUndoRedoButtons();

        fileName.setVisibility(loaded ? View.VISIBLE : View.GONE);
        audioBadge.setVisibility(loaded ? View.VISIBLE : View.GONE);
        playerView.setVisibility(loaded ? View.VISIBLE : View.INVISIBLE);
        empty.setVisibility(loaded ? View.GONE : View.VISIBLE);
        stickerEmpty.setVisibility(cachedFrameBitmap != null ? View.GONE : View.VISIBLE);

        startSlider.setEnabled(ready && maxStart() > 0);
        durationSlider.setEnabled(ready && maxLength() > minLength());
        clipRange.setText(loaded ? time(startMs) + " a " + time(startMs + lengthMs)
                + " de " + time(source.durationMs) : "Selecciona el inicio y la duración.");

        if (!loaded) return;

        fileName.setText(source.name);
        audioBadge.setText(source.hasAudio ? "Pista de audio: Detectada" : "Pista de audio: No contiene audio");
        startLabel.setText("Inicio · " + time(startMs));
        durationLabel.setText("Duración · " + time(lengthMs));
        startSlider.setMax(maxStart());
        startSlider.setProgress(startMs);
        durationSlider.setMax(maxLength() - minLength());
        durationSlider.setProgress(lengthMs - minLength());
    }

    private void setBusy(boolean value) {
        busy = value;
        refresh();
    }

    private void showStatus(String message) {
        status.setText(message);
        status.setVisibility(message.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private String time(int millis) {
        return String.format(Locale.getDefault(), "%d:%02d.%02d", millis / 60_000,
                (millis / 1_000) % 60, (millis / 10) % 100);
    }

    private int dp(int value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                getResources().getDisplayMetrics()));
    }

    private TextView label(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        return view;
    }

    private Button button(String value, boolean primary, Runnable action) {
        Button button = new Button(this);
        button.setAllCaps(false);
        button.setText(value);
        button.setTextSize(14);
        int[] enabled = {android.R.attr.state_enabled};
        int[] disabled = {-android.R.attr.state_enabled};
        button.setTextColor(new ColorStateList(new int[][]{disabled, enabled},
                new int[]{0xff656960, primary ? BACKGROUND : TEXT}));
        StateListDrawable background = new StateListDrawable();
        background.addState(disabled, shape(0xff1e201c, 12, 0));
        background.addState(new int[]{android.R.attr.state_pressed},
                shape(primary ? 0xffc6d163 : 0xff404638, 12, 0));
        background.addState(new int[]{android.R.attr.state_focused},
                shape(primary ? ACCENT : 0xff2c3129, 12, 0xfff4ff85));
        background.addState(new int[]{}, shape(primary ? ACCENT : 0xff2c3129, 12, 0));
        button.setBackground(background);
        button.setStateListAnimator(null);
        button.setMinHeight(dp(48));
        button.setMinimumWidth(dp(48));
        button.setPadding(dp(12), dp(4), dp(12), dp(4));
        button.setOnClickListener(view -> action.run());
        return button;
    }

    private LinearLayout createCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        card.setBackground(shape(PANEL, 18, PANEL_BORDER));
        return card;
    }

    private GradientDrawable shape(int color, int radius, int border) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        if (border != 0) drawable.setStroke(dp(1), border);
        return drawable;
    }

    private Drawable createCheckerboardDrawable() {
        int tileSize = dp(12);
        Bitmap bitmap = Bitmap.createBitmap(tileSize * 2, tileSize * 2, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint p1 = new Paint();
        p1.setColor(0xff181b18);
        Paint p2 = new Paint();
        p2.setColor(0xff222622);
        canvas.drawRect(0, 0, tileSize, tileSize, p1);
        canvas.drawRect(tileSize, tileSize, tileSize * 2, tileSize * 2, p1);
        canvas.drawRect(tileSize, 0, tileSize * 2, tileSize, p2);
        canvas.drawRect(0, tileSize, tileSize, tileSize * 2, p2);
        BitmapDrawable drawable = new BitmapDrawable(getResources(), bitmap);
        drawable.setTileModeXY(Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
        return drawable;
    }

    private LinearLayout row() {
        return new LinearLayout(this);
    }

    private void pair(LinearLayout row, View first, View second) {
        LinearLayout.LayoutParams left = new LinearLayout.LayoutParams(0, -2, 1);
        left.setMarginEnd(dp(8));
        row.addView(first, left);
        row.addView(second, new LinearLayout.LayoutParams(0, -2, 1));
    }

    private void add(LinearLayout parent, View view, int margin) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(margin);
        parent.addView(view, params);
    }

    private static final class Source {
        final Uri uri;
        final String name;
        final int durationMs;
        final boolean hasAudio;

        Source(Uri uri, String name, int durationMs, boolean hasAudio) {
            this.uri = uri;
            this.name = name;
            this.durationMs = durationMs;
            this.hasAudio = hasAudio;
        }
    }
}
