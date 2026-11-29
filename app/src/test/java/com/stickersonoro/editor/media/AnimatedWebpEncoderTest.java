package com.stickersonoro.editor.media;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public final class AnimatedWebpEncoderTest {
    @Rule public final TemporaryFolder temporaryFolder = new TemporaryFolder();

    @Test public void acceptsMinimumDurationAndMaximumClipBoundary() throws Exception {
        assertEquals(16, AnimatedWebpEncoder.validateClipDurationUs(16_000));
        assertEquals(10_000, AnimatedWebpEncoder.validateClipDurationUs(10_000_000));
        AnimatedWebpEncoder.validateFrameCount(2);
        AnimatedWebpEncoder.validateFrameCount(300);
        AnimatedWebpEncoder.validateFrame(
                new AnimatedWebpEncoder.Frame(new byte[AnimatedWebpEncoder.BYTES_PER_FRAME], 0),
                0, -1L, -1, 16_000, 16);
        AnimatedWebpEncoder.validateFrame(
                new AnimatedWebpEncoder.Frame(new byte[AnimatedWebpEncoder.BYTES_PER_FRAME], 8_000),
                1, 0, 0, 16_000, 16);
        AnimatedWebpEncoder.validateFinalDuration(8_000, 8, 16_000, 16);
        AnimatedWebpEncoder.validateFinalDuration(9_992_000, 9_992, 10_000_000, 10_000);
    }

    @Test public void roundsSourceMicrosecondsToWebpMillisecondTimestamps() {
        assertEquals(0, AnimatedWebpEncoder.toWebpMilliseconds(499));
        assertEquals(1, AnimatedWebpEncoder.toWebpMilliseconds(500));
        assertEquals(8, AnimatedWebpEncoder.toWebpMilliseconds(8_499));
        assertEquals(9, AnimatedWebpEncoder.toWebpMilliseconds(8_500));
    }

    @Test public void rejectsOutOfRangeDurationAndFrameCount() throws Exception {
        assertIoFailure(() -> AnimatedWebpEncoder.validateClipDurationUs(15_999));
        assertIoFailure(() -> AnimatedWebpEncoder.validateClipDurationUs(8_000));
        assertIoFailure(() -> AnimatedWebpEncoder.validateClipDurationUs(10_000_001));
        assertIoFailure(() -> AnimatedWebpEncoder.validateFrameCount(1));
        assertIoFailure(() -> AnimatedWebpEncoder.validateFrameCount(301));
    }

    @Test public void rejectsImpossibleEightMillisecondClipBeforeStartingNativeEncoder() throws Exception {
        FakeBackend backend = new FakeBackend();
        AnimatedWebpEncoder encoder = new AnimatedWebpEncoder(backend);
        assertIoFailure(() -> encoder.encode(temporaryFolder.getRoot().toPath().resolve("x"),
                8_000, source(frame(0), frame(8_000)), () -> false));
        assertEquals(0, backend.createCount);
    }

    @Test public void rejectsBadRgbaBufferAndNonzeroFirstTimestamp() throws Exception {
        assertIoFailure(() -> AnimatedWebpEncoder.validateFrame(
                new AnimatedWebpEncoder.Frame(new byte[16], 0), 0, -1, -1, 100_000, 100));
        assertIoFailure(() -> AnimatedWebpEncoder.validateFrame(
                new AnimatedWebpEncoder.Frame(new byte[AnimatedWebpEncoder.BYTES_PER_FRAME], 1),
                0, -1, -1, 100_000, 100));
    }

    @Test public void rejectsNonmonotonicAndSubEightMillisecondTimestamps() throws Exception {
        byte[] pixels = new byte[AnimatedWebpEncoder.BYTES_PER_FRAME];
        AnimatedWebpEncoder.validateFrame(new AnimatedWebpEncoder.Frame(pixels, 0),
                0, -1, -1, 100_000, 100);
        assertIoFailure(() -> AnimatedWebpEncoder.validateFrame(
                new AnimatedWebpEncoder.Frame(pixels, 7_000), 1, 0, 0, 100_000, 100));
        assertIoFailure(() -> AnimatedWebpEncoder.validateFrame(
                new AnimatedWebpEncoder.Frame(pixels, 24_000), 1, 25_000, 25, 100_000, 100));
        assertIoFailure(() -> AnimatedWebpEncoder.validateFinalDuration(93_000, 93, 100_000, 100));
    }

    @Test public void publishesOnlyCompleteOutputAndReplacesDestinationAtomically() throws Exception {
        Path output = temporaryFolder.getRoot().toPath().resolve("animation.webp");
        Files.write(output, new byte[] { 9, 9 });
        FakeBackend backend = new FakeBackend();
        AnimatedWebpEncoder encoder = new AnimatedWebpEncoder(backend);
        assertTrue(encoder.encode(output, 16_000, source(frame(0), frame(8_000)), () -> false));
        assertArrayEquals(backend.encoded, Files.readAllBytes(output));
        assertEquals(1, backend.destroyCount);
        assertEquals(0, temporaryWebpParts());
    }

    @Test public void publishesToOneCharacterDestinationName() throws Exception {
        Path output = temporaryFolder.getRoot().toPath().resolve("x");
        AnimatedWebpEncoder encoder = new AnimatedWebpEncoder(new FakeBackend());
        assertTrue(encoder.encode(output, 16_000, source(frame(0), frame(8_000)), () -> false));
        assertArrayEquals(new byte[] { 1, 2, 3, 4 }, Files.readAllBytes(output));
        assertEquals(0, temporaryWebpParts());
    }

    @Test public void cancellationAfterTemporaryWritePreservesExistingDestinationAndCleansTemp()
            throws Exception {
        Path output = temporaryFolder.getRoot().toPath().resolve("existing.webp");
        byte[] original = new byte[] { 4, 5, 6 };
        Files.write(output, original);
        AtomicInteger cancellationChecks = new AtomicInteger();
        AnimatedWebpEncoder encoder = new AnimatedWebpEncoder(new FakeBackend());
        boolean completed = encoder.encode(output, 16_000, source(frame(0), frame(8_000)),
                () -> cancellationChecks.incrementAndGet() >= 7);
        assertFalse(completed);
        assertArrayEquals(original, Files.readAllBytes(output));
        assertEquals(0, temporaryWebpParts());
    }

    @Test public void sourceFailureAfterAFramePreservesDestinationAndPublishesNoPartialOutput()
            throws Exception {
        Path output = temporaryFolder.getRoot().toPath().resolve("decode-failure.webp");
        byte[] original = new byte[] { 7, 8, 9 };
        Files.write(output, original);
        FakeBackend backend = new FakeBackend();
        AnimatedWebpEncoder encoder = new AnimatedWebpEncoder(backend);
        AtomicInteger reads = new AtomicInteger();
        AnimatedWebpEncoder.FrameSource source = () -> {
            if (reads.getAndIncrement() == 0) return frame(0);
            throw new IOException("frame decode failed");
        };

        try {
            encoder.encode(output, 16_000, source, () -> false);
            fail("source failure must abort the animation");
        } catch (IOException expected) {
            assertEquals("frame decode failed", expected.getMessage());
        }

        assertArrayEquals(original, Files.readAllBytes(output));
        assertEquals(1, backend.destroyCount);
        assertEquals(0, temporaryWebpParts());
    }

    @Test public void rejectsOversizedOutputWithoutPublishing() throws Exception {
        Path output = temporaryFolder.getRoot().toPath().resolve("oversized.webp");
        FakeBackend backend = new FakeBackend();
        backend.encoded = new byte[AnimatedWebpEncoder.MAX_OUTPUT_BYTES + 1];
        AnimatedWebpEncoder encoder = new AnimatedWebpEncoder(backend);
        try {
            encoder.encode(output, 16_000, source(frame(0), frame(8_000)), () -> false);
            fail("oversized output should be rejected");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("500 KiB"));
        }
        assertFalse(Files.exists(output));
        assertEquals(0, temporaryWebpParts());
    }

    @Test public void preservesPrimaryFailureAndAttemptsAllCleanup() throws Exception {
        Path output = temporaryFolder.getRoot().toPath().resolve("cleanup.webp");
        AtomicInteger cancellationChecks = new AtomicInteger();
        FakeBackend backend = new FakeBackend();
        backend.destroyFailure = new IllegalStateException("native destroy failed");
        AtomicInteger deleteAttempts = new AtomicInteger();
        AnimatedWebpEncoder encoder = new AnimatedWebpEncoder(backend, path -> {
            deleteAttempts.incrementAndGet();
            assertTrue(Files.exists(path));
            throw new IOException("temporary delete failed");
        });

        try {
            encoder.encode(output, 16_000, source(frame(0), frame(8_000)), () -> {
                if (cancellationChecks.incrementAndGet() >= 7) {
                    throw new IllegalStateException("primary cancellation failure");
                }
                return false;
            });
            fail("primary failure should propagate");
        } catch (IOException expected) {
            assertEquals("Animated WebP encoding failed: primary cancellation failure",
                    expected.getMessage());
            assertEquals("primary cancellation failure", expected.getCause().getMessage());
            assertEquals(1, expected.getSuppressed().length);
            Throwable releaseFailure = expected.getSuppressed()[0];
            assertEquals("Failed to release native encoder", releaseFailure.getMessage());
            assertEquals(1, releaseFailure.getSuppressed().length);
            assertEquals("Failed to delete temporary WebP output",
                    releaseFailure.getSuppressed()[0].getMessage());
        } finally {
            Path leftover;
            try (java.util.stream.Stream<Path> files = Files.list(temporaryFolder.getRoot().toPath())) {
                leftover = files.filter(path -> path.getFileName().toString().endsWith(".webp-part"))
                        .findFirst().orElse(null);
            }
            if (leftover != null) Files.deleteIfExists(leftover);
        }
        assertEquals(1, backend.destroyCount);
        assertEquals(1, deleteAttempts.get());
        assertEquals(0, temporaryWebpParts());
    }

    @Test public void fatalNativeReleaseStillDeletesTempAndPropagatesError() throws Exception {
        Path output = temporaryFolder.getRoot().toPath().resolve("fatal-cleanup.webp");
        AtomicInteger cancellationChecks = new AtomicInteger();
        AtomicInteger deleteAttempts = new AtomicInteger();
        FakeBackend backend = new FakeBackend();
        backend.destroyError = new AssertionError("fatal native release");
        AnimatedWebpEncoder encoder = new AnimatedWebpEncoder(backend, path -> {
            deleteAttempts.incrementAndGet();
            Files.deleteIfExists(path);
        });

        try {
            encoder.encode(output, 16_000, source(frame(0), frame(8_000)),
                    () -> cancellationChecks.incrementAndGet() >= 7);
            fail("fatal Error from native release must propagate");
        } catch (AssertionError expected) {
            assertEquals("fatal native release", expected.getMessage());
        }
        assertFalse(Files.exists(output));
        assertEquals(1, backend.destroyCount);
        assertEquals(1, deleteAttempts.get());
        assertEquals(0, temporaryWebpParts());
    }

    private int temporaryWebpParts() throws IOException {
        try (java.util.stream.Stream<Path> files = Files.list(temporaryFolder.getRoot().toPath())) {
            return (int) files.filter(path -> path.getFileName().toString().endsWith(".webp-part")).count();
        }
    }

    private static AnimatedWebpEncoder.Frame frame(long timestampUs) {
        return new AnimatedWebpEncoder.Frame(new byte[AnimatedWebpEncoder.BYTES_PER_FRAME],
                timestampUs);
    }

    private static AnimatedWebpEncoder.FrameSource source(AnimatedWebpEncoder.Frame... frames) {
        return new AnimatedWebpEncoder.FrameSource() {
            private int index;
            @Override public AnimatedWebpEncoder.Frame next() {
                return index < frames.length ? frames[index++] : null;
            }
        };
    }

    private static void assertIoFailure(IoAction action) throws Exception {
        try {
            action.run();
            fail("expected IOException");
        } catch (IOException expected) {
            // Expected validation failure.
        }
    }

    private interface IoAction { void run() throws Exception; }

    private static final class FakeBackend implements AnimatedWebpEncoder.Backend {
        byte[] encoded = new byte[] { 1, 2, 3, 4 };
        int destroyCount;
        int createCount;
        RuntimeException destroyFailure;
        Error destroyError;
        @Override public long create() { createCount++; return 1L; }
        @Override public void add(long handle, byte[] rgba, int timestampMs) { }
        @Override public byte[] finish(long handle, int durationMs) { return encoded; }
        @Override public void destroy(long handle) {
            destroyCount++;
            if (destroyFailure != null) throw destroyFailure;
            if (destroyError != null) throw destroyError;
        }
    }
}
