package ru.b4lmor.customnpcs.npcsync.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import ru.b4lmor.customnpcs.npcsync.data.CloneSummary;

import java.util.List;

/**
 * Demo screen: list of clones on the left, 3D model + HP + drops on the right.
 * Replace with your own GUI, the data comes from ClientCloneCache.
 */
public class CloneBrowserScreen extends Screen {
    private static final int W = 380, H = 230, LIST_W = 130, ROW_H = 24, ICON = 18;

    private final int tab;
    private int selected = -1;
    private int scroll = 0;
    private boolean requested = false;

    public CloneBrowserScreen(int tab) {
        super(Component.literal("Clones (tab " + tab + ")"));
        this.tab = tab;
    }

    @Override
    protected void init() {
        if (!requested) {
            requested = true;
            // Checksum pre-check: the server only sends data if this tab actually changed.
            ClientCloneCache.requestSync(tab);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private int left() { return (width - W) / 2; }
    private int top() { return (height - H) / 2; }
    private int visibleRows() { return (H - 24) / ROW_H; }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        super.render(g, mx, my, pt);
        int l = left(), t = top();
        g.fill(l, t, l + W, t + H, 0xD0101010);
        g.fill(l + LIST_W, t, l + LIST_W + 1, t + H, 0xFF555555);
        g.drawString(font, title, l + 6, t + 6, 0xFFFFFF);

        List<CloneSummary> list = ClientCloneCache.list(tab);
        if (list == null) {
            g.drawString(font, "Loading...", l + 6, t + 24, 0xAAAAAA);
            return;
        }
        if (list.isEmpty()) {
            g.drawString(font, "Nothing here (or tab not allowed)", l + 6, t + 24, 0xAAAAAA);
            return;
        }
        scroll = Math.max(0, Math.min(scroll, Math.max(0, list.size() - visibleRows())));

        // list
        for (int i = 0; i < visibleRows(); i++) {
            int idx = scroll + i;
            if (idx >= list.size()) break;
            int y = t + 20 + i * ROW_H;
            boolean hover = mx >= l && mx < l + LIST_W && my >= y && my < y + ROW_H;
            if (idx == selected) g.fill(l + 2, y, l + LIST_W - 2, y + ROW_H, 0x80447744);
            else if (hover) g.fill(l + 2, y, l + LIST_W - 2, y + ROW_H, 0x40FFFFFF);

            CloneSummary clone = list.get(idx);
            LivingEntity icon = ClientCloneCache.entity(tab, clone.id());
            if (icon != null) {
                int iconScale = Math.max(8, (int) (18f / Math.max(icon.getBbHeight(), 0.5f)));
                InventoryScreen.renderEntityInInventoryFollowsMouse(
                        g, l + 2, y, l + 22, y + ROW_H, iconScale, 0.0625F, mx, my, icon);
            }
            g.drawString(font, font.plainSubstrByWidth(clone.name(), LIST_W - 30), l + 24, y + 8, 0xFFFFFF);
        }

        if (selected < 0 || selected >= list.size()) {
            g.drawString(font, "Select a clone", l + LIST_W + 10, t + 24, 0xAAAAAA);
            return;
        }
        drawDetails(g, list.get(selected), mx, my);
    }

    private void drawDetails(GuiGraphics g, CloneSummary c, int mx, int my) {
        int x = left() + LIST_W + 8, y = top() + 6;
        int right = left() + W - 8;

        g.drawString(font, c.name(), x, y, 0xFFD700);
        if (!c.title().isEmpty()) g.drawString(font, c.title(), x, y + 10, 0xAAAAAA);

        // 3D model
        int boxTop = y + 22, boxBottom = boxTop + 90;
        LivingEntity entity = ClientCloneCache.entity(tab, c.id());
        if (entity == null) {
            g.drawString(font, "Loading model...", x, boxTop + 40, 0xAAAAAA);
        } else {
            int scale = (int) (80f / Math.max(entity.getBbHeight(), 0.5f));
            InventoryScreen.renderEntityInInventoryFollowsMouse(
                    g, x, boxTop, right - 90, boxBottom, scale, 0.0625F, mx, my, entity);
        }

        // stats on the right of the model
        int sx = right - 85;
        g.drawString(font, "HP: " + c.maxHealth(), sx, boxTop + 10, 0xFF5555);
        if (c.maxExp() > 0) g.drawString(font, "XP: " + c.minExp() + "-" + c.maxExp(), sx, boxTop + 22, 0x55FF55);
        if (c.factionId() != 0) g.drawString(font, "Faction: " + c.factionId(), sx, boxTop + 34, 0x55FFFF);

        // drops
        int dy = boxBottom + 6;
        g.drawString(font, "Drops:", x, dy, 0xFFFFFF);
        dy += 12;
        ItemStack hoveredStack = ItemStack.EMPTY;
        int colW = (right - x) / 2;
        int maxShown = 10;
        for (int i = 0; i < c.drops().size() && i < maxShown; i++) {
            CloneSummary.Drop d = c.drops().get(i);
            int ix = x + (i % 2) * colW;
            int iy = dy + (i / 2) * ICON;
            g.renderItem(d.stack(), ix, iy);
            g.renderItemDecorations(font, d.stack(), ix, iy);
            g.drawString(font, formatChance(d.chance()), ix + 20, iy + 5, 0xCCCCCC);
            if (mx >= ix && mx < ix + 16 && my >= iy && my < iy + 16) hoveredStack = d.stack();
        }
        if (c.drops().size() > maxShown) {
            g.drawString(font, "+" + (c.drops().size() - maxShown) + " more", x, dy + 5 * ICON, 0x888888);
        }
        if (!hoveredStack.isEmpty()) g.renderTooltip(font, hoveredStack, mx, my);
    }

    private static String formatChance(float ch) {
        return ch == (int) ch ? (int) ch + "%" : String.format("%.1f%%", ch);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        List<CloneSummary> list = ClientCloneCache.list(tab);
        if (list != null && button == 0 && mx >= left() && mx < left() + LIST_W) {
            int row = (int) ((my - (top() + 20)) / ROW_H);
            int idx = scroll + row;
            if (row >= 0 && row < visibleRows() && idx < list.size()) {
                selected = idx;
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        scroll -= (int) Math.signum(sy);
        return true;
    }
}
