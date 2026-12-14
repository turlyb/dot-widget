package ie.turlyb.dotwidget;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.util.TypedValue;

import java.util.ArrayList;
import java.util.List;

/**
 * Draws the ticker as one long strip and cuts it into page-width slices for the widget's
 * ViewFlipper "conveyor belt". The strip is circular: after the last task comes a separator
 * and then (padded to a whole number of pages) the first task again, so the loop is seamless.
 */
final class Ticker {

    static final class Item {
        final String text;
        final boolean bold;
        final int color;
        Item(String text, boolean bold, int color) { this.text = text; this.bold = bold; this.color = color; }
    }

    private static final int MAX_PAGES = 40;      // keeps the widget's bitmap memory well under the limit
    private static final float TEXT_SP = 22f;
    private static final float GAP_DP = 16f;      // space either side of the • separator
    private static final float END_GAP_DP = 40f;  // minimum extra space before the loop restarts

    /**
     * @param pageW width of one page in px (the visible ticker area)
     * @param pageH height in px
     * @return one bitmap if everything fits (no scrolling), else the pages in order
     */
    static List<Bitmap> pages(Context c, List<Item> items, int pageW, int pageH) {
        float sp = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 1, c.getResources().getDisplayMetrics());
        float dp = c.getResources().getDisplayMetrics().density;

        Typeface medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        Paint regular = paint(medium, TEXT_SP * sp);
        Paint bold = paint(Typeface.create(medium, Typeface.BOLD), TEXT_SP * sp);
        Paint sep = paint(medium, TEXT_SP * sp);
        sep.setColor(c.getColor(R.color.widget_accent));

        float gap = GAP_DP * dp;
        float sepW = gap + sep.measureText("•") + gap;

        // Total width of the content once through.
        float contentW = 0;
        for (int i = 0; i < items.size(); i++) {
            Item it = items.get(i);
            contentW += (it.bold ? bold : regular).measureText(it.text);
            if (i > 0) contentW += sepW;
        }

        Paint.FontMetrics fm = regular.getFontMetrics();
        float baseline = pageH / 2f - (fm.ascent + fm.descent) / 2f;

        List<Bitmap> out = new ArrayList<>();
        if (contentW <= pageW) {
            // Fits: one still page, no movement.
            Bitmap b = Bitmap.createBitmap(pageW, pageH, Bitmap.Config.ARGB_8888);
            draw(new Canvas(b), items, 0, baseline, regular, bold, sep, sepW, gap);
            out.add(b);
            return out;
        }

        // Scrolls: content + separator + a little breathing room, rounded up to whole pages.
        float loopW = contentW + sepW + END_GAP_DP * dp;
        // At least 3 pages, so a page has fully slid out before its turn comes round again.
        int pageCount = Math.max(3, Math.min(MAX_PAGES, (int) Math.ceil(loopW / pageW)));
        int stripW = pageCount * pageW;

        Bitmap strip = Bitmap.createBitmap(stripW, pageH, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(strip);
        draw(canvas, items, 0, baseline, regular, bold, sep, sepW, gap);
        // Separator just after the last task, so the end reads "… last task  •  (gap)  first task …".
        canvas.drawText("•", contentW + gap, baseline, sep);

        for (int p = 0; p < pageCount; p++) {
            out.add(Bitmap.createBitmap(strip, p * pageW, 0, pageW, pageH));
        }
        strip.recycle();
        return out;
    }

    private static void draw(Canvas canvas, List<Item> items, float x, float baseline,
                             Paint regular, Paint bold, Paint sep, float sepW, float gap) {
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) {
                canvas.drawText("•", x + gap, baseline, sep);
                x += sepW;
            }
            Item it = items.get(i);
            Paint p = it.bold ? bold : regular;
            p.setColor(it.color);
            canvas.drawText(it.text, x, baseline, p);
            x += p.measureText(it.text);
        }
    }

    private static Paint paint(Typeface tf, float size) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        p.setTypeface(tf);
        p.setTextSize(size);
        return p;
    }
}
