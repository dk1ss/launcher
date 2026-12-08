package de.david.launcher;

import android.content.Context;
import android.graphics.Rect;
import android.util.AttributeSet;
import android.widget.ScrollView;

/**
 * Vertical scroll area that does NOT scroll by itself when the focus changes.
 * MainActivity handles scrolling (first row = at the very top, like Apple TV).
 */
public class GridScrollView extends ScrollView {

    public GridScrollView(Context context) { super(context); }
    public GridScrollView(Context context, AttributeSet attrs) { super(context, attrs); }
    public GridScrollView(Context context, AttributeSet attrs, int defStyle) { super(context, attrs, defStyle); }

    @Override
    protected int computeScrollDeltaToGetChildRectOnScreen(Rect rect) {
        return 0;
    }
}
