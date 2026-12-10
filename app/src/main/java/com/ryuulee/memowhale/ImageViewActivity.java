package com.ryuulee.memowhale;

import android.app.Activity;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.ryuulee.memowhale.ui.UiTheme;

/**
 * 全屏看图（2026-12-03 指挥官要求：图太小，点一下要能放大）。
 * 点任意处返回；不提供编辑 —— 编辑走「修改」那一轮。
 */
public class ImageViewActivity extends Activity {

    public static final String EXTRA_NAME = "name";

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        String name = getIntent() == null ? null : getIntent().getStringExtra(EXTRA_NAME);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setBackgroundColor(0xFF000000);

        Bitmap bmp = name == null ? null : MemoImageStore.load(this, name, 2048);
        if (bmp != null) {
            ImageView iv = new ImageView(this);
            iv.setImageBitmap(bmp);
            iv.setAdjustViewBounds(true);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            root.addView(iv, new LinearLayout.LayoutParams(-1, -2));
        } else {
            TextView t = new TextView(this);
            t.setText("这张图读不出来了");
            t.setTextColor(0xFFFFFFFF);
            t.setTextSize(16);
            root.addView(t);
        }
        TextView hint = new TextView(this);
        hint.setText("点一下就关掉");
        hint.setTextSize(12);
        hint.setGravity(Gravity.CENTER);
        hint.setTextColor(0xFF9A9AB0);
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(-1, -2);
        hl.setMargins(0, 16, 0, 0);
        root.addView(hint, hl);

        root.setOnClickListener(v -> finish());
        setContentView(root);
        UiTheme.applySystemBars(this, UiTheme.current());
    }
}
