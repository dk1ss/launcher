package de.david.launcher;

import android.content.Context;
import android.graphics.Rect;
import android.util.AttributeSet;
import android.widget.HorizontalScrollView;

/**
 * Horizontal row that does NOT scroll by itself when the focus changes.
 * MainActivity handles scrolling: the selected app always stays on the left (like Google TV).
 */
public class FocusScrollView extends HorizontalScrollView {

    public FocusScrollView(Context context) { super(context); }
    public FocusScrollView(Context context, AttributeSet attrs) { super(context, attrs); }
    public FocusScrollView(Context context, AttributeSet attrs, int defStyle) { super(context, attrs, defStyle); }

    @Override
    protected int computeScrollDeltaToGetChildRectOnScreen(Rect rect) {
        return 0;
    }
}
