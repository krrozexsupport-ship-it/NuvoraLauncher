package com.nuvora.launcher.Utile;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewParent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.res.ResourcesCompat;

import com.nuvora.launcher.R;

/**
 * Vertical A-Z and '#' quick-scroll index bar for the app drawer with
 * Niagara Launcher-style wave animation, persistent active-letter selection,
 * RecyclerView scroll synchronization, and desktop mouse hover support.
 */
public class AlphabetIndexView extends View {

    private static final String[] LETTERS = {
            "A", "B", "C", "D", "E", "F", "G", "H", "I", "J", "K", "L", "M",
            "N", "O", "P", "Q", "R", "S", "T", "U", "V", "W", "X", "Y", "Z", "#"
    };

    private static final float BASE_TEXT_SIZE_SP = 10f;
    private static final float MAX_SCALE_BOOST = 0.65f;
    private static final float WAVE_RADIUS_ITEMS = 4.2f;
    private static final float RESTING_RIGHT_OFFSET_DP = 13f;
    private static final float MAX_WAVE_OFFSET_DP = 36f;
    private static final float TOUCH_STRIP_WIDTH_DP = 32f;
    private static final float SCROLL_WAVE_STRENGTH = 0.7f;
    private static final float HOVER_WAVE_STRENGTH = 0.85f;
    private static final float WAVE_LERP_SPEED = 18f;
    private static final float FOCAL_LERP_SPEED = 26f;
    private static final int INACTIVE_ALPHA = 0xB3;
    private static final int ACTIVE_ALPHA = 0xFF;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float baseTextSizePx;
    private float restingRightOffsetPx;
    private float maxWaveOffsetPx;
    private float touchStripWidthPx;

    private int activeIndex = -1;
    private int hoverIndex = -1;
    private boolean isTouching = false;
    private boolean isHovering = false;
    private boolean isListScrolling = false;

    private float waveStrength = 0f;
    private float targetWaveStrength = 0f;
    private float focalIndex = -1f;
    private float targetFocalIndex = -1f;
    private long lastFrameTimeMs = 0L;

    private OnLetterSelectedListener listener;

    public interface OnLetterSelectedListener {
        void onLetterSelected(String letter);
    }

    public AlphabetIndexView(@NonNull Context context) {
        super(context);
        init(context);
    }

    public AlphabetIndexView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public AlphabetIndexView(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    private void init(Context context) {
        float density = getResources().getDisplayMetrics().density;
        float scaledDensity = getResources().getDisplayMetrics().scaledDensity;
        baseTextSizePx = BASE_TEXT_SIZE_SP * scaledDensity;
        restingRightOffsetPx = RESTING_RIGHT_OFFSET_DP * density;
        maxWaveOffsetPx = MAX_WAVE_OFFSET_DP * density;
        touchStripWidthPx = TOUCH_STRIP_WIDTH_DP * density;

        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(baseTextSizePx);
        Typeface tf = ResourcesCompat.getFont(context, R.font.dms_mediudm);
        if (tf != null) {
            paint.setTypeface(tf);
        }
    }

    public void setOnLetterSelectedListener(@Nullable OnLetterSelectedListener listener) {
        this.listener = listener;
    }

    /**
     * Returns true while the user is actively touching or dragging on the index bar.
     */
    public boolean isDragging() {
        return isTouching;
    }

    /**
     * Returns true if the given raw screen X coordinate falls within the interactive right-edge strip.
     */
    public boolean isPointInTouchStrip(float rawX) {
        int[] loc = new int[2];
        getLocationOnScreen(loc);
        float rightEdge = loc[0] + getWidth();
        float stripLeft = Math.max(loc[0], rightEdge - getPaddingRight() - touchStripWidthPx);
        return rawX >= stripLeft && rawX <= rightEdge;
    }

    /**
     * Updates the highlighted letter to match the current list scroll position.
     * Ignored while the user is actively dragging on the index bar.
     */
    public void setActiveLetter(@Nullable String letter) {
        setActiveLetter(letter, false);
    }

    /**
     * Updates the highlighted letter to match the current list scroll position,
     * optionally triggering the wave animation along the alphabet line.
     */
    public void setActiveLetter(@Nullable String letter, boolean animateWave) {
        if (isTouching) {
            return;
        }
        int newIndex = indexOfLetter(letter);
        if (newIndex == activeIndex && (!animateWave || newIndex < 0)) {
            return;
        }
        activeIndex = newIndex;
        if (newIndex >= 0) {
            targetFocalIndex = newIndex;
            if (focalIndex < 0f) {
                focalIndex = newIndex;
            }
            if (animateWave || isListScrolling) {
                targetWaveStrength = SCROLL_WAVE_STRENGTH;
            }
        } else if (!isHovering) {
            targetWaveStrength = 0f;
        }
        startAnimationIfNeeded();
    }

    /**
     * Notifies the index bar whether the attached list is currently scrolling.
     * When scrolling stops, the wave relaxes while keeping the active letter selected.
     */
    public void setScrolling(boolean scrolling) {
        if (isTouching || isListScrolling == scrolling) {
            return;
        }
        isListScrolling = scrolling;
        if (scrolling) {
            targetWaveStrength = activeIndex >= 0 ? SCROLL_WAVE_STRENGTH : 0f;
        } else if (!isHovering) {
            targetWaveStrength = 0f;
        }
        startAnimationIfNeeded();
    }

    /**
     * Clears the active letter selection and relaxes any active wave.
     */
    public void clearActiveLetter() {
        if (isTouching) {
            return;
        }
        activeIndex = -1;
        isListScrolling = false;
        if (!isHovering) {
            targetWaveStrength = 0f;
        }
        startAnimationIfNeeded();
    }

    private int indexOfLetter(@Nullable String letter) {
        if (letter == null || letter.isEmpty()) {
            return -1;
        }
        char ch = Character.toUpperCase(letter.charAt(0));
        if (ch >= 'A' && ch <= 'Z') {
            return ch - 'A';
        }
        return LETTERS.length - 1;
    }

    private void startAnimationIfNeeded() {
        lastFrameTimeMs = SystemClock.uptimeMillis();
        postInvalidateOnAnimation();
    }

    private boolean stepAnimation() {
        long now = SystemClock.uptimeMillis();
        float dt = lastFrameTimeMs > 0L ? Math.min((now - lastFrameTimeMs) / 1000f, 0.05f) : 0.016f;
        lastFrameTimeMs = now;

        boolean needsNextFrame = false;

        float waveDiff = targetWaveStrength - waveStrength;
        if (Math.abs(waveDiff) > 0.002f) {
            float factor = 1f - (float) Math.exp(-WAVE_LERP_SPEED * dt);
            waveStrength += waveDiff * factor;
            needsNextFrame = true;
        } else {
            waveStrength = targetWaveStrength;
            if (waveStrength == 0f && !isTouching && !isListScrolling && !isHovering) {
                focalIndex = -1f;
                targetFocalIndex = -1f;
            }
        }

        if (targetFocalIndex >= 0f) {
            if (focalIndex < 0f) {
                focalIndex = targetFocalIndex;
            } else {
                float focalDiff = targetFocalIndex - focalIndex;
                if (Math.abs(focalDiff) > 0.005f) {
                    float factor = 1f - (float) Math.exp(-FOCAL_LERP_SPEED * dt);
                    focalIndex += focalDiff * factor;
                    needsNextFrame = true;
                } else {
                    focalIndex = targetFocalIndex;
                }
            }
        }

        return needsNextFrame;
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        int height = getHeight() - getPaddingTop() - getPaddingBottom();
        if (height <= 0) {
            return;
        }

        boolean animateMore = stepAnimation();

        float itemHeight = (float) height / LETTERS.length;
        int usableWidth = getWidth() - getPaddingLeft() - getPaddingRight();
        float restingX = usableWidth > restingRightOffsetPx * 2f
                ? getWidth() - getPaddingRight() - restingRightOffsetPx
                : getPaddingLeft() + usableWidth / 2f;
        float safeWaveOffset = Math.min(maxWaveOffsetPx,
                Math.max(0f, restingX - getPaddingLeft() - baseTextSizePx * 0.9f));

        for (int i = 0; i < LETTERS.length; i++) {
            float influence = 0f;
            if (waveStrength > 0.001f && focalIndex >= 0f) {
                float distance = Math.abs(i - focalIndex);
                if (distance < WAVE_RADIUS_ITEMS) {
                    float norm = distance / WAVE_RADIUS_ITEMS;
                    float bell = 0.5f * (1f + (float) Math.cos(Math.PI * norm));
                    influence = bell * waveStrength;
                }
            }

            boolean isSelected = (i == activeIndex) || (isHovering && i == hoverIndex);
            float scale = 1f + MAX_SCALE_BOOST * influence;
            paint.setTextSize(baseTextSizePx * scale);
            paint.setFakeBoldText(isSelected);

            int alpha = isSelected
                    ? ACTIVE_ALPHA
                    : (int) (INACTIVE_ALPHA + (ACTIVE_ALPHA - INACTIVE_ALPHA) * influence);
            paint.setColor(Color.argb(alpha, 255, 255, 255));

            Paint.FontMetrics fm = paint.getFontMetrics();
            float textOffset = -(fm.ascent + fm.descent) / 2f;
            float drawX = restingX - safeWaveOffset * influence;
            float centerY = getPaddingTop() + itemHeight * i + itemHeight / 2f + textOffset;
            canvas.drawText(LETTERS[i], drawX, centerY, paint);
        }

        if (animateMore) {
            postInvalidateOnAnimation();
        }
    }

    @Override
    public boolean onHoverEvent(MotionEvent event) {
        if (isTouching) {
            return super.onHoverEvent(event);
        }
        int action = event.getActionMasked();
        int usableHeight = getHeight() - getPaddingTop() - getPaddingBottom();
        float touchStripLeft = Math.max(0f, getWidth() - getPaddingRight() - touchStripWidthPx);

        if (action == MotionEvent.ACTION_HOVER_EXIT || usableHeight <= 0 || event.getX() < touchStripLeft) {
            if (isHovering) {
                isHovering = false;
                hoverIndex = -1;
                if (!isListScrolling) {
                    targetWaveStrength = 0f;
                }
                startAnimationIfNeeded();
            }
            return false;
        }

        if (action == MotionEvent.ACTION_HOVER_ENTER || action == MotionEvent.ACTION_HOVER_MOVE) {
            isHovering = true;
            targetWaveStrength = HOVER_WAVE_STRENGTH;
            float y = event.getY() - getPaddingTop();
            float itemHeight = (float) usableHeight / LETTERS.length;
            float continuousIndex = (y / itemHeight) - 0.5f;
            targetFocalIndex = Math.max(0f, Math.min(LETTERS.length - 1, continuousIndex));
            if (focalIndex < 0f) {
                focalIndex = targetFocalIndex;
            }
            hoverIndex = Math.max(0, Math.min(LETTERS.length - 1,
                    (int) ((y / usableHeight) * LETTERS.length)));
            startAnimationIfNeeded();
            return true;
        }
        return super.onHoverEvent(event);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            isTouching = false;
            isListScrolling = false;
            targetWaveStrength = isHovering ? HOVER_WAVE_STRENGTH : 0f;
            startAnimationIfNeeded();
            return true;
        }

        int usableHeight = getHeight() - getPaddingTop() - getPaddingBottom();
        if (usableHeight <= 0) {
            return false;
        }

        if (action == MotionEvent.ACTION_DOWN) {
            float touchStripLeft = Math.max(0f, getWidth() - getPaddingRight() - touchStripWidthPx);
            if (!isHovering && event.getX() < touchStripLeft) {
                return false;
            }
            ViewParent parent = getParent();
            if (parent != null) {
                parent.requestDisallowInterceptTouchEvent(true);
            }
            isTouching = true;
            isHovering = false;
            hoverIndex = -1;
            isListScrolling = false;
            targetWaveStrength = 1f;
        } else if (!isTouching) {
            return false;
        }

        float y = event.getY() - getPaddingTop();
        float itemHeight = (float) usableHeight / LETTERS.length;
        float continuousIndex = (y / itemHeight) - 0.5f;
        targetFocalIndex = Math.max(0f, Math.min(LETTERS.length - 1, continuousIndex));
        if (focalIndex < 0f) {
            focalIndex = targetFocalIndex;
        }

        int index = Math.max(0, Math.min(LETTERS.length - 1, (int) ((y / usableHeight) * LETTERS.length)));
        if (index != activeIndex) {
            activeIndex = index;
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            if (listener != null) {
                listener.onLetterSelected(LETTERS[index]);
            }
        }

        startAnimationIfNeeded();
        return true;
    }
}
