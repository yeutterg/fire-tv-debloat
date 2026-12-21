package dev.quiet.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Small view helpers shared by the three screens. */
final class Ui {
    static final String PREFS = "quiet";

    static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    static void round(View v, final float radius) {
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline o) {
                o.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
            }
        });
        v.setClipToOutline(true);
    }

    /** A focusable tile: rounded art, optional progress bar, and a title that shows while focused. */
    static final class Card extends LinearLayout {
        final ImageView image;
        final TextView label;
        final FrameLayout art;

        Card(Context c, int w, int h, String title, int progress) {
            super(c);
            setOrientation(VERTICAL);
            setFocusable(true);
            setClipChildren(false);
            setClipToPadding(false);
            int gap = dp(c, 9);
            LayoutParams lp = new LayoutParams(w, LayoutParams.WRAP_CONTENT);
            lp.setMargins(gap, 0, gap, 0);
            setLayoutParams(lp);

            art = new FrameLayout(c);
            art.setBackgroundColor(0xFF1C1C22);
            round(art, dp(c, 8));
            image = new ImageView(c);
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            art.addView(image, new FrameLayout.LayoutParams(-1, -1));
            if (progress >= 0) {
                View track = new View(c);
                track.setBackgroundColor(0x66000000);
                art.addView(track, new FrameLayout.LayoutParams(-1, dp(c, 3), Gravity.BOTTOM));
                View fill = new View(c);
                fill.setBackgroundColor(0xFFFFFFFF);
                art.addView(fill, new FrameLayout.LayoutParams(Math.max(dp(c, 3), w * progress / 100), dp(c, 3), Gravity.BOTTOM));
            }
            addView(art, new LayoutParams(w, h));

            label = text(c, title, 12, 0xFFFFFFFF);
            label.setGravity(Gravity.CENTER_HORIZONTAL);
            label.setSingleLine(true);
            label.setEllipsize(TextUtils.TruncateAt.END);
            label.setAlpha(0f);
            LayoutParams tl = new LayoutParams(w, LayoutParams.WRAP_CONTENT);
            tl.topMargin = dp(c, 10);
            addView(label, tl);

            setOnFocusChangeListener(new OnFocusChangeListener() {
                @Override public void onFocusChange(View v, boolean f) {
                    float s = f ? 1.12f : 1f;
                    art.animate().scaleX(s).scaleY(s).translationZ(f ? dp(getContext(), 12) : 0).setDuration(120).start();
                    label.animate().alpha(f ? 1f : 0f).setDuration(120).start();
                }
            });
        }
    }

    static TextView text(Context c, String s, float sp, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        t.setShadowLayer(6f, 0f, 1f, 0x99000000);
        return t;
    }

    /** Gear (settings) and 3x3 grid (all apps) glyphs, drawn so no image assets are needed. */
    static final class Glyph extends Drawable {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final boolean gear;

        Glyph(boolean gear) {
            this.gear = gear;
            p.setColor(0xFFFFFFFF);
        }

        @Override public void draw(Canvas c) {
            RectF b = new RectF(getBounds());
            float cx = b.centerX(), cy = b.centerY(), r = Math.min(b.width(), b.height()) / 2f;
            if (gear) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeCap(Paint.Cap.BUTT);
                p.setStrokeWidth(r * 0.34f);
                for (int i = 0; i < 8; i++) {
                    double a = Math.PI * i / 4;
                    c.drawLine(cx + (float) Math.cos(a) * r * 0.6f, cy + (float) Math.sin(a) * r * 0.6f,
                            cx + (float) Math.cos(a) * r * 0.95f, cy + (float) Math.sin(a) * r * 0.95f, p);
                }
                p.setStrokeWidth(r * 0.36f);
                c.drawCircle(cx, cy, r * 0.52f, p);
            } else {
                p.setStyle(Paint.Style.FILL);
                float cell = r * 0.36f, step = r * 0.56f;
                for (int i = -1; i <= 1; i++)
                    for (int j = -1; j <= 1; j++)
                        c.drawRoundRect(cx + i * step - cell / 2, cy + j * step - cell / 2,
                                cx + i * step + cell / 2, cy + j * step + cell / 2, cell / 4, cell / 4, p);
            }
        }

        @Override public void setAlpha(int a) { p.setAlpha(a); }
        @Override public void setColorFilter(ColorFilter f) { p.setColorFilter(f); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    private Ui() {}
}
