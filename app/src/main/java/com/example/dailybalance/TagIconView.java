package com.example.dailybalance;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.View;
import java.util.Locale;

/**
 * Offline 3D category artwork rendered from a compact 4x5 WebP atlas.
 * Unknown/custom tags keep their saved emoji, so existing user data remains intact.
 */
public final class TagIconView extends View {
    private static Bitmap atlas;
    private static final int CELL = 80;
    private final Paint imagePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final Paint emojiPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Rect source = new Rect();
    private final RectF destination = new RectF();
    private int assetIndex = -1;
    private String fallback = "🏷️";

    public TagIconView(Context context, String tagName, String fallbackEmoji) {
        super(context);
        if (atlas == null) {
            synchronized (TagIconView.class) {
                if (atlas == null) atlas = BitmapFactory.decodeResource(context.getResources(), R.drawable.tag_icon_atlas);
            }
        }
        setTagIcon(tagName, fallbackEmoji);
        setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    public void setTagIcon(String tagName, String fallbackEmoji) {
        assetIndex = indexForTag(tagName);
        fallback = (fallbackEmoji == null || fallbackEmoji.trim().isEmpty()) ? "🏷️" : fallbackEmoji;
        invalidate();
    }

    public boolean has3dArtwork() { return assetIndex >= 0 && atlas != null; }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (has3dArtwork()) {
            int column = assetIndex % 4;
            int row = assetIndex / 4;
            source.set(column * CELL, row * CELL, (column + 1) * CELL, (row + 1) * CELL);
            float inset = Math.min(getWidth(), getHeight()) * 0.015f;
            destination.set(inset, inset, getWidth() - inset, getHeight() - inset);
            canvas.drawBitmap(atlas, source, destination, imagePaint);
        } else {
            emojiPaint.setTextAlign(Paint.Align.CENTER);
            emojiPaint.setTextSize(Math.min(getWidth(), getHeight()) * 0.64f);
            emojiPaint.setTypeface(android.graphics.Typeface.DEFAULT);
            Paint.FontMetrics fm = emojiPaint.getFontMetrics();
            float baseline = getHeight() / 2f - (fm.ascent + fm.descent) / 2f;
            canvas.drawText(fallback, getWidth() / 2f, baseline, emojiPaint);
        }
    }

    private static int indexForTag(String value) {
        if (value == null) return -1;
        String tag = value.trim().toLowerCase(Locale.ROOT).replace('_', ' ').replace('-', ' ');
        switch (tag) {
            case "money": case "cash": case "savings": case "wallet": case "opening balance": return 0;
            case "income": case "salary": case "daily income": case "earnings": return 1;
            case "food": case "dhaba": case "cheez": case "meal": case "snacks": return 2;
            case "cigarette": case "cigarettes": case "smoking": case "tobacco": return 3;
            case "subscription": case "subscriptions": case "membership": return 4;
            case "home": case "house": case "rent": case "housing": return 5;
            case "bill": case "bills": case "utilities": case "payments": return 6;
            case "fuel": case "petrol": case "gas": case "diesel": return 7;
            case "internet": case "wifi": case "wi fi": case "mobile data": case "data": return 8;
            case "grocery": case "groceries": case "supermarket": return 9;
            case "medicine": case "medicines": case "pharmacy": case "medical": return 10;
            case "hospital": case "clinic": case "doctor": return 11;
            case "luxury": case "premium": case "jewellery": case "jewelry": return 12;
            case "apparel": case "clothes": case "clothing": case "fashion": return 13;
            case "accessory": case "accessories": case "watch": case "watches": return 14;
            case "lifestyle": case "wellness": case "personal": return 15;
            case "misc": case "miscellaneous": case "other": case "others": return 16;
            case "debit": case "debits": case "transfer": case "withdrawal": return 17;
            case "restaurant": case "restaurants": case "dining": case "cafe": case "cafes": return 18;
            case "fleet": case "transport": case "vehicle": case "vehicles": case "commute": return 19;
            default: return -1;
        }
    }
}
