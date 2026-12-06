package com.yourname.cbcautotarget.client;

import com.yourname.cbcautotarget.blockentity.MachineSoulBlockEntity.Tab;
import com.yourname.cbcautotarget.network.GoHomeMachineSoulPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.util.Mth;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.neoforged.neoforge.network.PacketDistributor;

public abstract class BaseMachineSoulScreen<M extends AbstractContainerMenu>
        extends AbstractContainerScreen<M> {

    protected static final int GUI_W       = 300;
    protected static final int PAD         = 6;
    protected static final int SLOT_SIZE   = 18;

    protected static final int HEADER_H    = 16;
    protected static final int BTN_Y       = 2;
    protected static final int BTN_H       = 12;

    protected static final int BACK_W      = 12;
    protected static final int BACK_X      = PAD;

    protected static final int SAVE_W      = 38;
    protected static final int SAVE_H      = BTN_H;
    protected static final int SAVE_X      = GUI_W - PAD - SAVE_W;
    protected static final int SAVE_Y_REL  = BTN_Y;
    protected static final int SAVE_BOTTOM = HEADER_H;

    protected static final int CONTENT_TOP = HEADER_H + 1;

    protected static final int COL_BG            = 0x00121519;
    protected static final int COL_BORDER        = 0x0033424A;
    protected static final int COL_HEADER_BG     = 0x00161D22;
    protected static final int COL_HEADER_SEP    = 0x0049616B;
    protected static final int COL_CONTENT_BG    = 0x001B2429;
    protected static final int COL_ROW_EVEN      = 0xFF202B31;
    protected static final int COL_ROW_ODD       = 0xFF182126;
    protected static final int COL_TEXT          = 0xFFB8C9CE;
    protected static final int COL_TEXT_DIM      = 0xFF71838A;
    protected static final int COL_TITLE         = 0xFFE7F1F4;
    protected static final int COL_ACCENT        = 0xFF56C7D9;
    protected static final int COL_ACCENT2       = 0xFF8DE8F2;
    protected static final int COL_SLOT_BG       = 0xFF12191D;
    protected static final int COL_SLOT_FR       = 0xFF49616B;
    protected static final int COL_INV_LABEL     = 0xFF4A7A4A;
    protected static final int COL_SAVE_BG       = 0xFF263A42;
    protected static final int COL_SAVE_BORDER   = 0xFF57C9D9;
    protected static final int COL_SAVE_TEXT     = 0xFFD7F7FA;
    protected static final int COL_SAVE_HOVER_BG = 0xFF315660;
    protected static final int COL_BACK_BG       = 0xFF161D22;
    protected static final int COL_BACK_BORDER   = 0xFF49616B;
    protected static final int COL_BACK_HOVER_BG = 0xFF263B43;
    protected static final int COL_LINK_OK       = 0xFF6CEB9A;
    protected static final int COL_LINK_MISS     = 0xFF33424A;
    protected static final int COL_RADIUS_BAR    = 0xFF0A2A0A;
    protected static final int COL_RADIUS_FILL   = 0xFF33AA33;
    protected static final int COL_GHOST_OVERLAY = 0x4433FF66;
    protected static final int COL_GHOST_HOVER   = 0x6055FF88;

    protected final Tab activeTab;
    protected final BlockPos blockPos;
    protected final int guiH;
    private float guardianYaw = 0f;
    private float guardianPitch = 0f;
    private float guardianStartYaw = 0f;
    private int guardianStartTicks = 0;
    private boolean guardianStarted = false;

    protected BaseMachineSoulScreen(M menu, Inventory inv, Component title,
                                    Tab activeTab, BlockPos blockPos, int guiH) {
        super(menu, inv, title);
        this.activeTab  = activeTab;
        this.blockPos   = blockPos;
        this.guiH       = guiH;
        imageWidth      = GUI_W;
        imageHeight     = guiH;
        inventoryLabelY = guiH + 500;
        titleLabelY     = guiH + 500;
    }

    public BlockPos getBlockPos() { return blockPos; }

    protected abstract int getInvYBase();
    protected int getInvX() { return 8; }
    protected abstract void renderContent(GuiGraphics g, int lx, int ty, int mx, int my);
    protected abstract boolean onSaveClicked();

    protected boolean isInventoryHidden() { return false; }

    protected String getTabTitle() {
        return switch (activeTab) {
            case VISION   -> "👁  Vision";
            case MOVEMENT -> "⬡  Move";
            case ACTION   -> "⚔  Action";
            case TARGET   -> "🎯  Target";
            case NPC      -> "🧍  NPC";
        };
    }

    @Override
    protected void renderBg(GuiGraphics g, float pt, int mx, int my) {
        int lx = leftPos, ty = topPos;

        drawBackButton(g, lx, ty, mx, my);
        drawSaveButton(g, lx, ty, mx, my);

        String tabTitle = getTabTitle();
        int titleX = lx + (GUI_W - font.width(tabTitle)) / 2;
        int titleY = ty + 4;
        g.drawString(font, tabTitle, titleX, titleY, COL_TITLE, false);

        if (showGuardian()) drawGuardian(g, lx, ty, mx, my);

        renderContent(g, lx, ty, mx, my);

        if (!isInventoryHidden()) {
            renderInventoryBg(g, lx, ty);
        }
    }

    private void renderInventoryBg(GuiGraphics g, int lx, int ty) {
        int invX = lx + getInvX();
        int invY = ty + getInvYBase();
        g.drawString(font, Component.translatable("container.inventory"),
                invX, invY - font.lineHeight - 2, COL_INV_LABEL, false);
        for (int row = 0; row < 3; row++)
            for (int col = 0; col < 9; col++)
                drawSlotBg(g, invX + col * 18, invY + row * 18);
        for (int col = 0; col < 9; col++)
            drawSlotBg(g, invX + col * 18, invY + 58);
    }

    protected void drawBackButton(GuiGraphics g, int lx, int ty, int mx, int my) {
        boolean hov = isBackHovered(mx, my);
        int bx = lx + 8;
        int by = ty + 2;

        g.fill(bx, by, bx + BACK_W, by + BTN_H,
                hov ? COL_BACK_HOVER_BG : COL_BACK_BG);
        drawBorder(g, bx, by, BACK_W, BTN_H,
                hov ? COL_ACCENT : COL_BACK_BORDER);

        String arrow = "←";
        int aw = font.width(arrow);
        g.drawString(font, arrow,
                bx + (BACK_W - aw) / 2,
                by + (BTN_H - font.lineHeight) / 2,
                hov ? COL_ACCENT2 : COL_ACCENT, false);
    }

    protected boolean isBackHovered(int mx, int my) {
        return mx >= leftPos + 8 && mx < leftPos + 8 + BACK_W
                && my >= topPos + 2 && my < topPos + 2 + BTN_H;
    }

    protected void drawSaveButton(GuiGraphics g, int lx, int ty, int mx, int my) {
        int bx = lx + 254;
        int by = ty + 2;
        boolean hov = mx >= bx && mx < bx + SAVE_W && my >= by && my < by + SAVE_H;

        g.fill(bx, by, bx + SAVE_W, by + SAVE_H, hov ? COL_SAVE_HOVER_BG : COL_SAVE_BG);
        drawBorder(g, bx, by, SAVE_W, SAVE_H, COL_SAVE_BORDER);

        String label = Component.translatable("gui.cbc_autotarget.soul.save").getString();
        int tw = font.width(label);
        g.drawString(font, label,
                bx + (SAVE_W - tw) / 2,
                by + (SAVE_H - font.lineHeight) / 2,
                COL_SAVE_TEXT, false);
    }

    protected boolean isSaveHovered(int mx, int my) {
        int bx = leftPos + 254;
        int by = topPos + 2;
        return mx >= bx && mx < bx + SAVE_W && my >= by && my < by + SAVE_H;
    }

    protected void drawSlotBg(GuiGraphics g, int x, int y) {
        g.fill(x - 1, y - 1, x + SLOT_SIZE + 1, y + SLOT_SIZE + 1, COL_SLOT_FR);
        g.fill(x, y, x + SLOT_SIZE, y + SLOT_SIZE, COL_SLOT_BG);
    }

    protected boolean showGuardian() { return true; }

    protected void drawGuardian(GuiGraphics g, int lx, int ty, int mx, int my) {
        int cx = lx + 150;
        int cy = ty + 88;
        if (!guardianStarted) {
            guardianStarted = true;
            guardianStartYaw = 0f;
            guardianStartTicks = 0;
        }
        float target = -Mth.clamp(((mx - cx) / 70f) * 45f, -45f, 45f);
        float targetPitch = Mth.clamp(((my - cy) / 70f) * 30f, -30f, 30f);
        if (guardianStartTicks < 12) {
            guardianStartTicks++;
            float direction = target < 0 ? -1f : 1f;
            guardianYaw = Mth.lerp(guardianStartTicks / 12f, 0f, direction * 45f);
        } else {
            guardianYaw = Mth.lerp(0.10f, guardianYaw, target);
        }
        guardianPitch = Mth.lerp(0.10f, guardianPitch, targetPitch);
        MachineSoulGuiSupport.renderGuardian(g, MachineSoulGuiSupport.guardian(), cx, cy, 42, guardianYaw, guardianPitch);
    }

    protected static void drawBorder(GuiGraphics g, int x, int y, int w, int h, int col) {
        g.fill(x,         y,         x + w, y + 1,     col);
        g.fill(x,         y + h - 1, x + w, y + h,     col);
        g.fill(x,         y,         x + 1, y + h,     col);
        g.fill(x + w - 1, y,         x + w, y + h,     col);
    }

    protected void drawWrappedText(GuiGraphics g, int x, int y, int maxW, String text, int color) {
        var lines = font.split(Component.literal(text), maxW);
        for (var line : lines) {
            g.drawString(font, line, x, y, color, false);
            y += font.lineHeight + 1;
        }
    }

    protected int wrappedTextHeight(String text, int maxW) {
        var lines = font.split(Component.literal(text), maxW);
        return lines.size() * (font.lineHeight + 1);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0 && isBackHovered((int)mx, (int)my)) {
            PacketDistributor.sendToServer(new GoHomeMachineSoulPacket(blockPos));
            return true;
        }
        if (button == 0 && isSaveHovered((int)mx, (int)my)) {
            onSaveClicked();
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mx, int my) { }

    @Override
    public boolean isPauseScreen() { return false; }
}