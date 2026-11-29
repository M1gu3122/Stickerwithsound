package com.stickersonoro.editor;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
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
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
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
import java.util.Collections;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@UnstableApi
public final class EditorActivity extends Activity {
    private static final int ADD_PACK = 103;
    private static final int PICK_VIDEO = 101;
    private static final int SAVE_VIDEO = 102;
    private static final int SIZE = 512;
    private static final long EXPORT_SAMPLE_TIMEOUT_MS = 90_000;
    private static final int BACKGROUND = 0xff121313;
    private static final int PANEL = 0xff202222;
    private static final int TEXT = 0xfff4f4ed;
    private static final int MUTED = 0xffb7bbb3;
    private static final int ACCENT = 0xfff4ff85;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private PlayerView playerView;
    private ExoPlayer player;
    private TextView empty;
    private TextView fileName;
    private TextView clipRange;
    private TextView startLabel;
    private TextView durationLabel;
    private TextView status;
    private SeekBar startSlider;
    private SeekBar durationSlider;
    private Button importButton;
    private Button previewButton;
    private Button exportButton;
    private Button shareButton;
    private Button saveButton;
    private ProgressBar progress;

    private Source source;
    private ClipBounds bounds = ClipBounds.forDuration(0);
    private int startMs;
    private int lengthMs;
    private boolean busy;
    private Transformer transformer;
    private File pendingExport;
    private File exported;

    @Override
    protected void onCreate(Bundle savedState) {
        super.onCreate(savedState);
        buildLayout();
        refresh();
        if (savedState != null) {
            String uri = savedState.getString("source");
            String path = savedState.getString("exported");
            if (uri != null) {
                loadVideo(Uri.parse(uri), savedState.getInt("start"), savedState.getInt("length"),
                        path == null ? null : new File(path));
            }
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
        if (source != null && transformer == null) preparePreview();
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
        if (source != null) {
            out.putString("source", source.uri.toString());
            out.putInt("start", startMs);
            out.putInt("length", lengthMs);
            if (exported != null) out.putString("exported", exported.getAbsolutePath());
        }
    }

    @Override
    protected void onDestroy() {
        if (transformer != null) transformer.cancel();
        if (pendingExport != null) pendingExport.delete();
        main.removeCallbacksAndMessages(null);
        worker.shutdownNow();
        super.onDestroy();
    }

    private void buildLayout() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BACKGROUND);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        scroll.setPadding(dp(18), dp(16), dp(18), dp(20));

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        FrameLayout shell = new FrameLayout(this);
        shell.addView(column, new FrameLayout.LayoutParams(
                Math.min(dp(520), getResources().getDisplayMetrics().widthPixels - dp(36)),
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        scroll.addView(shell, new ScrollView.LayoutParams(-1, -2));

        add(column, label("Sticker Sonoro", 32, TEXT, true), 0);
        add(column, label("Recorta un video y comparte el fragmento con su audio.", 14, MUTED, false), 4);

        FrameLayout preview = new FrameLayout(this);
        preview.setBackground(shape(0xff181b16, 22, 0xff3a4035));
        preview.setClipToOutline(true);
        LinearLayout.LayoutParams previewParams = new LinearLayout.LayoutParams(-1, dp(220));
        previewParams.topMargin = dp(16);
        column.addView(preview, previewParams);
        playerView = new PlayerView(this);
        playerView.setUseController(false);
        playerView.setVisibility(View.INVISIBLE);
        preview.addView(playerView, new FrameLayout.LayoutParams(-1, -1));
        empty = label("Importa un video para empezar", 16, ACCENT, true);
        empty.setGravity(Gravity.CENTER);
        preview.addView(empty, new FrameLayout.LayoutParams(-1, -1));

        fileName = label("", 13, MUTED, false);
        fileName.setSingleLine(true);
        fileName.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        add(column, fileName, 6);

        LinearLayout inputActions = row();
        importButton = button("Importar video", false, this::pickVideo);
        previewButton = button("Reproducir", false, this::togglePreview);
        pair(inputActions, importButton, previewButton);
        add(column, inputActions, 7);
        add(column, button("Añadir Reacciones a WhatsApp", false, this::addPack), 8);

        LinearLayout clipPanel = new LinearLayout(this);
        clipPanel.setOrientation(LinearLayout.VERTICAL);
        clipPanel.setPadding(dp(14), dp(12), dp(14), dp(9));
        clipPanel.setBackground(shape(PANEL, 18, 0));
        add(column, clipPanel, 12);
        add(clipPanel, label("Fragmento", 19, TEXT, true), 0);
        clipRange = label("", 13, MUTED, false);
        add(clipPanel, clipRange, 2);
        startLabel = label("Inicio", 14, TEXT, false);
        add(clipPanel, startLabel, 12);
        startSlider = slider("Inicio del fragmento", true);
        add(clipPanel, startSlider, 0);
        durationLabel = label("Duración", 14, TEXT, false);
        add(clipPanel, durationLabel, 5);
        durationSlider = slider("Duración del fragmento", false);
        add(clipPanel, durationSlider, 0);

        add(column, label("MP4 cuadrado · Hasta 10 s · Audio original", 13, MUTED, false), 10);
        exportButton = button("Crear clip con sonido", true, this::exportVideo);
        add(column, exportButton, 8);

        LinearLayout outputActions = row();
        shareButton = button("Compartir", false, this::shareVideo);
        saveButton = button("Guardar MP4", false, this::chooseSaveLocation);
        pair(outputActions, shareButton, saveButton);
        add(column, outputActions, 8);

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setVisibility(View.GONE);
        add(column, progress, 8);
        status = label("", 13, MUTED, false);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        status.setVisibility(View.GONE);
        add(column, status, 8);
        setContentView(scroll);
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
                showStatus("Reacciones está disponible en la bandeja de stickers de WhatsApp.");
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
                    source = loaded;
                    bounds = ClipBounds.forDuration(loaded.durationMs);
                    startMs = bounds.clampStart(start);
                    lengthMs = bounds.clampLength(startMs, length);
                    exported = restoredExport != null && restoredExport.isFile() ? restoredExport : null;
                    setBusy(false);
                    preparePreview();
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
        // La previsualización repite el fragmento elegido hasta que el usuario la pause.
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
                if (!dragging) preparePreview();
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
        showStatus("Creando el fragmento…");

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
                                    ? "Clip con sonido listo para compartir."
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
        startActivity(Intent.createChooser(send, "Compartir clip"));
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
        fileName.setVisibility(loaded ? View.VISIBLE : View.GONE);
        playerView.setVisibility(loaded ? View.VISIBLE : View.INVISIBLE);
        empty.setVisibility(loaded ? View.GONE : View.VISIBLE);
        startSlider.setEnabled(ready && maxStart() > 0);
        durationSlider.setEnabled(ready && maxLength() > minLength());
        clipRange.setText(loaded ? time(startMs) + " a " + time(startMs + lengthMs)
                + " de " + time(source.durationMs) : "Selecciona el inicio y la duración.");
        if (!loaded) return;

        fileName.setText(source.name);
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
                new int[]{0xffa6aa9e, primary ? BACKGROUND : TEXT}));
        StateListDrawable background = new StateListDrawable();
        background.addState(disabled, shape(0xff252823, 12, 0));
        background.addState(new int[]{android.R.attr.state_pressed},
                shape(primary ? 0xffc6d163 : 0xff404638, 12, 0));
        background.addState(new int[]{}, shape(primary ? ACCENT : 0xff2c3129, 12, 0));
        button.setBackground(background);
        button.setStateListAnimator(null);
        button.setMinHeight(dp(48));
        button.setPadding(dp(8), dp(4), dp(8), dp(4));
        button.setOnClickListener(view -> action.run());
        return button;
    }

    private GradientDrawable shape(int color, int radius, int border) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        if (border != 0) drawable.setStroke(dp(1), border);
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
