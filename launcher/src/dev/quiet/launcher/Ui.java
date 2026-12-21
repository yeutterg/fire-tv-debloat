package dev.quiet.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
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
    static final android.view.animation.Interpolator EASE = new android.view.animation.DecelerateInterpolator(1.6f);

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
            round(art, dp(c, 11));
            if (android.os.Build.VERSION.SDK_INT >= 28) {
                art.setOutlineSpotShadowColor(0xFF000000);
                art.setOutlineAmbientShadowColor(0xFF000000);
            }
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

            label = text(c, title, 13, 0xFFFFFFFF);
            label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            label.setGravity(Gravity.CENTER_HORIZONTAL);
            label.setSingleLine(true);
            label.setEllipsize(TextUtils.TruncateAt.END);
            label.setAlpha(0f);
            LayoutParams tl = new LayoutParams(w, LayoutParams.WRAP_CONTENT);
            tl.topMargin = dp(c, 13);
            addView(label, tl);

            setOnFocusChangeListener(new OnFocusChangeListener() {
                @Override public void onFocusChange(View v, boolean f) {
                    float s = f ? 1.15f : 1f;
                    art.animate().scaleX(s).scaleY(s).translationZ(f ? dp(getContext(), 22) : 0)
                            .setDuration(160).setInterpolator(EASE).start();
                    label.animate().alpha(f ? 1f : 0f).translationY(f ? dp(getContext(), 4) : 0).setDuration(160).start();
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
        t.setLetterSpacing(0.01f);
        t.setShadowLayer(10f, 0f, 2f, 0x8C000000);
        return t;
    }

    /** Gear (settings), sun (brightness) and 3x3 grid (all apps) glyphs, drawn so no image assets are needed. */
    static final class Glyph extends Drawable {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        static final int GRID = 0, GEAR = 1, SUN = 2;
        private final int kind;

        Glyph(boolean gear) { this(gear ? GEAR : GRID); }

        Glyph(int kind) {
            this.kind = kind;
            p.setColor(0xFFFFFFFF);
        }

        @Override public void draw(Canvas c) {
            RectF b = new RectF(getBounds());
            float cx = b.centerX(), cy = b.centerY(), r = Math.min(b.width(), b.height()) / 2f;
            if (kind == SUN) {
                p.setStyle(Paint.Style.FILL);
                c.drawCircle(cx, cy, r * 0.40f, p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(r * 0.15f);
                p.setStrokeCap(Paint.Cap.ROUND);
                for (int i = 0; i < 8; i++) {
                    double a = Math.PI / 4 * i;
                    float dx = (float) Math.cos(a), dy = (float) Math.sin(a);
                    c.drawLine(cx + dx * r * 0.64f, cy + dy * r * 0.64f, cx + dx * r * 0.90f, cy + dy * r * 0.90f, p);
                }
            } else if (kind == GEAR) {
                // A filled cog: eight flat-topped teeth around a ring, with a round hole.
                int teeth = 8;
                float ro = r * 0.98f, ri = r * 0.70f;
                double step = 2 * Math.PI / teeth, outer = step * 0.17, inner = step * 0.27;
                Path g = new Path();
                RectF ring = new RectF(cx - ri, cy - ri, cx + ri, cy + ri);
                for (int i = 0; i < teeth; i++) {
                    double a = step * i;
                    float x0 = cx + (float) Math.cos(a - inner) * ri, y0 = cy + (float) Math.sin(a - inner) * ri;
                    if (i == 0) g.moveTo(x0, y0); else g.lineTo(x0, y0);
                    g.lineTo(cx + (float) Math.cos(a - outer) * ro, cy + (float) Math.sin(a - outer) * ro);
                    g.lineTo(cx + (float) Math.cos(a + outer) * ro, cy + (float) Math.sin(a + outer) * ro);
                    g.lineTo(cx + (float) Math.cos(a + inner) * ri, cy + (float) Math.sin(a + inner) * ri);
                    g.arcTo(ring, (float) Math.toDegrees(a + inner), (float) Math.toDegrees(step - 2 * inner));
                }
                g.close();
                Path hole = new Path();
                hole.addCircle(cx, cy, r * 0.30f, Path.Direction.CW);
                g.op(hole, Path.Op.DIFFERENCE);
                p.setStyle(Paint.Style.FILL);
                c.drawPath(g, p);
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
