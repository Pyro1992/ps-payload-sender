package de.pyro.payloadsender;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Building blocks of the card style. */
final class Ui {
    static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT, MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private final Context ctx;
    final int card, line, accent, accentLight, text, dim;

    Ui(Context ctx) {
        this.ctx = ctx;
        card = ctx.getColor(R.color.card);
        line = ctx.getColor(R.color.line);
        accent = ctx.getColor(R.color.accent);
        accentLight = ctx.getColor(R.color.accent_light);
        text = ctx.getColor(R.color.text);
        dim = ctx.getColor(R.color.text_dim);
    }

    int dp(float v) { return Math.round(v * ctx.getResources().getDisplayMetrics().density); }

    GradientDrawable shape(int fill, int stroke, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(radius));
        if (stroke != 0) g.setStroke(dp(1), stroke);
        return g;
    }

    Drawable touchable(int fill, int stroke, float radius) {
        return new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), shape(fill, stroke, radius), shape(-1, 0, radius));
    }

    TextView label(CharSequence s, float size, int color) {
        TextView t = new TextView(ctx);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        return t;
    }

    TextView heading(int s, float size) {
        TextView t = label(ctx.getString(s), size, text);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return t;
    }

    TextView section(int s) {
        TextView t = label(ctx.getString(s), 14, accentLight);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setPadding(dp(8), dp(20), dp(8), dp(8));
        return t;
    }

    ImageView icon(int res, int color) {
        ImageView i = new ImageView(ctx);
        i.setImageResource(res);
        i.setImageTintList(ColorStateList.valueOf(color));
        i.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        return i;
    }

    ImageView roundButton(int res, int description) {
        ImageView i = icon(res, text);
        i.setBackground(touchable(card, line, 24));
        i.setPadding(dp(12), dp(12), dp(12), dp(12));
        i.setContentDescription(ctx.getString(description));
        return i;
    }

    /** A rounded card with icon, title, second line and arrow. */
    LinearLayout item(int iconRes, TextView title, TextView sub, View.OnClickListener l) {
        LinearLayout row = new LinearLayout(ctx);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(76));
        row.setPadding(dp(16), dp(12), dp(12), dp(12));
        row.setBackground(touchable(card, line, 26));
        ImageView i = icon(iconRes, accentLight);
        i.setBackground(shape(0x333D7EFF, 0, 22));
        i.setPadding(dp(10), dp(10), dp(10), dp(10));
        row.addView(i, new LinearLayout.LayoutParams(dp(44), dp(44)));
        LinearLayout texts = new LinearLayout(ctx);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(dp(14), 0, dp(8), 0);
        texts.addView(title);
        sub.setMaxLines(2);
        sub.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(sub);
        row.addView(texts, new LinearLayout.LayoutParams(0, WRAP, 1f));
        row.addView(icon(R.drawable.ic_chevron, dim), new LinearLayout.LayoutParams(dp(24), dp(24)));
        row.setOnClickListener(l);
        return row;
    }

    LinearLayout.LayoutParams below(int margin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, WRAP);
        lp.topMargin = dp(margin);
        return lp;
    }
}
