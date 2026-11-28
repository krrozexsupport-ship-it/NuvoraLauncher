package com.nuvora.launcher.Utile;

import android.content.Context;
import android.graphics.Canvas;
import android.text.TextPaint;
import android.util.AttributeSet;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatTextView;

/**
 * TextView that renders text rotated -90 degrees (reading bottom-to-top)
 * with measured bounds swapped to match the vertical orientation.
 */
public class VerticalTextView extends AppCompatTextView {

    public VerticalTextView(@NonNull Context context) {
        super(context);
    }

    public VerticalTextView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    public VerticalTextView(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(heightMeasureSpec, widthMeasureSpec);
        setMeasuredDimension(getMeasuredHeight(), getMeasuredWidth());
    }

    @Override
    protected void onDraw(Canvas canvas) {
        TextPaint textPaint = getPaint();
        textPaint.setColor(getCurrentTextColor());
        textPaint.drawableState = getDrawableState();

        canvas.save();
        canvas.translate(0, getHeight());
        canvas.rotate(-90f);
        canvas.translate(getCompoundPaddingLeft(), getExtendedPaddingTop());
        if (getLayout() != null) {
            getLayout().draw(canvas);
        }
        canvas.restore();
    }
}
