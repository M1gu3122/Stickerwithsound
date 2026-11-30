package com.stickersonoro.editor.media;

import static org.junit.Assert.assertTrue;

import android.content.Context;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.Test;
import org.junit.runner.RunWith;

/** Runs the real JNI encoder and libwebp round-trip validation on an Android device. */
@RunWith(AndroidJUnit4.class)
public final class AnimatedWebpEncoderNativeTest {
    @Test public void encodesRepeatedIdenticalFramesFromStaticVideo() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Path output = context.getCacheDir().toPath().resolve("encoder-identical-frames-test.webp");
        Files.deleteIfExists(output);
        byte[] frame = new byte[AnimatedWebpEncoder.BYTES_PER_FRAME];
        for (int i = 0; i < frame.length; i += 4) {
            frame[i] = 32;
            frame[i + 1] = (byte) 160;
            frame[i + 2] = (byte) 208;
            frame[i + 3] = (byte) 0xff;
        }
        AnimatedWebpEncoder.Frame[] frames = {
                new AnimatedWebpEncoder.Frame(frame, 0),
                new AnimatedWebpEncoder.Frame(frame.clone(), 40_000)
        };
        boolean complete = new AnimatedWebpEncoder().encode(output, 80_000, new AnimatedWebpEncoder.FrameSource() {
            int next;
            @Override public AnimatedWebpEncoder.Frame next() {
                return next < frames.length ? frames[next++] : null;
            }
        }, () -> false);
        assertTrue(complete);
        assertTrue(Files.size(output) > 0);
        assertTrue(Files.size(output) <= AnimatedWebpEncoder.MAX_OUTPUT_BYTES);
        Files.deleteIfExists(output);
    }

    @Test public void encodesAnimatedTransparentRgbaFrames() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Path output = context.getCacheDir().toPath().resolve("encoder-native-test.webp");
        Files.deleteIfExists(output);
        byte[] opaque = new byte[AnimatedWebpEncoder.BYTES_PER_FRAME];
        for (int i = 3; i < opaque.length; i += 4) opaque[i] = (byte) 0xff;
        byte[] transparent = opaque.clone();
        for (int y = 64; y < 192; y++) {
            for (int x = 64; x < 192; x++) {
                transparent[(y * AnimatedWebpEncoder.WIDTH + x) * 4 + 3] = 0;
            }
        }
        AnimatedWebpEncoder.Frame[] frames = {
                new AnimatedWebpEncoder.Frame(opaque, 0),
                new AnimatedWebpEncoder.Frame(transparent, 40_000)
        };
        boolean complete = new AnimatedWebpEncoder().encode(output, 80_000, new AnimatedWebpEncoder.FrameSource() {
            int next;
            @Override public AnimatedWebpEncoder.Frame next() {
                return next < frames.length ? frames[next++] : null;
            }
        }, () -> false);
        assertTrue(complete);
        assertTrue(Files.size(output) > 0);
        assertTrue(Files.size(output) <= AnimatedWebpEncoder.MAX_OUTPUT_BYTES);
        Files.deleteIfExists(output);
    }
}
