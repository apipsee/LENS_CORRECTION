package com.hermes.lensa;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.RectF;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.Nullable;

public class PreviewView extends View {
    private android.graphics.Bitmap original;
    private android.graphics.Bitmap corrected;
    private boolean compare;
    private float split = 0.5f;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public PreviewView(Context context) { super(context); init(); }
    public PreviewView(Context context, @Nullable AttributeSet attrs) { super(context, attrs); init(); }

    private void init() {
        linePaint.setColor(Color.WHITE);
        linePaint.setStrokeWidth(dp(2));
        linePaint.setShadowLayer(dp(6), 0, 0, Color.argb(120, 0, 0, 0));
    }

    public void setImages(android.graphics.Bitmap original, android.graphics.Bitmap corrected) {
        this.original = original;
        this.corrected = corrected;
        invalidate();
    }

    public void setCompare(boolean value) { compare = value; invalidate(); }
    public boolean isCompare() { return compare; }
    public void setSplit(float value) { split = Math.max(0.08f, Math.min(0.92f, value)); invalidate(); }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (original == null) return;
        RectF dst = destination(original.getWidth(), original.getHeight());
        canvas.drawBitmap(original, null, dst, paint);
        if (corrected != null && compare) {
            int save = canvas.save();
            canvas.clipRect(0, 0, getWidth() * split, getHeight());
            canvas.drawBitmap(corrected, null, destination(corrected.getWidth(), corrected.getHeight()), paint);
            canvas.restoreToCount(save);
            float x = getWidth() * split;
            canvas.drawLine(x, 0, x, getHeight(), linePaint);
            float cy = getHeight() / 2f;
            linePaint.setStyle(Paint.Style.FILL);
            canvas.drawCircle(x, cy, dp(16), linePaint);
            paint.setColor(Color.WHITE);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(2));
            canvas.drawCircle(x, cy, dp(16), paint);
            paint.setStyle(Paint.Style.FILL);
        } else if (corrected != null) {
            canvas.drawBitmap(corrected, null, destination(corrected.getWidth(), corrected.getHeight()), paint);
        }
    }

    private RectF destination(int width, int height) {
        float scale = Math.max(getWidth() / (float) width, getHeight() / (float) height);
        float dw = width * scale, dh = height * scale;
        return new RectF((getWidth() - dw) / 2f, (getHeight() - dh) / 2f,
                (getWidth() + dw) / 2f, (getHeight() + dh) / 2f);
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (!compare) return super.onTouchEvent(event);
        if (event.getAction() == MotionEvent.ACTION_DOWN || event.getAction() == MotionEvent.ACTION_MOVE) {
            setSplit(event.getX() / getWidth());
            return true;
        }
        return super.onTouchEvent(event);
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
