package com.stickersonoro.editor;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ImageDecoder;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.AnimatedImageDrawable;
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
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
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

import com.stickersonoro.editor.media.AnimatedWebpExportCoordinator;
import com.stickersonoro.editor.media.audio.AudioClipExtractor;
import com.stickersonoro.editor.persistence.StickerDraft;
import com.stickersonoro.editor.persistence.StickerDraftId;
import com.stickersonoro.editor.persistence.StickerDraftRepository;
import com.stickersonoro.editor.persistence.StickerLocalPackage;
import com.stickersonoro.editor.persistence.StickerLocalPackageRepository;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.ByteArrayOutputStream;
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
    private ExoPlayer stickerAudioPlayer;
    private AnimatedImageDrawable animatedStickerDrawable;
    private TextView empty;
    private TextView fileName;
    private TextView audioBadge;

    // Vistas - Selección de fragmento
    private TextView clipRange;
    private TextView startLabel;
    private TextView durationLabel;
    private SeekBar startSlider;
    private SeekBar durationSlider;
    private StickerTimelineView timelineView;

    // Vistas - Acciones y estado
    private Button undoButton;
    private Button redoButton;
    private Button importButton;
    private Button previewButton;
    private Button exportButton;
    private Button shareButton;
    private Button saveButton;
    private Button addPackButton;
    private Button createStickerButton;
    private Button playStickerButton;
    private Button muteStickerButton;
    private SeekBar stickerVolumeSlider;
    private LinearLayout stickerLibraryItems;
    private TextView stickerLibraryStatus;
    private LinearLayout stickerPackageItems;
    private TextView stickerPackageStatus;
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
    private File pendingStickerWebp;
    private File pendingStickerAudio;
    private File stickerWebp;
    private File stickerAudio;
    private AtomicBoolean stickerExportCancel;
    private boolean stickerAudioMuted;
    private float stickerAudioVolume = 1f;

    // Estado visual del sticker e historial
    private StickerEditTransform transform = StickerEditTransform.defaults();
    private StickerEditorHistory history = new StickerEditorHistory(StickerEditTransform.defaults());
    private Bitmap cachedFrameBitmap;
    private int cachedFrameRotation = 0;
    private AtomicBoolean currentExtractorCancel;
    private AtomicBoolean timelineThumbnailCancel;
    private final List<Bitmap> timelineThumbnails = new ArrayList<>();
    private final List<Bitmap> stickerLibraryThumbnails = new ArrayList<>();
    private final List<LibraryEntry> stickerLibraryEntries = new ArrayList<>();
    private final Runnable updateTimelinePlayhead = new Runnable() {
        @Override public void run() {
            if (player == null || source == null || timelineView == null || !player.isPlaying()) return;
            timelineView.setPlayheadMs(startMs + (int) player.getCurrentPosition());
            main.postDelayed(this, 100);
        }
    };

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
        String savedStickerWebp = savedState.getString("sticker_webp");
        String savedStickerAudio = savedState.getString("sticker_audio");
        stickerWebp = savedStickerWebp == null ? null : new File(savedStickerWebp);
        stickerAudio = savedStickerAudio == null ? null : new File(savedStickerAudio);
        if (stickerWebp != null && !stickerWebp.isFile()) stickerWebp = null;
        if (stickerAudio != null && !stickerAudio.isFile()) stickerAudio = null;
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
        stickerAudioPlayer = new ExoPlayer.Builder(this).build();
        stickerAudioPlayer.setVolume(stickerAudioMuted ? 0f : stickerAudioVolume);
        stickerAudioPlayer.addListener(new Player.Listener() {
            @Override public void onIsPlayingChanged(boolean isPlaying) { refresh(); }
        });
        loadStickerLibrary();
        player.addListener(new Player.Listener() {
            @Override
            public void onIsPlayingChanged(boolean isPlaying) {
                main.removeCallbacks(updateTimelinePlayhead);
                if (isPlaying) main.post(updateTimelinePlayhead);
                else if (source != null) timelineView.setPlayheadMs(startMs + (int) player.getCurrentPosition());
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
        if (stickerAudioPlayer != null) {
            stickerAudioPlayer.release();
            stickerAudioPlayer = null;
        }
        stopAnimatedSticker();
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
        if (stickerWebp != null && stickerWebp.isFile()) out.putString("sticker_webp", stickerWebp.getAbsolutePath());
        if (stickerAudio != null && stickerAudio.isFile()) out.putString("sticker_audio", stickerAudio.getAbsolutePath());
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
        if (timelineThumbnailCancel != null) timelineThumbnailCancel.set(true);
        if (stickerExportCancel != null) stickerExportCancel.set(true);
        if (transformer != null) transformer.cancel();
        if (pendingExport != null) pendingExport.delete();
        if (pendingStickerWebp != null) pendingStickerWebp.delete();
        if (pendingStickerAudio != null) pendingStickerAudio.delete();
        if (cachedFrameBitmap != null && !cachedFrameBitmap.isRecycled()) {
            cachedFrameBitmap.recycle();
            cachedFrameBitmap = null;
        }
        main.removeCallbacksAndMessages(null);
        releaseTimelineThumbnails();
        releaseStickerLibraryThumbnails();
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
        TextView stickerNotice = label("Vista previa del sticker. El WebP animado y el audio se guardan juntos en el dispositivo; el soporte de audio para paquetes externos aún no tiene una API pública.", 12, MUTED, false);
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

        timelineView = new StickerTimelineView(this);
        timelineView.setOnRangeChangeListener(this::onTimelineRangeChanged);
        LinearLayout.LayoutParams timelineParams = new LinearLayout.LayoutParams(-1, dp(88));
        timelineParams.topMargin = dp(8);
        clipPanel.addView(timelineView, timelineParams);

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
        add(exportCard, label("El MP4 es un video intermedio. Crea y reproduce aquí el borrador animado con audio; Añadir a WhatsApp usa el paquete visual estándar y no incluye sonido.", 12, MUTED, false), 4);

        exportButton = button("Crear clip con sonido (MP4 intermedio)", true, this::exportVideo);
        add(exportCard, exportButton, 8);

        LinearLayout outputActions = row();
        shareButton = button("Compartir", false, this::shareVideo);
        saveButton = button("Guardar MP4", false, this::chooseSaveLocation);
        pair(outputActions, shareButton, saveButton);
        add(exportCard, outputActions, 8);

        createStickerButton = button("Crear borrador animado con audio", true, this::createAnimatedSticker);
        add(exportCard, createStickerButton, 8);
        playStickerButton = button("Reproducir sticker con sonido", false, this::toggleStickerPreview);
        add(exportCard, playStickerButton, 6);
        muteStickerButton = button("Silenciar audio", false, this::toggleStickerMute);
        add(exportCard, muteStickerButton, 4);
        stickerVolumeSlider = new SeekBar(this);
        stickerVolumeSlider.setMax(100);
        stickerVolumeSlider.setProgress(100);
        stickerVolumeSlider.setContentDescription("Volumen del audio del sticker");
        stickerVolumeSlider.setMinimumHeight(dp(48));
        stickerVolumeSlider.setProgressTintList(ColorStateList.valueOf(ACCENT));
        stickerVolumeSlider.setThumbTintList(ColorStateList.valueOf(ACCENT));
        stickerVolumeSlider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                stickerAudioVolume = progress / 100f;
                applyStickerAudioVolume();
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) { }
            @Override public void onStopTrackingTouch(SeekBar seekBar) { }
        });
        add(exportCard, stickerVolumeSlider, 0);

        addPackButton = button("Añadir Reacciones a WhatsApp (Paquete visual)", false, this::addPack);
        add(exportCard, addPackButton, 8);

        LinearLayout libraryCard = createCard();
        add(column, libraryCard, 12);
        add(libraryCard, label("Mis stickers", 18, TEXT, true), 0);
        add(libraryCard, label("Borradores guardados en este dispositivo. La colección local conserva el audio por separado.",
                12, MUTED, false), 4);
        stickerLibraryStatus = label("Todavía no hay borradores guardados.", 13, MUTED, false);
        add(libraryCard, stickerLibraryStatus, 8);
        Button createLocalPackageButton = button("Crear paquete local", false,
                () -> showCreateLocalPackageDialog(null));
        add(libraryCard, createLocalPackageButton, 8);
        HorizontalScrollView libraryScroll = new HorizontalScrollView(this);
        libraryScroll.setHorizontalScrollBarEnabled(false);
        stickerLibraryItems = new LinearLayout(this);
        stickerLibraryItems.setOrientation(LinearLayout.HORIZONTAL);
        libraryScroll.addView(stickerLibraryItems, new HorizontalScrollView.LayoutParams(-2, -2));
        libraryCard.addView(libraryScroll, new LinearLayout.LayoutParams(-1, -2));
        stickerPackageStatus = label("Aún no hay paquetes locales.", 13, MUTED, false);
        add(libraryCard, stickerPackageStatus, 12);
        stickerPackageItems = new LinearLayout(this);
        stickerPackageItems.setOrientation(LinearLayout.VERTICAL);
        add(libraryCard, stickerPackageItems, 0);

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
                invalidateStickerOutput();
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
                invalidateStickerOutput();
                renderStickerPreview();
            }

            @Override
            public void onPanStep(int stepX, int stepY) {
                transform = EditorTransformBridge.applyPanStep(transform, stepX, stepY, EditorTransformBridge.DEFAULT_PAN_STEP);
                history.push(transform);
                updateUndoRedoButtons();
                invalidateStickerOutput();
                renderStickerPreview();
            }

            @Override
            public void onResetFraming() {
                transform = EditorTransformBridge.resetFraming(transform);
                history.push(transform);
                updateUndoRedoButtons();
                invalidateStickerOutput();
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
                invalidateStickerOutput();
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
        invalidateStickerOutput();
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
                    if (timelineThumbnailCancel != null) timelineThumbnailCancel.set(true);
                    releaseTimelineThumbnails();
                    timelineView.setThumbnails(null);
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
                    timelineView.setSelection(loaded.durationMs, startMs, lengthMs);
                    loadTimelineThumbnails(loaded);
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

    private void loadTimelineThumbnails(Source selectedSource) {
        if (timelineThumbnailCancel != null) timelineThumbnailCancel.set(true);
        AtomicBoolean cancel = new AtomicBoolean(false);
        timelineThumbnailCancel = cancel;
        worker.execute(() -> {
            List<Bitmap> decoded = new ArrayList<>();
            MediaMetadataRetriever retriever = new MediaMetadataRetriever();
            try {
                retriever.setDataSource(this, selectedSource.uri);
                int count = Math.max(2, Math.min(12, (int) Math.ceil(selectedSource.durationMs / 1_500.0)));
                for (int i = 0; i < count && !cancel.get(); i++) {
                    long timeUs = selectedSource.durationMs * 1_000L * i / count;
                    Bitmap frame = retriever.getScaledFrameAtTime(timeUs,
                            MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 128, 128);
                    if (frame != null) decoded.add(frame);
                }
            } catch (RuntimeException error) {
                Log.w("StickerSonoro", "No se pudieron generar miniaturas de la línea de tiempo", error);
            } finally {
                try {
                    retriever.release();
                } catch (IOException error) {
                    Log.d("StickerSonoro", "No se pudo liberar el decodificador de miniaturas", error);
                }
            }
            main.post(() -> {
                if (isDestroyed() || cancel.get() || source != selectedSource) {
                    recycleBitmaps(decoded);
                    return;
                }
                releaseTimelineThumbnails();
                timelineThumbnails.addAll(decoded);
                timelineView.setThumbnails(timelineThumbnails);
            });
        });
    }

    private void releaseTimelineThumbnails() {
        recycleBitmaps(timelineThumbnails);
        timelineThumbnails.clear();
    }

    private static void recycleBitmaps(List<Bitmap> bitmaps) {
        for (Bitmap bitmap : bitmaps) {
            if (bitmap != null && !bitmap.isRecycled()) bitmap.recycle();
        }
    }

    private void releaseStickerLibraryThumbnails() {
        recycleBitmaps(stickerLibraryThumbnails);
        stickerLibraryThumbnails.clear();
    }

    private void loadStickerLibrary() {
        if (stickerLibraryItems == null) return;
        stickerLibraryStatus.setText("Cargando stickers guardados…");
        worker.execute(() -> {
            List<LibraryEntry> entries = new ArrayList<>();
            String failure = null;
            try {
                StickerDraftRepository repository = new StickerDraftRepository(getFilesDir());
                for (StickerDraft draft : repository.listAll()) {
                    if (draft.getWebpPath().isEmpty() || draft.getAudioPath().isEmpty()
                            || draft.getThumbnailPath().isEmpty()) continue;
                    File webp = repository.resolveAsset(draft.getId(), draft.getWebpPath()).toFile();
                    File audio = repository.resolveAsset(draft.getId(), draft.getAudioPath()).toFile();
                    File thumbnailFile = repository.resolveAsset(draft.getId(), draft.getThumbnailPath()).toFile();
                    if (!webp.isFile() || !audio.isFile() || !thumbnailFile.isFile()) continue;
                    Bitmap thumbnail = BitmapFactory.decodeFile(thumbnailFile.getAbsolutePath());
                    if (thumbnail != null) entries.add(new LibraryEntry(draft, webp, audio, thumbnail));
                }
            } catch (IOException | RuntimeException error) {
                Log.w("StickerSonoro", "No se pudo cargar la colección local", error);
                failure = "No se pudo cargar la colección local.";
            }
            String errorText = failure;
            main.post(() -> {
                if (isDestroyed()) {
                    for (LibraryEntry entry : entries) entry.thumbnail.recycle();
                    return;
                }
                if (errorText != null) {
                    for (LibraryEntry entry : entries) {
                        if (!entry.thumbnail.isRecycled()) entry.thumbnail.recycle();
                    }
                    stickerLibraryStatus.setText(errorText);
                    return;
                }
                releaseStickerLibraryThumbnails();
                stickerLibraryEntries.clear();
                stickerLibraryItems.removeAllViews();
                stickerLibraryStatus.setText(entries.isEmpty()
                        ? "Todavía no hay borradores guardados."
                        : entries.size() + (entries.size() == 1 ? " borrador guardado" : " borradores guardados"));
                for (LibraryEntry entry : entries) {
                    stickerLibraryThumbnails.add(entry.thumbnail);
                    stickerLibraryEntries.add(entry);
                    LinearLayout item = new LinearLayout(this);
                    item.setOrientation(LinearLayout.VERTICAL);
                    item.setPadding(dp(6), dp(4), dp(10), dp(4));
                    ImageView thumbnail = new ImageView(this);
                    thumbnail.setImageBitmap(entry.thumbnail);
                    thumbnail.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    thumbnail.setContentDescription("Miniatura del sticker guardado");
                    item.addView(thumbnail, new LinearLayout.LayoutParams(dp(96), dp(96)));
                    TextView title = label("Fragmento " + time((int) entry.draft.getClipDurationMs()), 12, MUTED, false);
                    item.addView(title, new LinearLayout.LayoutParams(dp(120), -2));
                    Button play = button("Reproducir con sonido", false, () -> {
                        stickerWebp = entry.webp;
                        stickerAudio = entry.audio;
                        playStickerPreview();
                    });
                    play.setContentDescription("Reproducir animación y sonido del sticker guardado");
                    item.addView(play, new LinearLayout.LayoutParams(dp(132), -2));
                    Button assign = button("Añadir a paquete", false,
                            () -> chooseLocalPackageForSticker(entry));
                    assign.setContentDescription("Añadir sticker guardado a un paquete local");
                    item.addView(assign, new LinearLayout.LayoutParams(dp(132), -2));
                    Button exportWebp = button("Exportar WebP visual", false,
                            () -> shareStickerWebp(entry));
                    exportWebp.setContentDescription(
                            "Compartir solo la animación WebP, sin audio; no es un sticker sonoro nativo");
                    item.addView(exportWebp, new LinearLayout.LayoutParams(dp(132), -2));
                    stickerLibraryItems.addView(item, new LinearLayout.LayoutParams(-2, -2));
                }
                loadLocalPackages();
            });
        });
    }

    private void loadLocalPackages() {
        if (stickerPackageItems == null) return;
        stickerPackageStatus.setText("Cargando paquetes locales…");
        worker.execute(() -> {
            List<StickerLocalPackage> packages;
            try {
                packages = new StickerLocalPackageRepository(getFilesDir()).listAll();
            } catch (IOException | RuntimeException error) {
                Log.w("StickerSonoro", "No se pudieron leer los paquetes locales", error);
                main.post(() -> {
                    if (!isDestroyed()) stickerPackageStatus.setText("No se pudieron cargar los paquetes locales.");
                });
                return;
            }
            main.post(() -> {
                if (isDestroyed()) return;
                stickerPackageItems.removeAllViews();
                stickerPackageStatus.setText(packages.isEmpty()
                        ? "Aún no hay paquetes locales. No se instalan en WhatsApp."
                        : "Agrupaciones locales · el audio no se importa a WhatsApp mediante paquetes estándar.");
                for (StickerLocalPackage pack : packages) {
                    LinearLayout card = createCard();
                    add(stickerPackageItems, card, 8);
                    add(card, label(pack.getName(), 15, TEXT, true), 0);
                    String progressText = pack.getStickerCount() + " de 3 mínimos visuales · "
                            + pack.getStickerCount() + "/" + StickerLocalPackageRepository.MAX_STICKERS
                            + " capacidad local · " + pack.getAuthor() + " · " + pack.getEmojis();
                    add(card, label(progressText, 12, MUTED, false), 4);
                    HorizontalScrollView membersScroll = new HorizontalScrollView(this);
                    membersScroll.setHorizontalScrollBarEnabled(false);
                    LinearLayout members = new LinearLayout(this);
                    members.setOrientation(LinearLayout.HORIZONTAL);
                    for (StickerDraftId stickerId : pack.getStickerIds()) {
                        LibraryEntry member = findLibraryEntry(stickerId);
                        if (member == null) continue;
                        LinearLayout tile = new LinearLayout(this);
                        tile.setOrientation(LinearLayout.VERTICAL);
                        tile.setPadding(dp(4), dp(4), dp(8), dp(4));
                        ImageView image = new ImageView(this);
                        image.setImageBitmap(member.thumbnail);
                        image.setContentDescription("Sticker asignado a " + pack.getName());
                        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
                        tile.addView(image, new LinearLayout.LayoutParams(dp(64), dp(64)));
                        Button remove = button("Quitar", false,
                                () -> removeStickerFromLocalPackage(pack, stickerId));
                        tile.addView(remove, new LinearLayout.LayoutParams(dp(76), -2));
                        members.addView(tile, new LinearLayout.LayoutParams(-2, -2));
                    }
                    membersScroll.addView(members, new HorizontalScrollView.LayoutParams(-2, -2));
                    card.addView(membersScroll, new LinearLayout.LayoutParams(-1, -2));
                    Button delete = button("Eliminar paquete local", false,
                            () -> confirmDeleteLocalPackage(pack));
                    card.addView(delete, new LinearLayout.LayoutParams(-1, -2));
                }
            });
        });
    }

    private LibraryEntry findLibraryEntry(StickerDraftId id) {
        for (LibraryEntry entry : stickerLibraryEntries) {
            if (entry.draft.getId().equals(id)) return entry;
        }
        return null;
    }

    private void chooseLocalPackageForSticker(LibraryEntry entry) {
        worker.execute(() -> {
            List<StickerLocalPackage> packages;
            try {
                packages = new StickerLocalPackageRepository(getFilesDir()).listAll();
            } catch (IOException | RuntimeException error) {
                main.post(() -> showStatus("No se pudieron cargar los paquetes locales."));
                return;
            }
            main.post(() -> {
                if (isDestroyed()) return;
                if (packages.isEmpty()) {
                    showCreateLocalPackageDialog(entry);
                    return;
                }
                String[] labels = new String[packages.size() + 1];
                for (int i = 0; i < packages.size(); i++) {
                    StickerLocalPackage pack = packages.get(i);
                    labels[i] = pack.getName() + " · " + pack.getStickerCount() + "/"
                            + StickerLocalPackageRepository.MAX_STICKERS;
                }
                labels[packages.size()] = "Crear paquete local…";
                new AlertDialog.Builder(this)
                        .setTitle("Añadir a un paquete local")
                        .setItems(labels, (dialog, which) -> {
                            if (which == packages.size()) showCreateLocalPackageDialog(entry);
                            else addStickerToLocalPackage(packages.get(which), entry);
                        }).show();
            });
        });
    }

    private void showCreateLocalPackageDialog(LibraryEntry initialEntry) {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(20), dp(8), dp(20), 0);
        TextView explanation = label(
                "Guarda y organiza stickers con audio en este dispositivo. No crea un paquete sonoro de WhatsApp.",
                13, MUTED, false);
        form.addView(explanation);
        EditText name = packageField("Nombre del paquete", 64);
        EditText author = packageField("Autor", 64);
        EditText emojis = packageField("Emojis", 32);
        form.addView(name);
        form.addView(author);
        form.addView(emojis);
        new AlertDialog.Builder(this)
                .setTitle("Crear paquete local")
                .setView(form)
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Crear", (dialog, which) -> {
                    worker.execute(() -> {
                        try {
                            StickerLocalPackage created = new StickerLocalPackageRepository(getFilesDir())
                                    .create(name.getText().toString(), author.getText().toString(), emojis.getText().toString());
                            if (initialEntry != null) {
                                created = new StickerLocalPackageRepository(getFilesDir())
                                        .addSticker(created.getId(), initialEntry.draft.getId());
                            }
                            main.post(() -> {
                                if (isDestroyed()) return;
                                showStatus("Paquete local guardado; todavía no se puede importar con audio a WhatsApp.");
                                loadLocalPackages();
                            });
                        } catch (IOException | IllegalArgumentException error) {
                            Log.w("StickerSonoro", "No se pudo guardar el paquete local", error);
                            main.post(() -> showStatus("Revisa el nombre, autor y emojis del paquete e inténtalo de nuevo."));
                        }
                    });
                }).show();
    }

    private EditText packageField(String hint, int maxLength) {
        EditText field = new EditText(this);
        field.setSingleLine(true);
        field.setHint(hint);
        field.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(maxLength)});
        field.setMinimumHeight(dp(48));
        return field;
    }

    private void addStickerToLocalPackage(StickerLocalPackage pack, LibraryEntry entry) {
        worker.execute(() -> {
            try {
                new StickerLocalPackageRepository(getFilesDir()).addSticker(pack.getId(), entry.draft.getId());
                main.post(() -> {
                    if (isDestroyed()) return;
                    showStatus("Sticker añadido a " + pack.getName() + " (paquete local).");
                    loadLocalPackages();
                });
            } catch (IOException error) {
                main.post(() -> showStatus("No se pudo añadir el sticker. Comprueba que el paquete tenga menos de 30."));
            }
        });
    }

    private void removeStickerFromLocalPackage(StickerLocalPackage pack, StickerDraftId stickerId) {
        worker.execute(() -> {
            try {
                new StickerLocalPackageRepository(getFilesDir()).removeSticker(pack.getId(), stickerId);
                main.post(() -> {
                    if (isDestroyed()) return;
                    showStatus("Sticker quitado del paquete local.");
                    loadLocalPackages();
                });
            } catch (IOException error) {
                main.post(() -> showStatus("No se pudo actualizar el paquete local."));
            }
        });
    }

    private void shareStickerWebp(LibraryEntry entry) {
        if (entry == null || !entry.webp.isFile()) {
            showStatus("La animación guardada ya no está disponible.");
            return;
        }
        worker.execute(() -> {
            File shareDirectory = new File(getCacheDir(), "exportaciones");
            File shareFile = new File(shareDirectory,
                    "StickerSonoro-" + UUID.randomUUID() + ".webp");
            try {
                if (!shareDirectory.isDirectory() && !shareDirectory.mkdirs()) {
                    throw new IOException("No se pudo crear la carpeta temporal de exportación.");
                }
                try (InputStream input = new FileInputStream(entry.webp);
                     OutputStream output = new java.io.FileOutputStream(shareFile)) {
                    byte[] buffer = new byte[8192];
                    int read;
                    while ((read = input.read(buffer)) != -1) output.write(buffer, 0, read);
                    output.flush();
                }
                main.post(() -> {
                    if (isDestroyed()) {
                        shareFile.delete();
                        return;
                    }
                    Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".files",
                            shareFile, "StickerSonoro.webp");
                    Intent send = new Intent(Intent.ACTION_SEND);
                    send.setType("image/webp");
                    send.putExtra(Intent.EXTRA_STREAM, uri);
                    send.setClipData(ClipData.newRawUri("Animación WebP sin audio", uri));
                    send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    showStatus("Se comparte solo la capa visual WebP; el audio permanece en Mis stickers.");
                    startActivity(Intent.createChooser(send, "Compartir WebP visual (sin audio)"));
                });
            } catch (IOException | RuntimeException error) {
                Log.w("StickerSonoro", "No se pudo preparar la exportación WebP", error);
                shareFile.delete();
                main.post(() -> showStatus("No se pudo exportar la capa visual WebP."));
            }
        });
    }

    private void confirmDeleteLocalPackage(StickerLocalPackage pack) {
        new AlertDialog.Builder(this)
                .setTitle("Eliminar paquete local")
                .setMessage("Se quitará la agrupación «" + pack.getName()
                        + "». Los stickers guardados individualmente se conservarán.\n\nEsto no modifica WhatsApp.")
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Eliminar", (dialog, which) -> worker.execute(() -> {
                    try {
                        new StickerLocalPackageRepository(getFilesDir()).delete(pack.getId());
                        main.post(() -> {
                            if (isDestroyed()) return;
                            showStatus("Paquete local eliminado; los stickers individuales se conservaron.");
                            loadLocalPackages();
                        });
                    } catch (IOException error) {
                        main.post(() -> showStatus("No se pudo eliminar el paquete local."));
                    }
                })).show();
    }

    private static final class LibraryEntry {
        final StickerDraft draft;
        final File webp;
        final File audio;
        final Bitmap thumbnail;
        LibraryEntry(StickerDraft draft, File webp, File audio, Bitmap thumbnail) {
            this.draft = draft;
            this.webp = webp;
            this.audio = audio;
            this.thumbnail = thumbnail;
        }
    }

    private void onTimelineRangeChanged(int requestedStartMs, int requestedLengthMs) {
        if (source == null || busy) return;
        int nextStart = bounds.clampStart(requestedStartMs);
        int nextLength = bounds.clampLength(nextStart, requestedLengthMs);
        boolean startChanged = nextStart != startMs;
        startMs = nextStart;
        lengthMs = nextLength;
        exported = null;
        invalidateStickerOutput();
        preparePreview();
        if (startChanged) extractCurrentFrame();
        refresh();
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
                invalidateStickerOutput();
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

    private void createAnimatedSticker() {
        if (source == null || busy) return;
        if (!source.hasAudio) {
            showStatus("El video no tiene audio; importa un video con sonido para crear este borrador.");
            return;
        }
        if (cachedFrameBitmap == null || cachedFrameBitmap.isRecycled()) {
            showStatus("Espera a que termine de cargar la vista previa del video.");
            return;
        }
        final Source selectedSource = source;
        final int selectedStartMs = startMs;
        final int selectedLengthMs = lengthMs;
        final int selectedFrameRotation = cachedFrameRotation;
        final StickerEditTransform selectedTransform = transform;
        final StickerDraftId draftId = StickerDraftId.generate();
        final Bitmap thumbnailFrame = cachedFrameBitmap.copy(Bitmap.Config.ARGB_8888, false);
        if (thumbnailFrame == null) {
            showStatus("No se pudo preparar la miniatura del sticker.");
            return;
        }
        final AtomicBoolean cancel = new AtomicBoolean(false);
        stickerExportCancel = cancel;

        File directory = new File(getCacheDir(), "exportaciones");
        if (!directory.isDirectory() && !directory.mkdirs()) {
            thumbnailFrame.recycle();
            showStatus("No hay espacio disponible para preparar el sticker.");
            return;
        }
        File webpOutput = new File(directory, "sticker-" + draftId + ".webp");
        File audioOutput = new File(directory, "sticker-audio-" + draftId + ".mp4");
        pendingStickerWebp = webpOutput;
        pendingStickerAudio = audioOutput;
        if (player != null) player.pause();
        if (stickerAudioPlayer != null) stickerAudioPlayer.stop();
        progress.setIndeterminate(true);
        progress.setVisibility(View.VISIBLE);
        setBusy(true);
        showStatus("Creando la animación y recortando su audio…");

        worker.execute(() -> {
            String message;
            File savedWebp = null;
            File savedAudio = null;
            try {
                FrameSamplingConfig sampling = new FrameSamplingConfig(
                        selectedStartMs * 1_000L,
                        (selectedStartMs + selectedLengthMs) * 1_000L,
                        12, 720);
                boolean visualComplete = AnimatedWebpExportCoordinator.export(
                        this, selectedSource.uri, sampling, selectedTransform,
                        webpOutput.toPath(), cancel::get);
                if (!visualComplete || cancel.get()) {
                    message = "Se canceló la creación del borrador.";
                } else {
                    AudioClipExtractor.Result audioResult = AudioClipExtractor.extract(
                            this, selectedSource.uri, selectedStartMs * 1_000L,
                            selectedLengthMs * 1_000L, audioOutput, cancel::get);
                    if (cancel.get()) {
                        message = "Se canceló la creación del borrador.";
                    } else {
                        StickerDraft draft = new StickerDraft(draftId,
                                selectedSource.uri.toString(), "", selectedStartMs,
                                selectedLengthMs, selectedSource.uri.toString(), "",
                                Math.max(0L, audioResult.sourceOffsetUs / 1_000L),
                                audioResult.packetTimestampSpanUs / 1_000L,
                                selectedTransform, "", "", "");
                        Bitmap renderedThumbnail = StickerFrameRenderer.render(
                                thumbnailFrame, selectedFrameRotation, selectedTransform);
                        Bitmap thumbnail;
                        try {
                            thumbnail = Bitmap.createScaledBitmap(renderedThumbnail, 96, 96, true);
                        } finally {
                            renderedThumbnail.recycle();
                        }
                        ByteArrayOutputStream thumbnailBytes = new ByteArrayOutputStream();
                        try {
                            if (!thumbnail.compress(Bitmap.CompressFormat.PNG, 100, thumbnailBytes)) {
                                throw new IOException("No se pudo preparar la miniatura");
                            }
                        } finally {
                            if (thumbnail != thumbnailFrame && !thumbnail.isRecycled()) thumbnail.recycle();
                        }
                        StickerDraftRepository repository = new StickerDraftRepository(getFilesDir());
                        StickerDraft saved;
                        try (InputStream audioInput = new FileInputStream(audioOutput);
                             InputStream webpInput = new FileInputStream(webpOutput);
                             InputStream thumbnailInput = new java.io.ByteArrayInputStream(thumbnailBytes.toByteArray())) {
                            saved = repository.saveStickerOutput(draft, audioInput, webpInput, thumbnailInput);
                        }
                        savedWebp = repository.resolveAsset(draftId, saved.getWebpPath()).toFile();
                        savedAudio = repository.resolveAsset(draftId, saved.getAudioPath()).toFile();
                        message = "Borrador animado con audio guardado en el dispositivo. No se ha añadido a WhatsApp.";
                    }
                }
            } catch (Exception error) {
                Log.w("StickerSonoro", "No se pudo crear el borrador animado con audio", error);
                message = cancel.get() ? "Se canceló la creación del borrador."
                        : "No se pudo crear el borrador. Prueba con un fragmento más corto u otro video.";
            } finally {
                thumbnailFrame.recycle();
                webpOutput.delete();
                audioOutput.delete();
            }
            File finalWebp = savedWebp;
            File finalAudio = savedAudio;
            String resultMessage = message;
            main.post(() -> {
                if (isDestroyed()) return;
                pendingStickerWebp = null;
                pendingStickerAudio = null;
                stickerExportCancel = null;
                progress.setVisibility(View.GONE);
                setBusy(false);
                if (finalWebp != null && finalWebp.isFile() && finalAudio != null && finalAudio.isFile()) {
                    stickerWebp = finalWebp;
                    stickerAudio = finalAudio;
                    showAnimatedSticker();
                    loadStickerLibrary();
                }
                showStatus(resultMessage);
            });
        });
    }

    private void showAnimatedSticker() {
        if (stickerWebp == null || !stickerWebp.isFile()) return;
        try {
            stopAnimatedSticker();
            Drawable drawable = ImageDecoder.decodeDrawable(ImageDecoder.createSource(stickerWebp));
            if (!(drawable instanceof AnimatedImageDrawable)) {
                throw new IOException("El WebP generado no contiene una animación reproducible");
            }
            animatedStickerDrawable = (AnimatedImageDrawable) drawable;
            animatedStickerDrawable.setRepeatCount(AnimatedImageDrawable.REPEAT_INFINITE);
            stickerPreview.setImageDrawable(animatedStickerDrawable);
            stickerEmpty.setVisibility(View.GONE);
            animatedStickerDrawable.start();
            refresh();
        } catch (IOException | RuntimeException error) {
            Log.w("StickerSonoro", "No se pudo abrir la animación WebP", error);
            showStatus("El borrador se guardó, pero no se pudo reproducir su animación.");
        }
    }

    private void playStickerPreview() {
        if (stickerWebp == null || stickerAudio == null || !stickerAudio.isFile()
                || stickerAudioPlayer == null) return;
        showAnimatedSticker();
        stickerAudioPlayer.stop();
        stickerAudioPlayer.setRepeatMode(Player.REPEAT_MODE_ONE);
        stickerAudioPlayer.setMediaItem(MediaItem.fromUri(Uri.fromFile(stickerAudio)));
        stickerAudioPlayer.prepare();
        stickerAudioPlayer.setVolume(stickerAudioMuted ? 0f : stickerAudioVolume);
        stickerAudioPlayer.play();
    }

    private void toggleStickerPreview() {
        if (stickerAudioPlayer != null && stickerAudioPlayer.isPlaying()) {
            stickerAudioPlayer.pause();
            stickerAudioPlayer.seekTo(0);
            stopAnimatedSticker();
            return;
        }
        playStickerPreview();
    }

    private void toggleStickerMute() {
        stickerAudioMuted = !stickerAudioMuted;
        muteStickerButton.setText(stickerAudioMuted ? "Activar sonido" : "Silenciar audio");
        applyStickerAudioVolume();
    }

    private void applyStickerAudioVolume() {
        if (stickerAudioPlayer != null) {
            stickerAudioPlayer.setVolume(stickerAudioMuted ? 0f : stickerAudioVolume);
        }
    }

    private void stopAnimatedSticker() {
        if (animatedStickerDrawable != null) {
            animatedStickerDrawable.stop();
            animatedStickerDrawable = null;
        }
    }

    private void invalidateStickerOutput() {
        if (stickerWebp == null && stickerAudio == null) return;
        stopAnimatedSticker();
        if (stickerAudioPlayer != null) {
            stickerAudioPlayer.stop();
            stickerAudioPlayer.clearMediaItems();
        }
        stickerWebp = null;
        stickerAudio = null;
        refresh();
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
        createStickerButton.setEnabled(ready && source.hasAudio);
        playStickerButton.setEnabled(stickerWebp != null && stickerAudio != null && !busy);
        playStickerButton.setText(stickerAudioPlayer != null && stickerAudioPlayer.isPlaying()
                ? "Pausar sticker con sonido" : "Reproducir sticker con sonido");
        muteStickerButton.setText(stickerAudioMuted ? "Activar sonido" : "Silenciar audio");
        muteStickerButton.setEnabled(stickerAudio != null && !busy);
        stickerVolumeSlider.setEnabled(stickerAudio != null && !busy);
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
        timelineView.setSelection(source.durationMs, startMs, lengthMs);
        timelineView.setEnabled(ready);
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
        button.setMinimumHeight(dp(48));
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
