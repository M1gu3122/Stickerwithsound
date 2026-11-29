package com.stickersonoro.editor.persistence;

import com.stickersonoro.editor.StickerEditTransform;
import java.util.Objects;

/** Immutable, Android-free persisted editing state. All paths are repository-relative. */
public final class StickerDraft {
    private final StickerDraftId id;
    private final String originalVideoReference, originalVideoPath, audioReference, audioPath;
    private final long clipStartMs, clipDurationMs, audioOffsetMs, audioDurationMs;
    private final StickerEditTransform transform;
    private final String webpPath, opusPath, thumbnailPath;

    public StickerDraft(StickerDraftId id, String originalVideoReference, String originalVideoPath,
            long clipStartMs, long clipDurationMs, String audioReference, String audioPath,
            long audioOffsetMs, long audioDurationMs, StickerEditTransform transform,
            String webpPath, String opusPath) {
        this(id, originalVideoReference, originalVideoPath, clipStartMs, clipDurationMs,
                audioReference, audioPath, audioOffsetMs, audioDurationMs, transform,
                webpPath, opusPath, "");
    }

    public StickerDraft(StickerDraftId id, String originalVideoReference, String originalVideoPath,
            long clipStartMs, long clipDurationMs, String audioReference, String audioPath,
            long audioOffsetMs, long audioDurationMs, StickerEditTransform transform,
            String webpPath, String opusPath, String thumbnailPath) {
        this.id = Objects.requireNonNull(id, "id");
        this.originalVideoReference = requireText(originalVideoReference, "originalVideoReference");
        this.originalVideoPath = pathOrEmpty(originalVideoPath);
        if (clipStartMs < 0 || clipDurationMs <= 0 || audioOffsetMs < 0 || audioDurationMs < 0)
            throw new IllegalArgumentException("Los tiempos del borrador no son válidos.");
        this.clipStartMs = clipStartMs; this.clipDurationMs = clipDurationMs;
        this.audioReference = audioReference == null ? "" : audioReference;
        this.audioPath = pathOrEmpty(audioPath);
        this.audioOffsetMs = audioOffsetMs; this.audioDurationMs = audioDurationMs;
        this.transform = Objects.requireNonNull(transform, "transform");
        this.webpPath = pathOrEmpty(webpPath); this.opusPath = pathOrEmpty(opusPath);
        this.thumbnailPath = pathOrEmpty(thumbnailPath);
    }
    private static String requireText(String s, String name) { if (s == null || s.trim().isEmpty()) throw new IllegalArgumentException(name + " no puede estar vacío."); return s; }
    private static String pathOrEmpty(String s) { return s == null || s.isEmpty() ? "" : s; }
    public StickerDraftId getId(){return id;} public String getOriginalVideoReference(){return originalVideoReference;}
    public String getOriginalVideoPath(){return originalVideoPath;} public long getClipStartMs(){return clipStartMs;}
    public long getClipDurationMs(){return clipDurationMs;} public String getAudioReference(){return audioReference;}
    public String getAudioPath(){return audioPath;} public long getAudioOffsetMs(){return audioOffsetMs;}
    public long getAudioDurationMs(){return audioDurationMs;} public StickerEditTransform getTransform(){return transform;}
    public String getWebpPath(){return webpPath;} public String getOpusPath(){return opusPath;}
    public String getThumbnailPath(){return thumbnailPath;}
}
