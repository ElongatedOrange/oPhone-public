package com.elongatedorange.ophone.core.games.dash;

import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.Theme;

public final class DashHud {
    public record Area(float x, float y, float w, float h) {
        public boolean contains(float px, float py) { return px >= x && px < x + w && py >= y && py < y + h; }
    }

    public static final Area SADDLE = new Area(296, 690, 52, 52);
    public static final Area TOTEM_BUTTON = new Area(100, 420, 160, 48);

    static final int TOTEM_GOLD = 0xFFF2C744;
    private static final int DIAMOND = 0xFF4AEDD9, DIAMOND_DARK = 0xFF1E9C8C;
    private static final int BUTTON_BG = 0xCC1C1C1E, BAR_TRACK = 0x59FFFFFF, CARD_BG = 0xF21C1C1E, INK = 0xFF1C1C1E;
    private static final int SHADOW = 0x8C000000, SHADOW_SOFT = 0x4D000000;
    static final int SADDLE_LEATHER = 0xFF8B5A2B, SADDLE_DARK = 0xFF5C3A1C, SADDLE_IRON = 0xFFB8B8B8;

    private static final float LEFT = 20, DIAMONDS_Y = 112;
    static final float GEM = 14;
    private static final float POWER_TOP = 54, POWER_ROW = 36, ICON = 28, BAR_W = 64, BAR_H = 6;
    private static final float ICON_X = Theme.SCREEN_W - LEFT - ICON, BAR_X = ICON_X - 8 - BAR_W;
    private static final float CARD_X = 40, CARD_W = 280, CARD_BOTTOM = 500, CARD_R = 24;
    private static final float OFFER_BAR_X = 60, OFFER_BAR_W = 240, OFFER_BAR_Y = 480;

    static final Area NAME = new Area(60, 14, 240, 30);
    static final Area SCORE_BLOCK = new Area(LEFT, 54, 200, 78);
    static final Area POWER_BLOCK = new Area(BAR_X, POWER_TOP, Theme.SCREEN_W - LEFT - BAR_X, POWER_ROW * 3 + ICON);
    static final Area OFFER_CARD = new Area(CARD_X, 296, CARD_W, CARD_BOTTOM - 296);
    static final float NAME_TICKS = 60, NAME_FADE = 20;
    private static final float NAME_SIZE = 22;

    private DashHud() {}

    static String biomeName(Biome biome) {
        return switch (biome) {
            case PLAINS -> "Plains";
            case VILLAGE -> "Village";
            case DESERT -> "Desert";
            case SNOWY_TAIGA -> "Snowy Taiga";
            case JUNGLE -> "Jungle";
            case BADLANDS -> "Badlands";
            case NETHER -> "The Nether";
        };
    }

    static float nameAlpha(float age) {
        return Math.max(0f, Math.min(1f, (NAME_TICKS - age) / NAME_FADE));
    }

    static boolean saddleShown(DashGame game) {
        return game.saddlesLeft() > 0 && !game.riding() && game.powerTicks(PowerUp.ELYTRA) == 0
                && !game.offering() && !game.over();
    }

    static float share(DashGame game, PowerUp p) {
        int ticks = game.powerTicks(p);
        return ticks <= 0 ? 0f : Math.min(1f, (float) ticks / game.loadout().duration(p));
    }

    static float offerShare(DashGame game) {
        return Math.min(1f, (float) game.offerTicks() / DashGame.OFFER_TICKS);
    }

    static void draw(Canvas c, DashGame game, boolean playing) {
        draw(c, game, playing, null, NAME_TICKS);
    }

    static void draw(Canvas c, DashGame game, boolean playing, Biome named, float age) {
        draw(c, game, playing, named, age, true);
    }

    static void draw(Canvas c, DashGame game, boolean playing, Biome named, float age, boolean free) {
        float alpha = named == null ? 0f : nameAlpha(age);
        if (alpha > 0f) {
            int argb = (Math.round(alpha * 255f) << 24) | (Theme.TEXT & 0xFFFFFF);
            c.text(biomeName(named), Theme.SCREEN_W / 2f, NAME.y() + (NAME.h() - NAME_SIZE) / 2, NAME_SIZE, FontWeight.SEMIBOLD,
                    argb, Align.CENTER);
        }
        shadowed(c, "Score", LEFT, 54, 14, FontWeight.REGULAR, Theme.TEXT_DIM);
        shadowed(c, Integer.toString(game.score()), LEFT, 72, 34, FontWeight.SEMIBOLD, Theme.TEXT);
        drawGem(c, LEFT, DIAMONDS_Y + 3);
        shadowed(c, Integer.toString(game.diamonds()), LEFT + GEM + 8, DIAMONDS_Y, 18, FontWeight.SEMIBOLD, Theme.TEXT);
        float y = POWER_TOP;
        for (PowerUp p : PowerUp.values()) {
            if (game.powerTicks(p) <= 0) continue;
            drawPower(c, p, share(game, p), y);
            y += POWER_ROW;
        }
        if (playing && free && saddleShown(game)) drawSaddle(c, game.saddlesLeft());
        if (game.offering() && free) drawOffer(c, game);
    }

    private static void shadowed(Canvas c, String s, float x, float y, float size, FontWeight weight, int argb) {
        c.text(s, x + 1, y + 2, size, weight, SHADOW_SOFT, Align.LEFT);
        c.text(s, x, y + 1, size, weight, SHADOW, Align.LEFT);
        c.text(s, x, y, size, weight, argb, Align.LEFT);
    }

    static void drawGem(Canvas c, float x, float y) {
        c.fillRoundRect(x, y, GEM, GEM, 3, DIAMOND);
        c.fillRect(x + GEM / 2, y + GEM / 2, GEM / 2 - 2, GEM / 2 - 2, DIAMOND_DARK);
    }

    private static void drawPower(Canvas c, PowerUp p, float share, float y) {
        c.fillRoundRect(ICON_X, y, ICON, ICON, 7, colour(p));
        c.text(letter(p), ICON_X + ICON / 2, y + (ICON - 16) / 2, 16, FontWeight.SEMIBOLD, INK, Align.CENTER);
        float barY = y + (ICON - BAR_H) / 2;
        c.fillRoundRect(BAR_X, barY, BAR_W, BAR_H, BAR_H / 2, BAR_TRACK);
        if (share > 0) c.fillRoundRect(BAR_X + BAR_W * (1 - share), barY, BAR_W * share, BAR_H, BAR_H / 2, colour(p));
    }

    static int colour(PowerUp p) {
        return switch (p) {
            case ELYTRA -> 0xFFB7A6D9;
            case LEAPING -> 0xFF7CE08A;
            case ALLAY -> 0xFF6FD3F7;
            case FORTUNE -> 0xFFC58CF0;
        };
    }

    static String letter(PowerUp p) {
        return switch (p) {
            case ELYTRA -> "E";
            case LEAPING -> "L";
            case ALLAY -> "A";
            case FORTUNE -> "F";
        };
    }

    private static void drawSaddle(Canvas c, int left) {
        Area a = SADDLE;
        c.fillRoundRect(a.x(), a.y(), a.w(), a.h(), 14, BUTTON_BG);
        c.fillRoundRect(a.x() + 10, a.y() + 16, a.w() - 20, 16, 7, SADDLE_LEATHER);
        c.fillRect(a.x() + 17, a.y() + 16, a.w() - 34, 5, SADDLE_DARK);
        c.fillRect(a.x() + a.w() / 2 - 2, a.y() + 32, 4, 6, SADDLE_DARK);
        c.fillRoundRect(a.x() + a.w() / 2 - 5, a.y() + 37, 10, 6, 2, SADDLE_IRON);
        float badge = 20;
        c.fillRoundRect(a.x() + a.w() - badge + 4, a.y() - 6, badge, badge, badge / 2, Theme.ACCENT);
        c.text(Integer.toString(left), a.x() + a.w() + 4 - badge / 2, a.y() - 3, 13, FontWeight.SEMIBOLD, Theme.TEXT, Align.CENTER);
    }

    private static void drawOffer(Canvas c, DashGame game) {
        boolean caught = game.offerCause() == DashGame.End.CAUGHT;
        float top = caught ? 296 : 322, mid = Theme.SCREEN_W / 2f;
        c.fillRoundRect(CARD_X, top, CARD_W, CARD_BOTTOM - top, CARD_R, CARD_BG);
        if (caught) c.text("Caught!", mid, 314, 18, FontWeight.SEMIBOLD, Theme.DANGER, Align.CENTER);
        c.text("Use a totem?", mid, 340, 24, FontWeight.SEMIBOLD, Theme.TEXT, Align.CENTER);
        int price = game.totemPrice(), have = game.totemsLeft();
        c.text("Costs " + price + " of your " + have + (have == 1 ? " totem" : " totems"), mid, 378, 15,
                FontWeight.REGULAR, Theme.TEXT_DIM, Align.CENTER);
        Area b = TOTEM_BUTTON;
        c.fillRoundRect(b.x(), b.y(), b.w(), b.h(), 12, TOTEM_GOLD);
        c.text("Use totem", b.x() + b.w() / 2, b.y() + (b.h() - 17) / 2, 17, FontWeight.SEMIBOLD, INK, Align.CENTER);
        c.fillRoundRect(OFFER_BAR_X, OFFER_BAR_Y, OFFER_BAR_W, BAR_H, BAR_H / 2, BAR_TRACK);
        float share = offerShare(game);
        if (share > 0) c.fillRoundRect(OFFER_BAR_X, OFFER_BAR_Y, OFFER_BAR_W * share, BAR_H, BAR_H / 2, TOTEM_GOLD);
    }
}
