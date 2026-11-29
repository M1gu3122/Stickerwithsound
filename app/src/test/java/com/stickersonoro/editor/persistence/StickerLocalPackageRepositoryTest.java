package com.stickersonoro.editor.persistence;

import static org.junit.Assert.*;

import java.io.File;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class StickerLocalPackageRepositoryTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    @Test public void createsListsAndReopensLocalPackageWithAssignments() throws Exception {
        File root = temp.newFolder();
        StickerLocalPackageRepository repository = new StickerLocalPackageRepository(root);
        StickerLocalPackage created = repository.create("Reacciones", "Migu", "😄🎵");
        StickerDraftId first = StickerDraftId.generate();
        StickerDraftId second = StickerDraftId.generate();
        StickerLocalPackage updated = repository.addSticker(created.getId(), first);
        updated = repository.addSticker(created.getId(), first);
        updated = repository.addSticker(created.getId(), second);

        assertEquals(2, updated.getStickerCount());
        assertFalse(updated.isAtVisualPackageMinimum());
        StickerLocalPackage reopened = new StickerLocalPackageRepository(root).load(created.getId());
        assertEquals("Reacciones", reopened.getName());
        assertEquals("Migu", reopened.getAuthor());
        assertEquals("😄🎵", reopened.getEmojis());
        assertEquals(2, reopened.getStickerCount());
        assertEquals(1, repository.listAll().size());

        StickerLocalPackage complete = repository.addSticker(created.getId(), StickerDraftId.generate());
        assertTrue(complete.isAtVisualPackageMinimum());
        assertEquals(2, repository.removeSticker(created.getId(), first).getStickerCount());
        repository.delete(created.getId());
        assertTrue(repository.listAll().isEmpty());
    }

    @Test public void rejectsInvalidMetadataAndCapsLocalPackageAtThirty() throws Exception {
        StickerLocalPackageRepository repository = new StickerLocalPackageRepository(temp.newFolder());
        try { repository.create("  ", "Autor", "😀"); fail("empty package name must fail"); }
        catch (IllegalArgumentException expected) { }
        try { repository.load("../outside"); fail("path traversal must fail"); }
        catch (java.io.IOException expected) { }

        StickerLocalPackage pack = repository.create("Colección", "Autor", "🎵");
        for (int i = 0; i < StickerLocalPackageRepository.MAX_STICKERS; i++) {
            pack = repository.addSticker(pack.getId(), StickerDraftId.generate());
        }
        try { repository.addSticker(pack.getId(), StickerDraftId.generate()); fail("31st sticker must fail"); }
        catch (java.io.IOException expected) { }
    }
}
