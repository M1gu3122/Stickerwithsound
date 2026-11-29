package com.stickersonoro.editor.persistence;

import static org.junit.Assert.*;
import com.stickersonoro.editor.StickerEditTransform;
import java.io.*;
import java.nio.file.*;
import java.util.Properties;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class StickerDraftRepositoryTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();
    private StickerDraft draft(StickerDraftId id) {
        StickerEditTransform t=StickerEditTransform.defaults().withScale(1.5f).withPan(.2f,-.1f)
                .withShape(StickerEditTransform.Shape.CIRCLE).withBorderWidthFraction(.02f).withBorderColorArgb(0xff123456);
        return new StickerDraft(id,"content://video/1","",125,2400,"content://audio/1","",20,2380,t,"","drafts/"+id+"/final.opus");
    }
    @Test public void validatesIdAndRejectsTraversal() throws Exception {
        for(String value:new String[]{"../escape","a/b","C:\\x",".",""}) try { StickerDraftId.of(value); fail(value); } catch(IllegalArgumentException expected) { }
        StickerDraftId id=StickerDraftId.generate(); StickerDraftRepository repo=new StickerDraftRepository(temp.newFolder());
        try { repo.resolveAsset(id,"../../outside"); fail(); } catch(IOException expected) { }
        try { repo.resolveAsset(id,"drafts/other/file.webp"); fail(); } catch(IOException expected) { }
    }
    @Test public void roundTripsAllDraftStateAndCopiesSources() throws Exception {
        File root=temp.newFolder(); StickerDraftRepository repo=new StickerDraftRepository(root); StickerDraftId id=StickerDraftId.generate();
        StickerDraft saved=repo.save(draft(id),new ByteArrayInputStream(new byte[]{1,2,3}),new ByteArrayInputStream(new byte[]{4,5})); StickerDraft loaded=repo.load(id);
        assertEquals(saved.getId(),loaded.getId()); assertEquals(125,loaded.getClipStartMs()); assertEquals(2400,loaded.getClipDurationMs());
        assertEquals("content://audio/1",loaded.getAudioReference()); assertEquals(20,loaded.getAudioOffsetMs()); assertEquals(2380,loaded.getAudioDurationMs());
        assertEquals(StickerEditTransform.Shape.CIRCLE,loaded.getTransform().getShape()); assertEquals(1.5f,loaded.getTransform().getScale(),0.0001f);
        assertEquals("drafts/"+id+"/final.opus",loaded.getOpusPath());
        assertArrayEquals(new byte[]{1,2,3},Files.readAllBytes(repo.resolveAsset(id,loaded.getOriginalVideoPath())));
        assertArrayEquals(new byte[]{4,5},Files.readAllBytes(repo.resolveAsset(id,loaded.getAudioPath())));
    }
    @Test public void boundedCopyFailurePreservesPreviouslyPublishedSourceAndMetadata() throws Exception {
        File root=temp.newFolder(); StickerDraftId id=StickerDraftId.generate(); StickerDraftRepository repo=new StickerDraftRepository(root,4);
        StickerDraft original=repo.save(draft(id),new ByteArrayInputStream(new byte[]{1,2,3}),null);
        try { repo.save(draft(id),new ByteArrayInputStream(new byte[]{8,8,8,8,8}),null); fail(); } catch(IOException expected) { }
        StickerDraft still=repo.load(id); assertEquals(original.getOriginalVideoPath(),still.getOriginalVideoPath());
        assertArrayEquals(new byte[]{1,2,3},Files.readAllBytes(repo.resolveAsset(id,still.getOriginalVideoPath())));
    }
    @Test public void failedFirstCopyPublishesNoPartialAssetOrMetadataAndCleansTemps() throws Exception {
        File root=temp.newFolder(); StickerDraftId id=StickerDraftId.generate(); StickerDraftRepository repo=new StickerDraftRepository(root,2);
        try { repo.save(draft(id),new ByteArrayInputStream(new byte[]{1,2,3}),null); fail(); } catch(IOException expected) { }
        Path dir=Paths.get(root.toString(),"drafts",id.value()); assertFalse(Files.exists(dir.resolve("draft.properties")));
        try(java.util.stream.Stream<Path> paths=Files.walk(dir)){assertFalse(paths.anyMatch(p->p.getFileName().toString().contains(".tmp.")));}
    }
    @Test public void audioCopyFailureKeepsPriorSourceAudioAndMetadataAndCleansTemps() throws Exception {
        File root=temp.newFolder(); StickerDraftId id=StickerDraftId.generate(); StickerDraftRepository repo=new StickerDraftRepository(root,16);
        StickerDraft original=repo.save(draft(id),new ByteArrayInputStream(new byte[]{1,2,3}),new ByteArrayInputStream(new byte[]{4,5,6}));
        InputStream brokenAudio=new InputStream(){int reads; public int read() throws IOException{if(reads++==2)throw new IOException("injected audio failure");return 9;}};
        try{repo.save(draft(id),new ByteArrayInputStream(new byte[]{7,8}),brokenAudio);fail();}catch(IOException expected){}
        StickerDraft still=repo.load(id); assertEquals(original.getOriginalVideoPath(),still.getOriginalVideoPath()); assertEquals(original.getAudioPath(),still.getAudioPath());
        assertArrayEquals(new byte[]{1,2,3},Files.readAllBytes(repo.resolveAsset(id,still.getOriginalVideoPath())));
        assertArrayEquals(new byte[]{4,5,6},Files.readAllBytes(repo.resolveAsset(id,still.getAudioPath())));
        try(java.util.stream.Stream<Path> paths=Files.walk(Paths.get(root.toString(),"drafts",id.value()))){assertFalse(paths.anyMatch(p->p.getFileName().toString().contains(".tmp.")));}
    }
    @Test public void saveRejectsTraversalInEveryAssetField() throws Exception {
        StickerDraftRepository repo=new StickerDraftRepository(temp.newFolder()); StickerDraftId id=StickerDraftId.generate(); String bad="drafts/other/../../escape";
        StickerDraft[] invalid={
            new StickerDraft(id,"v",bad,0,1000,"a","",0,1000,StickerEditTransform.defaults(),"",""),
            new StickerDraft(id,"v","",0,1000,"a",bad,0,1000,StickerEditTransform.defaults(),"",""),
            new StickerDraft(id,"v","",0,1000,"a","",0,1000,StickerEditTransform.defaults(),bad,""),
            new StickerDraft(id,"v","",0,1000,"a","",0,1000,StickerEditTransform.defaults(),"",bad),
            new StickerDraft(id,"v","",0,1000,"a","",0,1000,StickerEditTransform.defaults(),"","",bad)};
        for(StickerDraft d:invalid)try{repo.save(d,null,null);fail();}catch(IOException expected){}
    }
    @Test public void loadRejectsTraversalInEveryAssetField() throws Exception {
        File root=temp.newFolder(); StickerDraftRepository repo=new StickerDraftRepository(root); StickerDraftId id=StickerDraftId.generate(); repo.save(draft(id),null,null);
        Path meta=Paths.get(root.toString(),"drafts",id.value(),"draft.properties");
        for(String key:new String[]{"videoPath","audioPath","webpPath","opusPath","thumbnailPath"}){
            Properties p=new Properties(); try(InputStream in=Files.newInputStream(meta)){p.load(in);} p.setProperty(key,"../../outside");
            try(OutputStream out=Files.newOutputStream(meta)){p.store(out,"test");}
            try{repo.load(id);fail(key);}catch(IOException expected){} repo.save(draft(id),null,null);
        }
    }
    @Test public void publishesWebpAudioAndThumbnailTogetherAndReloadsMetadata() throws Exception {
        File root = temp.newFolder();
        StickerDraftRepository repo = new StickerDraftRepository(root);
        StickerDraftId id = StickerDraftId.generate();
        StickerDraft saved = repo.saveStickerOutput(draft(id),
                new ByteArrayInputStream(new byte[]{1, 2, 3}),
                new ByteArrayInputStream(new byte[]{4, 5, 6}),
                new ByteArrayInputStream(new byte[]{7, 8}));

        StickerDraft loaded = repo.load(id);
        assertEquals(1, repo.listAll().size());
        assertTrue(saved.getWebpPath().endsWith(".webp"));
        assertTrue(saved.getAudioPath().endsWith(".mp4"));
        assertTrue(saved.getThumbnailPath().endsWith(".png"));
        assertArrayEquals(new byte[]{1, 2, 3}, Files.readAllBytes(repo.resolveAsset(id, loaded.getAudioPath())));
        assertArrayEquals(new byte[]{4, 5, 6}, Files.readAllBytes(repo.resolveAsset(id, loaded.getWebpPath())));
        assertArrayEquals(new byte[]{7, 8}, Files.readAllBytes(repo.resolveAsset(id, loaded.getThumbnailPath())));
        assertEquals(saved.getAudioOffsetMs(), loaded.getAudioOffsetMs());
    }

    @Test public void loadsVersionOneDraftsWithoutThumbnailField() throws Exception {
        File root = temp.newFolder();
        StickerDraftRepository repo = new StickerDraftRepository(root);
        StickerDraftId id = StickerDraftId.generate();
        repo.save(draft(id), null, null);
        Path meta = Paths.get(root.toString(), "drafts", id.value(), "draft.properties");
        Properties properties = new Properties();
        try (InputStream input = Files.newInputStream(meta)) { properties.load(input); }
        properties.setProperty("version", "1");
        properties.remove("thumbnailPath");
        try (OutputStream output = Files.newOutputStream(meta)) { properties.store(output, "legacy draft"); }

        assertEquals("", repo.load(id).getThumbnailPath());
    }

    @Test public void failedStickerOutputCopyLeavesNoPartialGeneration() throws Exception {
        File root = temp.newFolder();
        StickerDraftRepository repo = new StickerDraftRepository(root, 4);
        StickerDraftId id = StickerDraftId.generate();
        try {
            repo.saveStickerOutput(draft(id), new ByteArrayInputStream(new byte[]{1, 2}),
                    new ByteArrayInputStream(new byte[]{3, 4, 5}),
                    new ByteArrayInputStream(new byte[]{6, 7, 8, 9, 10}));
            fail("oversized thumbnail should fail");
        } catch (IOException expected) { }
        Path dir = Paths.get(root.toString(), "drafts", id.value());
        assertFalse(Files.exists(dir.resolve("draft.properties")));
        try (java.util.stream.Stream<Path> paths = Files.walk(dir)) {
            assertFalse(paths.anyMatch(path -> path.getFileName().toString().contains(".tmp.")));
        }
    }
}
