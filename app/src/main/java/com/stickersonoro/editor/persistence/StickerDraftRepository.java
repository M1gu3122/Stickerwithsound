package com.stickersonoro.editor.persistence;

import com.stickersonoro.editor.StickerEditTransform;
import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Local repository with bounded staging and metadata-last atomic publication. */
public final class StickerDraftRepository {
    private static final int BUFFER_SIZE = 8192;
    private final Path root;
    private final long maxCopyBytes;

    public StickerDraftRepository(File storageRoot) { this(storageRoot, 512L * 1024 * 1024); }
    public StickerDraftRepository(File storageRoot, long maxCopyBytes) {
        if (storageRoot == null || maxCopyBytes <= 0) throw new IllegalArgumentException("Raíz o límite inválido.");
        root = storageRoot.toPath().toAbsolutePath().normalize(); this.maxCopyBytes = maxCopyBytes;
    }

    public synchronized StickerDraft save(StickerDraft draft, InputStream video, InputStream audio) throws IOException {
        return saveAssets(draft, video, audio, null, null);
    }

    /** Publishes a rendered WebP, its local audio track and thumbnail as one metadata generation. */
    public synchronized StickerDraft saveStickerOutput(StickerDraft draft, InputStream audio,
            InputStream webp, InputStream thumbnail) throws IOException {
        if (webp == null || thumbnail == null) throw new IllegalArgumentException("WebP and thumbnail are required");
        return saveAssets(draft, null, audio, webp, thumbnail);
    }

    private StickerDraft saveAssets(StickerDraft draft, InputStream video, InputStream audio,
            InputStream webp, InputStream thumbnail) throws IOException {
        Objects.requireNonNull(draft, "draft");
        Path dir = draftDir(draft.getId()); Files.createDirectories(dir);
        validateDraftPaths(draft);
        String generation = UUID.randomUUID().toString();
        String videoPath = draft.getOriginalVideoPath(), audioPath = draft.getAudioPath();
        String webpPath = draft.getWebpPath(), thumbnailPath = draft.getThumbnailPath();
        List<Path> staged = new ArrayList<>();
        try {
            if (video != null) {
                videoPath = "drafts/" + draft.getId() + "/source-video-" + generation + ".bin";
                Path target = resolveAsset(draft.getId(), videoPath); Path tmp = stageCopy(video, target); staged.add(tmp);
            }
            if (audio != null) {
                audioPath = "drafts/" + draft.getId() + (webp == null ? "/source-audio-" : "/audio-")
                        + generation + (webp == null ? ".bin" : ".mp4");
                Path target = resolveAsset(draft.getId(), audioPath); Path tmp = stageCopy(audio, target); staged.add(tmp);
            }
            if (webp != null) {
                webpPath = "drafts/" + draft.getId() + "/sticker-" + generation + ".webp";
                Path target = resolveAsset(draft.getId(), webpPath); Path tmp = stageCopy(webp, target); staged.add(tmp);
            }
            if (thumbnail != null) {
                thumbnailPath = "drafts/" + draft.getId() + "/thumbnail-" + generation + ".png";
                Path target = resolveAsset(draft.getId(), thumbnailPath); Path tmp = stageCopy(thumbnail, target); staged.add(tmp);
            }
            StickerDraft stored = new StickerDraft(draft.getId(), draft.getOriginalVideoReference(), videoPath,
                    draft.getClipStartMs(), draft.getClipDurationMs(), draft.getAudioReference(), audioPath,
                    draft.getAudioOffsetMs(), draft.getAudioDurationMs(), draft.getTransform(), webpPath,
                    draft.getOpusPath(), thumbnailPath);
            validateDraftPaths(stored);
            Path meta = dir.resolve("draft.properties"), metaTmp = tempBeside(meta); staged.add(metaTmp);
            Properties p = toProperties(stored);
            try (OutputStream out = Files.newOutputStream(metaTmp, StandardOpenOption.CREATE_NEW)) { p.store(out, "Sticker draft"); }
            // Assets have unique generation names; publishing them cannot replace assets referenced by old metadata.
            for (int i = 0; i < staged.size() - 1; i++) {
                Path tmp = staged.get(i); String name = tmp.getFileName().toString();
                Path target = tmp.resolveSibling(name.substring(0, name.indexOf(".tmp.")));
                atomicMove(tmp, target, false);
            }
            atomicMove(metaTmp, meta, true); // commit point
            return stored;
        } finally {
            for (Path tmp : staged) Files.deleteIfExists(tmp);
        }
    }

    public synchronized StickerDraft load(StickerDraftId id) throws IOException {
        Path meta = resolve("drafts/" + id.value() + "/draft.properties"); Properties p = new Properties();
        try (InputStream in = Files.newInputStream(meta)) { p.load(in); }
        String version = p.getProperty("version");
        if (!"1".equals(version) && !"2".equals(version)) throw new IOException("Versión de borrador no compatible.");
        try {
            StickerDraftId storedId = StickerDraftId.of(p.getProperty("id"));
            if (!id.equals(storedId)) throw new IOException("El identificador de metadata no coincide con su carpeta.");
            StickerEditTransform t = StickerEditTransform.defaults().withScale(Float.parseFloat(p.getProperty("scale")))
                    .withPan(Float.parseFloat(p.getProperty("panX")), Float.parseFloat(p.getProperty("panY")))
                    .withShape(StickerEditTransform.Shape.valueOf(p.getProperty("shape")))
                    .withCornerRadiusFraction(Float.parseFloat(p.getProperty("corner")))
                    .withBorderWidthFraction(Float.parseFloat(p.getProperty("border")))
                    .withBorderColorArgb(Integer.parseInt(p.getProperty("color")));
            StickerDraft result = new StickerDraft(storedId, p.getProperty("videoRef"), p.getProperty("videoPath"),
                    Long.parseLong(p.getProperty("clipStart")), Long.parseLong(p.getProperty("clipDuration")),
                    p.getProperty("audioRef"), p.getProperty("audioPath"), Long.parseLong(p.getProperty("audioOffset")),
                    Long.parseLong(p.getProperty("audioDuration")), t, p.getProperty("webpPath"),
                    p.getProperty("opusPath"), p.getProperty("thumbnailPath", ""));
            validateDraftPaths(result); return result;
        } catch (RuntimeException e) { throw new IOException("Metadatos de borrador inválidos.", e); }
    }

    /** Returns every persisted local sticker draft in a deterministic order. */
    public synchronized List<StickerDraft> listAll() throws IOException {
        Path drafts = resolve("drafts");
        if (!Files.isDirectory(drafts)) return Collections.emptyList();
        List<StickerDraft> results = new ArrayList<>();
        try (DirectoryStream<Path> entries = Files.newDirectoryStream(drafts)) {
            for (Path entry : entries) {
                if (!Files.isDirectory(entry) || !Files.isRegularFile(entry.resolve("draft.properties"))) continue;
                StickerDraftId id;
                try {
                    id = StickerDraftId.of(entry.getFileName().toString());
                } catch (IllegalArgumentException error) {
                    throw new IOException("Hay un borrador con identificador inválido.", error);
                }
                results.add(load(id));
            }
        }
        results.sort(Comparator.comparing(draft -> draft.getId().value()));
        return Collections.unmodifiableList(results);
    }

    public synchronized Path resolveAsset(StickerDraftId id, String relativePath) throws IOException {
        Path result = resolve(relativePath);
        if (!result.startsWith(draftDir(id))) throw new IOException("El recurso no pertenece al borrador.");
        return result;
    }

    private void validateDraftPaths(StickerDraft d) throws IOException {
        validatePath(d.getId(), d.getOriginalVideoPath()); validatePath(d.getId(), d.getAudioPath());
        validatePath(d.getId(), d.getWebpPath()); validatePath(d.getId(), d.getOpusPath());
        validatePath(d.getId(), d.getThumbnailPath());
    }
    private void validatePath(StickerDraftId id, String path) throws IOException { if (path != null && !path.isEmpty()) resolveAsset(id, path); }
    private Path draftDir(StickerDraftId id) throws IOException { return resolve("drafts/" + id.value()); }
    private Path resolve(String relative) throws IOException {
        if (relative == null || relative.isEmpty()) throw new IOException("Ruta relativa vacía.");
        try {
            Path rel = Paths.get(relative);
            if (rel.isAbsolute()) throw new IOException("Se requiere una ruta relativa.");
            Path full = root.resolve(rel).normalize();
            if (!full.startsWith(root)) throw new IOException("Ruta fuera del almacenamiento.");
            return full;
        } catch (InvalidPathException e) { throw new IOException("Ruta inválida.", e); }
    }
    private Path stageCopy(InputStream source, Path target) throws IOException {
        Files.createDirectories(target.getParent()); Path tmp = tempBeside(target); long count = 0;
        try (OutputStream out = Files.newOutputStream(tmp, StandardOpenOption.CREATE_NEW)) {
            byte[] buffer = new byte[BUFFER_SIZE]; int n;
            while ((n = source.read(buffer)) != -1) { count += n; if (count > maxCopyBytes) throw new IOException("El archivo supera el límite de copia."); out.write(buffer, 0, n); }
            return tmp;
        } catch (IOException e) { Files.deleteIfExists(tmp); throw e; }
    }
    private static Path tempBeside(Path target) { return target.resolveSibling(target.getFileName() + ".tmp." + UUID.randomUUID()); }
    private static void atomicMove(Path source, Path target, boolean replace) throws IOException {
        try {
            if (replace) Files.move(source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            else Files.move(source, target, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) { throw new IOException("El almacenamiento no admite publicación atómica.", e); }
    }
    private static Properties toProperties(StickerDraft d) {
        Properties p = new Properties(); p.setProperty("version", "2"); p.setProperty("id", d.getId().value());
        p.setProperty("videoRef", d.getOriginalVideoReference()); p.setProperty("videoPath", d.getOriginalVideoPath());
        p.setProperty("clipStart", Long.toString(d.getClipStartMs())); p.setProperty("clipDuration", Long.toString(d.getClipDurationMs()));
        p.setProperty("audioRef", d.getAudioReference()); p.setProperty("audioPath", d.getAudioPath());
        p.setProperty("audioOffset", Long.toString(d.getAudioOffsetMs())); p.setProperty("audioDuration", Long.toString(d.getAudioDurationMs()));
        StickerEditTransform t = d.getTransform(); p.setProperty("scale", Float.toString(t.getScale())); p.setProperty("panX", Float.toString(t.getPanX()));
        p.setProperty("panY", Float.toString(t.getPanY())); p.setProperty("shape", t.getShape().name());
        p.setProperty("corner", Float.toString(t.getCornerRadiusFraction())); p.setProperty("border", Float.toString(t.getBorderWidthFraction()));
        p.setProperty("color", Integer.toString(t.getBorderColorArgb())); p.setProperty("webpPath", d.getWebpPath());
        p.setProperty("opusPath", d.getOpusPath()); p.setProperty("thumbnailPath", d.getThumbnailPath());
        return p;
    }
}
