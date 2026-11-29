package com.stickersonoro.editor.media;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public final class AnimatedWebpEncoderTest {
    @Rule public final TemporaryFolder temporaryFolder = new TemporaryFolder();

    @Test public void acceptsMinimumDurationAndMaximumClipBoundary() throws Exception {
        assertTrue(AnimatedWebpEncoder.MAX_NATIVE_RETURN_BYTES > AnimatedWebpEncoder.MAX_OUTPUT_BYTES);
        assertEquals(4 * 1024 * 1024, AnimatedWebpEncoder.MAX_NATIVE_RETURN_BYTES);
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
            encoder.encode(output, 16_000,
                    fps -> source(frame(0), frame(8_000)), 1, () -> false);
            fail("oversized output should be rejected");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("500 KiB"));
        }
        assertFalse(Files.exists(output));
        assertEquals(0, temporaryWebpParts());
    }

    @Test public void retriesQualityBeforeReducingFpsAndReopensSourceEachTime() throws Exception {
        Path output = temporaryFolder.getRoot().toPath().resolve("retry-order.webp");
        FakeBackend backend = new FakeBackend();
        backend.outputs = Arrays.asList(oversized(), oversized(), oversized(), oversized(),
                new byte[] { 8, 9 });
        AnimatedWebpEncoder encoder = new AnimatedWebpEncoder(backend);
        List<Integer> openedFps = new ArrayList<>();
        assertTrue(encoder.encode(output, 16_000, fps -> {
            openedFps.add(fps);
            return source(frame(0), frame(8_000));
        }, 30, () -> false));
        assertEquals(Arrays.asList(85, 70, 55, 40, 40), backend.qualities);
        assertEquals(Arrays.asList(30, 30, 30, 30, 15), openedFps);
        assertEquals(Arrays.asList(16, 16, 16, 16, 16), backend.durations);
        assertEquals(Arrays.asList(0, 8), backend.timestampsByAttempt.get(0));
        assertEquals(Arrays.asList(0, 8), backend.timestampsByAttempt.get(4));
        assertArrayEquals(new byte[] { 8, 9 }, Files.readAllBytes(output));
        assertEquals(5, backend.destroyCount);
    }

    @Test public void retriesNativeSizeLimitSignalWithoutCopyingAnOutputArray() throws Exception {
        Path output = temporaryFolder.getRoot().toPath().resolve("native-size-signal.webp");
        FakeBackend backend = new FakeBackend();
        backend.nativeSizeLimitSignals = 1;
        AnimatedWebpEncoder encoder = new AnimatedWebpEncoder(backend);
        assertTrue(encoder.encode(output, 16_000,
                fps -> source(frame(0), frame(8_000)), 30, () -> false));
        assertEquals(Arrays.asList(85, 70), backend.qualities);
        assertArrayEquals(backend.encoded, Files.readAllBytes(output));
        assertEquals(2, backend.destroyCount);
    }

    @Test public void stopsAfterBoundedRetriesAndPreservesExistingDestination() throws Exception {
        Path output = temporaryFolder.getRoot().toPath().resolve("retry-bound.webp");
        byte[] original = { 3, 2, 1 };
        Files.write(output, original);
        FakeBackend backend = new FakeBackend();
        backend.outputs = Arrays.asList(oversized(), oversized(), oversized(), oversized(), oversized());
        AnimatedWebpEncoder encoder = new AnimatedWebpEncoder(backend);
        AtomicInteger opened = new AtomicInteger();
        try {
            encoder.encode(output, 16_000, fps -> {
                opened.incrementAndGet();
                return source(frame(0), frame(8_000));
            }, 30, () -> false);
            fail("size limit must be explicit after bounded retries");
        } catch (AnimatedWebpEncoder.SizeLimitException expected) {
            assertTrue(expected.getMessage().contains("500 KiB"));
            assertTrue(expected.getMessage().contains("shorten"));
        }
        assertEquals(AnimatedWebpEncoder.MAX_ATTEMPTS, opened.get());
        assertEquals(AnimatedWebpEncoder.MAX_ATTEMPTS, backend.destroyCount);
        assertArrayEquals(original, Files.readAllBytes(output));
        assertEquals(0, temporaryWebpParts());
    }

    @Test public void cancellationDuringRetryLeavesDestinationAndCreatesNoPartialOutput() throws Exception {
        Path output = temporaryFolder.getRoot().toPath().resolve("cancel-retry.webp");
        byte[] original = { 6, 6 };
        Files.write(output, original);
        FakeBackend backend = new FakeBackend();
        backend.outputs = Arrays.asList(oversized(), new byte[] { 7 });
        AtomicInteger checks = new AtomicInteger();
        AnimatedWebpEncoder encoder = new AnimatedWebpEncoder(backend);
        boolean complete = encoder.encode(output, 16_000,
                fps -> source(frame(0), frame(8_000)), 30,
                () -> checks.incrementAndGet() >= 7);
        assertFalse(complete);
        assertArrayEquals(original, Files.readAllBytes(output));
        assertEquals(1, backend.destroyCount);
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
            assertEquals(0, releaseFailure.getSuppressed().length);
        } finally {
            Path leftover;
            try (java.util.stream.Stream<Path> files = Files.list(temporaryFolder.getRoot().toPath())) {
                leftover = files.filter(path -> path.getFileName().toString().endsWith(".webp-part"))
                        .findFirst().orElse(null);
            }
            if (leftover != null) Files.deleteIfExists(leftover);
        }
        assertEquals(1, backend.destroyCount);
        assertEquals(0, deleteAttempts.get());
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
        assertEquals(0, deleteAttempts.get());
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

    private static byte[] oversized() {
        return new byte[AnimatedWebpEncoder.MAX_OUTPUT_BYTES + 1];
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
        int outputIndex;
        int nativeSizeLimitSignals;
        List<byte[]> outputs;
        final List<Integer> qualities = new ArrayList<>();
        final List<Integer> durations = new ArrayList<>();
        final List<List<Integer>> timestampsByAttempt = new ArrayList<>();
        RuntimeException destroyFailure;
        Error destroyError;
        @Override public long create(int quality) {
            createCount++;
            qualities.add(quality);
            timestampsByAttempt.add(new ArrayList<>());
            return createCount;
        }
        @Override public void add(long handle, byte[] rgba, int timestampMs) {
            timestampsByAttempt.get((int) handle - 1).add(timestampMs);
        }
        @Override public byte[] finish(long handle, int durationMs) throws IOException {
            durations.add(durationMs);
            if (nativeSizeLimitSignals > 0) {
                nativeSizeLimitSignals--;
                throw new AnimatedWebpEncoder.SizeLimitException(
                        "Animated WebP attempt exceeds the 4 MiB native return ceiling");
            }
            return outputs == null ? encoded : outputs.get(outputIndex++);
        }
        @Override public void destroy(long handle) {
            destroyCount++;
            if (destroyFailure != null) throw destroyFailure;
            if (destroyError != null) throw destroyError;
        }
    }
}
