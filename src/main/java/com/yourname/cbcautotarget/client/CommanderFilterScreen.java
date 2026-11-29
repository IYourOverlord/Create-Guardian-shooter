package com.yourname.cbcautotarget.client;

import com.yourname.cbcautotarget.filter.TargetCategory;
import com.yourname.cbcautotarget.filter.TargetFilterData;
import com.yourname.cbcautotarget.menu.CommanderMenu;
import com.yourname.cbcautotarget.network.UpdateCommanderFilterPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

public class CommanderFilterScreen extends Screen {

    private static final int CHECK_STEP = 22;
    private static final int PANEL_W    = 190;
    private static final int HEADER_H   = 22;
    private static final int TOP_PAD    = 6;   // зазор между разделителем шапки и первым чекбоксом
    private static final int GAP        = 6;   // зазор между блоками (чекбоксы / Whitelist / Done)
    private static final int BTN_H      = 16;
    private static final int BOTTOM_PAD = 10;  // зазор под кнопкой Done до нижней рамки
    private static final int SIDE_PAD   = 12;

    private static final int BG        = 0xF01F7A7A;
    private static final int BORDER    = 0xFF124E4E;
    private static final int TITLE_CLR = 0xFFFFFF;

    private final Screen           parent;
    private final CommanderMenu    menu;
    private final BlockPos         commanderPos;
    private final TargetFilterData filterData;
    private int                    localMask;

    private final List<Checkbox>       checkboxes = new ArrayList<>();
    private final List<TargetCategory> categories = new ArrayList<>();
    private Button whitelistButton;

    public CommanderFilterScreen(Screen parent, CommanderMenu menu, int initialMask) {
        super(Component.translatable("gui.cbc_autotarget.filter.title"));
        this.parent       = parent;
        this.menu         = menu;
        this.commanderPos = menu.getBlockEntity().getBlockPos();
        this.filterData   = menu.getBlockEntity().getFilterData();
        // Берём актуальную маску из ContainerData меню (синхронизируется сервером
        // каждый тик), а не только переданный снимок на момент открытия кнопки —
        // иначе если сервер уже поменял маску (например, при активации), экран
        // покажет и, что хуже, при следующем тоггле отправит устаревшее состояние,
        // откатывая маску назад.
        this.localMask    = menu.getFilterMask();
    }

    private int panelHeight() {
        int cats = TargetCategory.values().length;
        return HEADER_H + TOP_PAD + cats * CHECK_STEP + GAP + BTN_H + GAP + BTN_H + BOTTOM_PAD;
    }

    @Override
    protected void init() {
        super.init();
        checkboxes.clear();
        categories.clear();

        int px = (width  - PANEL_W)       / 2;
        int py = (height - panelHeight()) / 2;

        TargetCategory[] cats = TargetCategory.values();
        for (int i = 0; i < cats.length; i++) {
            TargetCategory cat = cats[i];
            Checkbox cb = Checkbox.builder(Component.translatable(cat.translationKey), font)
                    .pos(px + SIDE_PAD, py + HEADER_H + TOP_PAD + i * CHECK_STEP)
                    .selected((localMask & cat.mask()) != 0)
                    .build();
            cb.setTooltip(Tooltip.create(Component.translatable(cat.translationKey + ".tooltip")));
            addRenderableWidget(cb);
            checkboxes.add(cb);
            categories.add(cat);
        }

        int wlBtnY = py + HEADER_H + TOP_PAD + cats.length * CHECK_STEP + GAP;
        whitelistButton = Button.builder(
                        Component.translatable("gui.cbc_autotarget.whitelist.manage"),
                        btn -> openWhitelistScreen())
                .pos(px + SIDE_PAD, wlBtnY)
                .size(PANEL_W - SIDE_PAD * 2, BTN_H)
                .build();
        updateWhitelistBtn();
        addRenderableWidget(whitelistButton);

        int doneY = wlBtnY + BTN_H + GAP;
        addRenderableWidget(
                Button.builder(Component.translatable("gui.done"), b -> onClose())
                        .pos(px + (PANEL_W - 60) / 2, doneY)
                        .size(60, BTN_H)
                        .build()
        );
    }

    @Override
    public boolean mouseClicked(double mx, double my, int btn) {
        boolean[] before = new boolean[checkboxes.size()];
        for (int i = 0; i < checkboxes.size(); i++) before[i] = checkboxes.get(i).selected();
        boolean result = super.mouseClicked(mx, my, btn);
        for (int i = 0; i < checkboxes.size(); i++) {
            boolean after = checkboxes.get(i).selected();
            if (before[i] != after) onCheckboxToggled(categories.get(i), after);
        }
        return result;
    }

    private void onCheckboxToggled(TargetCategory cat, boolean enabled) {
        if (enabled) localMask |=  cat.mask();
        else         localMask &= ~cat.mask();
        PacketDistributor.sendToServer(new UpdateCommanderFilterPacket(commanderPos, localMask));
        updateWhitelistBtn();
    }

    private void updateWhitelistBtn() {
        if (whitelistButton == null) return;
        boolean on = (localMask & TargetCategory.PLAYERS.mask()) != 0;
        whitelistButton.active = on;
        whitelistButton.setTooltip(on ? null
                : Tooltip.create(Component.translatable("gui.cbc_autotarget.whitelist.disabled_hint")));
    }

    private void openWhitelistScreen() {
        // ИСПРАВЛЕНИЕ: передаём живую ссылку на filterData, а не снимок списка
        Minecraft.getInstance().setScreen(new CommanderWhitelistScreen(
                this, commanderPos, filterData
        ));
    }

    @Override public void onClose() { Minecraft.getInstance().setScreen(parent); }
    @Override public boolean isPauseScreen() { return false; }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == 256) { onClose(); return true; }
        return super.keyPressed(key, scan, mods);
    }

    // Screen.render() сам вызывает renderBackground(); ручной вызов + drawPanel() до super.render()
    // давал второй проход блюра, который размывал уже нарисованную панель. Панель рисуем
    // ВНУТРИ renderBackground — после блюра, один раз.
    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
        super.renderBackground(g, mx, my, pt);
        drawPanel(g);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        syncMaskFromServer();
        super.render(g, mx, my, pt);
    }

    /**
     * Подтягивает актуальную маску из ContainerData меню (обновляется сервером
     * каждый тик через addDataSlots). Если маска изменилась снаружи (сервер
     * прислал новое значение, например из-за активации командера или другого
     * игрока), обновляем localMask и чекбоксы, чтобы следующий клик не отправил
     * устаревшее состояние поверх актуального.
     */
    private void syncMaskFromServer() {
        int serverMask = menu.getFilterMask();
        if (serverMask == localMask) return;
        localMask = serverMask;
        for (int i = 0; i < checkboxes.size(); i++) {
            TargetCategory cat = categories.get(i);
            boolean shouldBeSelected = (localMask & cat.mask()) != 0;
            if (checkboxes.get(i).selected() != shouldBeSelected) {
                checkboxes.get(i).onPress();
            }
        }
        updateWhitelistBtn();
    }

    private void drawPanel(GuiGraphics g) {
        int ph = panelHeight();
        int x  = (width  - PANEL_W) / 2;
        int y  = (height - ph)      / 2;
        g.fill(x, y, x + PANEL_W, y + ph, BG);
        g.fill(x,              y,        x + PANEL_W, y + 1,       BORDER);
        g.fill(x,              y + ph-1, x + PANEL_W, y + ph,      BORDER);
        g.fill(x,              y,        x + 1,        y + ph,      BORDER);
        g.fill(x + PANEL_W-1,  y,        x + PANEL_W,  y + ph,     BORDER);
        g.fill(x + 4, y + HEADER_H - 1, x + PANEL_W - 4, y + HEADER_H, BORDER);
        g.drawCenteredString(font, title, x + PANEL_W / 2, y + 7, TITLE_CLR);
    }
}