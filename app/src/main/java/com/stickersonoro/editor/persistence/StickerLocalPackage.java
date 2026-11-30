package com.stickersonoro.editor.persistence;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/** A local grouping of sound sticker drafts; it does not represent a WhatsApp package. */
public final class StickerLocalPackage {
    private final String id;
    private final String name;
    private final String author;
    private final String emojis;
    private final List<StickerDraftId> stickerIds;

    StickerLocalPackage(String id, String name, String author, String emojis,
            List<StickerDraftId> stickerIds) {
        this.id = Objects.requireNonNull(id);
        this.name = Objects.requireNonNull(name);
        this.author = Objects.requireNonNull(author);
        this.emojis = Objects.requireNonNull(emojis);
        this.stickerIds = Collections.unmodifiableList(new ArrayList<>(stickerIds));
    }

    public String getId() { return id; }
    public String getName() { return name; }
    public String getAuthor() { return author; }
    public String getEmojis() { return emojis; }
    public List<StickerDraftId> getStickerIds() { return stickerIds; }
    public int getStickerCount() { return stickerIds.size(); }
    /** Progress only; WhatsApp importability and sound support are not implied. */
    public boolean isAtVisualPackageMinimum() { return stickerIds.size() >= 3; }
}
