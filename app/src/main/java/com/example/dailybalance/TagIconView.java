package com.example.dailybalance;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import java.util.Locale;

/** Lightweight native 2D emoji rendering for tag icons. */
public final class TagIconView extends View {
    private final Paint emojiPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private String fallback = "🏷️";

    private static final String[] CATEGORY_EMOJIS = {
        "💰", "💵", "🍔", "🚬", "🎬",
        "🏠", "🧾", "⛽", "🌐", "🛒",
        "💊", "🏥", "💎", "👕", "⌚",
        "🌿", "📦", "💸", "🍽️", "🚗"
    };

    public TagIconView(Context context, String tagName, String fallbackEmoji) {
        super(context);
        setTagIcon(tagName, fallbackEmoji);
        setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    public void setTagIcon(String tagName, String fallbackEmoji) {
        String savedEmoji = displayEmoji(fallbackEmoji);
        fallback = (savedEmoji == null || savedEmoji.trim().isEmpty())
                ? emojiForTag(tagName) : savedEmoji;
        invalidate();
    }

    /** Converts values saved by the former 3D picker without changing stored user data. */
    public static String displayEmoji(String value) {
        if (value == null || value.trim().isEmpty()) return "🏷️";
        if (value.startsWith("3d:")) {
            try {
                int index = Integer.parseInt(value.substring(3));
                if (index >= 0 && index < CATEGORY_EMOJIS.length) return CATEGORY_EMOJIS[index];
            } catch (NumberFormatException ignored) { }
            return "🏷️";
        }
        return value;
    }

    private static String emojiForTag(String value) {
        if (value == null) return "🏷️";
        String tag = value.trim().toLowerCase(Locale.ROOT).replace('_', ' ').replace('-', ' ');
        switch (tag) {
            case "money": case "cash": case "savings": case "wallet": case "opening balance": return CATEGORY_EMOJIS[0];
            case "income": case "salary": case "daily income": case "earnings": return CATEGORY_EMOJIS[1];
            case "food": case "dhaba": case "cheez": case "meal": case "snacks": return CATEGORY_EMOJIS[2];
            case "cigarette": case "cigarettes": case "smoking": case "tobacco": return CATEGORY_EMOJIS[3];
            case "subscription": case "subscriptions": case "membership": return CATEGORY_EMOJIS[4];
            case "home": case "house": case "rent": case "housing": return CATEGORY_EMOJIS[5];
            case "bill": case "bills": case "utilities": case "payments": return CATEGORY_EMOJIS[6];
            case "fuel": case "petrol": case "gas": case "diesel": return CATEGORY_EMOJIS[7];
            case "internet": case "wifi": case "wi fi": case "mobile data": case "data": return CATEGORY_EMOJIS[8];
            case "grocery": case "groceries": case "supermarket": return CATEGORY_EMOJIS[9];
            case "medicine": case "medicines": case "pharmacy": case "medical": return CATEGORY_EMOJIS[10];
            case "hospital": case "clinic": case "doctor": return CATEGORY_EMOJIS[11];
            case "luxury": case "premium": case "jewellery": case "jewelry": return CATEGORY_EMOJIS[12];
            case "apparel": case "clothes": case "clothing": case "fashion": return CATEGORY_EMOJIS[13];
            case "accessory": case "accessories": case "watch": case "watches": return CATEGORY_EMOJIS[14];
            case "lifestyle": case "wellness": case "personal": return CATEGORY_EMOJIS[15];
            case "misc": case "miscellaneous": case "other": case "others": return CATEGORY_EMOJIS[16];
            case "debit": case "debits": case "transfer": case "withdrawal": return CATEGORY_EMOJIS[17];
            case "restaurant": case "restaurants": case "dining": case "cafe": case "cafes": return CATEGORY_EMOJIS[18];
            case "fleet": case "transport": case "vehicle": case "vehicles": case "commute": return CATEGORY_EMOJIS[19];
            default: return "🏷️";
        }
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        emojiPaint.setTextAlign(Paint.Align.CENTER);
        emojiPaint.setTextSize(Math.min(getWidth(), getHeight()) * 0.64f);
        emojiPaint.setTypeface(android.graphics.Typeface.DEFAULT);
        Paint.FontMetrics fm = emojiPaint.getFontMetrics();
        float baseline = getHeight() / 2f - (fm.ascent + fm.descent) / 2f;
        canvas.drawText(fallback, getWidth() / 2f, baseline, emojiPaint);
    }
}
