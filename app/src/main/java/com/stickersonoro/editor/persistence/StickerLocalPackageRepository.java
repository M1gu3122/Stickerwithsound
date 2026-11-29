package com.stickersonoro.editor.persistence;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Properties;
import java.util.UUID;

/** Persists local sound sticker groupings independently of WhatsApp's visual package provider. */
public final class StickerLocalPackageRepository {
    public static final int MAX_STICKERS = 30;
    private final Path root;

    public StickerLocalPackageRepository(File filesDir) {
        if (filesDir == null) throw new IllegalArgumentException("Se requiere almacenamiento local.");
        root = filesDir.toPath().toAbsolutePath().normalize().resolve("sticker-local-packages");
    }

    public synchronized StickerLocalPackage create(String name, String author, String emojis)
            throws IOException {
        String validName = validateText(name, "nombre", 64);
        String validAuthor = validateText(author, "autor", 64);
        String validEmojis = validateText(emojis, "emojis", 32);
        String id = UUID.randomUUID().toString();
        StickerLocalPackage result = new StickerLocalPackage(id, validName, validAuthor,
                validEmojis, Collections.emptyList());
        write(result);
        return result;
    }

    public synchronized StickerLocalPackage addSticker(String packageId, StickerDraftId stickerId)
            throws IOException {
        StickerLocalPackage current = load(packageId);
        List<StickerDraftId> ids = new ArrayList<>(current.getStickerIds());
        if (ids.contains(stickerId)) return current;
        if (ids.size() >= MAX_STICKERS) throw new IOException("El paquete local ya contiene 30 stickers.");
        ids.add(stickerId);
        StickerLocalPackage updated = new StickerLocalPackage(current.getId(), current.getName(),
                current.getAuthor(), current.getEmojis(), ids);
        write(updated);
        return updated;
    }

    public synchronized StickerLocalPackage removeSticker(String packageId, StickerDraftId stickerId)
            throws IOException {
        StickerLocalPackage current = load(packageId);
        List<StickerDraftId> ids = new ArrayList<>(current.getStickerIds());
        ids.remove(stickerId);
        StickerLocalPackage updated = new StickerLocalPackage(current.getId(), current.getName(),
                current.getAuthor(), current.getEmojis(), ids);
        write(updated);
        return updated;
    }

    public synchronized void delete(String packageId) throws IOException {
        Files.deleteIfExists(packageFile(packageId));
    }

    public synchronized StickerLocalPackage load(String packageId) throws IOException {
        Path file = packageFile(packageId);
        Properties properties = new Properties();
        try (InputStream input = Files.newInputStream(file)) { properties.load(input); }
        if (!"1".equals(properties.getProperty("version"))
                || !packageId.equals(properties.getProperty("id"))) {
            throw new IOException("Los metadatos del paquete local no son válidos.");
        }
        try {
            int count = Integer.parseInt(properties.getProperty("stickerCount", "0"));
            if (count < 0 || count > MAX_STICKERS) throw new IllegalArgumentException();
            List<StickerDraftId> ids = new ArrayList<>(count);
            for (int i = 0; i < count; i++) ids.add(StickerDraftId.of(properties.getProperty("sticker." + i)));
            return new StickerLocalPackage(packageId,
                    validateText(properties.getProperty("name"), "nombre", 64),
                    validateText(properties.getProperty("author"), "autor", 64),
                    validateText(properties.getProperty("emojis"), "emojis", 32), ids);
        } catch (RuntimeException error) {
            throw new IOException("Los metadatos del paquete local están dañados.", error);
        }
    }

    public synchronized List<StickerLocalPackage> listAll() throws IOException {
        if (!Files.isDirectory(root)) return Collections.emptyList();
        List<StickerLocalPackage> result = new ArrayList<>();
        try (java.nio.file.DirectoryStream<Path> entries = Files.newDirectoryStream(root, "*.properties")) {
            for (Path entry : entries) {
                String filename = entry.getFileName().toString();
                String id = filename.substring(0, filename.length() - ".properties".length());
                result.add(load(id));
            }
        }
        result.sort((a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        return Collections.unmodifiableList(result);
    }

    private void write(StickerLocalPackage pack) throws IOException {
        if (pack.getStickerCount() > MAX_STICKERS) throw new IOException("Máximo 30 stickers por paquete local.");
        Path file = packageFile(pack.getId());
        Files.createDirectories(file.getParent());
        Properties properties = new Properties();
        properties.setProperty("version", "1");
        properties.setProperty("id", pack.getId());
        properties.setProperty("name", pack.getName());
        properties.setProperty("author", pack.getAuthor());
        properties.setProperty("emojis", pack.getEmojis());
        properties.setProperty("stickerCount", Integer.toString(pack.getStickerCount()));
        for (int i = 0; i < pack.getStickerCount(); i++) {
            properties.setProperty("sticker." + i, pack.getStickerIds().get(i).value());
        }
        Path staged = file.resolveSibling(file.getFileName() + ".tmp." + UUID.randomUUID());
        try {
            try (OutputStream output = Files.newOutputStream(staged, StandardOpenOption.CREATE_NEW)) {
                properties.store(output, "Local sound sticker grouping; not a WhatsApp package");
            }
            try {
                Files.move(staged, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException error) {
                throw new IOException("El almacenamiento no admite publicación atómica.", error);
            }
        } finally {
            Files.deleteIfExists(staged);
        }
    }

    private Path packageFile(String id) throws IOException {
        final String safeId;
        try {
            safeId = StickerDraftId.of(id).value();
        } catch (RuntimeException error) {
            throw new IOException("El identificador de paquete local no es válido.", error);
        }
        Path file = root.resolve(safeId + ".properties").normalize();
        if (!file.startsWith(root)) throw new IOException("Ruta de paquete local inválida.");
        return file;
    }

    private static String validateText(String input, String label, int maxLength) {
        if (input == null) throw new IllegalArgumentException("Escribe el " + label + ".");
        String value = input.trim();
        if (value.isEmpty() || value.length() > maxLength) {
            throw new IllegalArgumentException("El " + label + " debe tener entre 1 y " + maxLength + " caracteres.");
        }
        return value;
    }
}
