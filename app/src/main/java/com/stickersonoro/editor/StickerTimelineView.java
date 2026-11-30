package com.stickersonoro.editor;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Thumbnail timeline with independently draggable clip handles and a playback head. */
public final class StickerTimelineView extends View {
    public interface OnRangeChangeListener { void onRangeChanged(int startMs, int lengthMs); }

    private static final int ACCENT = 0xfff4ff85;
    private static final int TRACK = 0xff292d29;
    private static final int SCRIM = 0xb9000000;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final float handleHitRadius;
    private final float handleRadius;
    private final float handleWidth;
    private final List<Bitmap> thumbnails = new ArrayList<>();
    private int durationMs;
    private int startMs;
    private int lengthMs;
    private int playheadMs;
    private int activeHandle;
    private float downX;
    private OnRangeChangeListener listener;

    public StickerTimelineView(Context context) {
        super(context);
        handleHitRadius = dp(24);
        handleRadius = dp(7);
        handleWidth = dp(3);
        setMinimumHeight(Math.round(dp(88)));
        setFocusable(true);
        setContentDescription("Línea de tiempo del video");
    }

    public void setOnRangeChangeListener(OnRangeChangeListener listener) { this.listener = listener; }

    public void setThumbnails(List<Bitmap> images) {
        thumbnails.clear();
        if (images != null) thumbnails.addAll(images);
        invalidate();
    }

    public void setSelection(int durationMs, int startMs, int lengthMs) {
        this.durationMs = Math.max(0, durationMs);
        this.startMs = Math.max(0, startMs);
        this.lengthMs = Math.max(0, Math.min(lengthMs, this.durationMs - this.startMs));
        playheadMs = Math.max(this.startMs, Math.min(playheadMs, this.startMs + this.lengthMs));
        updateDescription();
        invalidate();
    }

    public void setPlayheadMs(int positionMs) {
        playheadMs = durationMs <= 0 ? 0 : Math.max(0, Math.min(positionMs, durationMs));
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float left = getPaddingLeft();
        float right = getWidth() - getPaddingRight();
        float top = dp(10);
        float bottom = Math.max(top + dp(52), getHeight() - dp(10));
        if (right <= left || bottom <= top) return;
        RectF track = new RectF(left, top, right, bottom);
        paint.setColor(TRACK);
        paint.setStyle(Paint.Style.FILL);
        canvas.drawRoundRect(track, dp(8), dp(8), paint);
        canvas.save();
        canvas.clipRect(track);
        if (!thumbnails.isEmpty()) {
            float cellWidth = track.width() / thumbnails.size();
            for (int i = 0; i < thumbnails.size(); i++) {
                Bitmap bitmap = thumbnails.get(i);
                if (bitmap == null || bitmap.isRecycled()) continue;
                RectF target = new RectF(track.left + i * cellWidth, track.top,
                        track.left + (i + 1) * cellWidth + 1f, track.bottom);
                canvas.drawBitmap(bitmap, null, target, paint);
            }
        }
        if (durationMs > 0) {
            float selectionLeft = xForMs(track, startMs);
            float selectionRight = xForMs(track, startMs + lengthMs);
            paint.setColor(SCRIM);
            canvas.drawRect(track.left, track.top, selectionLeft, track.bottom, paint);
            canvas.drawRect(selectionRight, track.top, track.right, track.bottom, paint);
            paint.setColor(0x34f4ff85);
            canvas.drawRect(selectionLeft, track.top, selectionRight, track.bottom, paint);
            paint.setColor(ACCENT);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(2));
            canvas.drawRoundRect(new RectF(selectionLeft, track.top, selectionRight, track.bottom),
                    dp(8), dp(8), paint);
            paint.setStyle(Paint.Style.FILL);
            drawHandle(canvas, selectionLeft, track);
            drawHandle(canvas, selectionRight, track);
            float headX = xForMs(track, playheadMs);
            paint.setColor(0xffffffff);
            paint.setStrokeWidth(dp(2));
            canvas.drawLine(headX, track.top - dp(3), headX, track.bottom + dp(3), paint);
            canvas.drawCircle(headX, track.top - dp(3), dp(4), paint);
        }
        canvas.restore();
    }

    private void drawHandle(Canvas canvas, float x, RectF track) {
        paint.setColor(ACCENT);
        RectF handle = new RectF(x - handleWidth / 2, track.top, x + handleWidth / 2, track.bottom);
        canvas.drawRoundRect(handle, handleWidth, handleWidth, paint);
        canvas.drawCircle(x, track.centerY(), handleRadius, paint);
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (durationMs <= 0) return false;
        float left = getPaddingLeft();
        float right = getWidth() - getPaddingRight();
        if (right <= left) return false;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = event.getX();
                float startX = left + (right - left) * startMs / durationMs;
                float endX = left + (right - left) * (startMs + lengthMs) / durationMs;
                activeHandle = Math.abs(downX - startX) <= Math.abs(downX - endX) ? 1 : 2;
                if (Math.min(Math.abs(downX - startX), Math.abs(downX - endX)) > handleHitRadius) {
                    activeHandle = downX < startX ? 1 : (downX > endX ? 2 : activeHandle);
                }
                requestFocus();
                getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            case MotionEvent.ACTION_MOVE:
            case MotionEvent.ACTION_UP:
                updateHandle(event.getX(), left, right, event.getActionMasked() == MotionEvent.ACTION_UP);
                if (event.getActionMasked() == MotionEvent.ACTION_UP) {
                    getParent().requestDisallowInterceptTouchEvent(false);
                    performClick();
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                getParent().requestDisallowInterceptTouchEvent(false);
                return true;
            default:
                return false;
        }
    }

    private void updateHandle(float x, float left, float right, boolean notify) {
        int value = Math.round((Math.max(left, Math.min(right, x)) - left)
                * durationMs / Math.max(1f, right - left));
        int minimum = Math.min(durationMs, ClipBounds.MIN_CLIP_MS);
        int maximum = Math.min(durationMs, ClipBounds.MAX_CLIP_MS);
        if (activeHandle == 1) {
            int end = startMs + lengthMs;
            startMs = Math.max(0, Math.min(value, end - minimum));
            if (end - startMs > maximum) startMs = end - maximum;
        } else {
            int end = Math.max(startMs + minimum, Math.min(value, durationMs));
            if (end - startMs > maximum) end = startMs + maximum;
            lengthMs = end - startMs;
        }
        playheadMs = Math.max(startMs, Math.min(playheadMs, startMs + lengthMs));
        updateDescription();
        invalidate();
        if (notify && listener != null) listener.onRangeChanged(startMs, lengthMs);
    }

    @Override public boolean onKeyDown(int keyCode, KeyEvent event) {
        if ((keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT)
                && durationMs > 0) {
            int delta = keyCode == KeyEvent.KEYCODE_DPAD_LEFT ? -100 : 100;
            if (activeHandle == 1) {
                int end = startMs + lengthMs;
                int minimum = Math.min(durationMs, ClipBounds.MIN_CLIP_MS);
                startMs = Math.max(0, Math.min(end - minimum, startMs + delta));
                lengthMs = end - startMs;
            } else {
                int minimum = Math.min(durationMs, ClipBounds.MIN_CLIP_MS);
                int end = Math.max(startMs + minimum,
                        Math.min(durationMs, startMs + lengthMs + delta));
                lengthMs = Math.min(ClipBounds.MAX_CLIP_MS, end - startMs);
            }
            updateDescription();
            invalidate();
            if (listener != null) listener.onRangeChanged(startMs, lengthMs);
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName("android.widget.SeekBar");
        info.setScrollable(true);
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
    }

    @Override public boolean performAccessibilityAction(int action, android.os.Bundle args) {
        if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) {
            return onKeyDown(KeyEvent.KEYCODE_DPAD_RIGHT, new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT));
        }
        if (action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) {
            return onKeyDown(KeyEvent.KEYCODE_DPAD_LEFT, new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT));
        }
        return super.performAccessibilityAction(action, args);
    }

    @Override public boolean performClick() { super.performClick(); return true; }

    private void updateDescription() {
        setContentDescription(String.format(Locale.getDefault(),
                "Línea de tiempo, inicio %s, fin %s. Enfoca y usa flechas para ajustar el tirador activo.",
                time(startMs), time(startMs + lengthMs)));
    }

    private float xForMs(RectF track, int millis) {
        return track.left + track.width() * millis / Math.max(1f, durationMs);
    }

    private static String time(int millis) {
        return String.format(Locale.getDefault(), "%d:%02d.%02d", millis / 60_000,
                (millis / 1_000) % 60, (millis / 10) % 100);
    }

    private float dp(int value) {
        return value * getResources().getDisplayMetrics().density;
    }
}
