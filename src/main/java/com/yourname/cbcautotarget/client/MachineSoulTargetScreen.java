package com.yourname.cbcautotarget.client;

import com.yourname.cbcautotarget.blockentity.MachineSoulBlockEntity.Tab;
import com.yourname.cbcautotarget.filter.CommanderFilterData;
import com.yourname.cbcautotarget.filter.TargetCategory;
import com.yourname.cbcautotarget.menu.MachineSoulTargetMenu;
import com.yourname.cbcautotarget.network.ToggleMachineSoulTargetPlayersPacket;
import com.yourname.cbcautotarget.network.UpdateMachineSoulCommanderFilterPacket;
import com.yourname.cbcautotarget.network.UpdateMachineSoulPlayerFilterPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.neoforged.neoforge.network.PacketDistributor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

public class MachineSoulTargetScreen extends BaseMachineSoulScreen<MachineSoulTargetMenu> {

    private static final Logger LOGGER = LoggerFactory.getLogger("cbc_autotarget/TargetScreen");

    private static final int HINT_Y        = SAVE_BOTTOM + 2;
    private static final int HINT_RESERVED_H = 42;

    private static final int TOGGLE_Y = HINT_Y + HINT_RESERVED_H;
    private static final int TOGGLE_H = 16;

    private static final int FILTER_BTN_Y = TOGGLE_Y + TOGGLE_H + 4;
    private static final int FILTER_BTN_H = 16;

    private static final int GUI_H_TARGET = 155;

    private static final int COL_TOGGLE_ON_BG            = 0xFF234B43;
    private static final int COL_TOGGLE_ON_BORDER        = COL_SAVE_BORDER;
    private static final int COL_TOGGLE_ON_BORDER_HOVER  = COL_ACCENT2;
    private static final int COL_TOGGLE_ON_TEXT          = COL_ACCENT2;
    private static final int COL_TOGGLE_OFF_BG           = COL_SAVE_BG;
    private static final int COL_TOGGLE_OFF_BORDER       = COL_SAVE_BORDER;
    private static final int COL_TOGGLE_OFF_BORDER_HOVER = COL_ACCENT2;
    private static final int COL_TOGGLE_OFF_TEXT         = COL_TEXT;

    private static final int COL_FILTER_BG        = COL_SAVE_BG;
    private static final int COL_FILTER_BG_HOV    = COL_SAVE_HOVER_BG;
    private static final int COL_FILTER_BORDER     = COL_SAVE_BORDER;
    private static final int COL_FILTER_BORDER_HOV = COL_ACCENT2;
    private static final int COL_FILTER_TEXT       = COL_SAVE_TEXT;

    private static final TargetCategory[] CATEGORIES = {
            TargetCategory.HOSTILE,
            TargetCategory.PASSIVE,
            TargetCategory.PLAYERS,
            TargetCategory.ENEMY_COMMANDERS
    };
    private static final int CHECK_STEP = 22;
    private static final int SECTION_TITLE_CLR = 0xFF88DDFF;
    private static final int CMDR_SECTION_TITLE_H = 12;
    private static final int CMDR_INPUT_ROW_H     = 18;
    private static final int CMDR_LIST_H          = 54;
    private static final int CMDR_LIST_ITEM_H     = 18;
    private static final int CMDR_GAP             = 4;
    private static final int COL_LIST_BG    = COL_SLOT_BG;
    private static final int COL_ROW_HOV    = COL_BACK_HOVER_BG;
    private static final int COL_ROW_BADGE  = COL_ACCENT2;
    private static final int COL_COUNTER    = COL_TEXT_DIM;

    private static final int FILTER_CONTENT_H =
            4 + CATEGORIES.length * CHECK_STEP + 4 + 16
            + 6 + CMDR_SECTION_TITLE_H + CMDR_GAP
            + CMDR_INPUT_ROW_H + CMDR_GAP
            + CMDR_LIST_H + CMDR_GAP
            + 8;
    private static final int GUI_H_FILTER =
            CONTENT_TOP + FILTER_CONTENT_H + 4;

    private boolean targetPlayers;

    private boolean filterMode = false;
    private int localMask;
    private final List<Checkbox>       checkboxes = new ArrayList<>();
    private final List<TargetCategory> categories = new ArrayList<>();
    private Button whitelistButton;
    private EditBox commanderIdInput;
    private CommanderIdList commanderIdList;

    public MachineSoulTargetScreen(MachineSoulTargetMenu menu, Inventory inv, Component title) {
        super(menu, inv, title, Tab.TARGET, menu.blockPos, GUI_H_TARGET);
        this.targetPlayers = menu.isTargetPlayers();
        this.localMask     = menu.getPlayerFilterData().getMask();
        LOGGER.info("[TargetScreen] CONSTRUCTED pos={} initialLocalMask={} targetPlayers={} (read from menu.getPlayerFilterData())",
                menu.blockPos, this.localMask, this.targetPlayers);
    }

    @Override protected int getInvYBase() {
        return filterMode ? (CONTENT_TOP + FILTER_CONTENT_H) : MachineSoulTargetMenu.INV_Y_BASE;
    }
    @Override protected int getInvX() { return MachineSoulTargetMenu.INV_X; }

    @Override protected boolean isInventoryHidden() { return true; }

    @Override
    protected void renderSlot(GuiGraphics g, Slot slot) {
    }

    @Override
    protected void slotClicked(Slot slot, int slotId, int mouseButton,
                               ClickType type) {
    }

    public void applyMaskSync(int mask) {
        int oldMask = this.localMask;
        this.localMask = mask;
        menu.getPlayerFilterData().setMask(mask);
        LOGGER.info("[TargetScreen] applyMaskSync pos={} oldLocalMask={} newLocalMask={} filterMode={} -> {}",
                blockPos, oldMask, mask, filterMode, filterMode ? "rebuilding widgets" : "widgets NOT rebuilt (filterMode=false)");
        if (filterMode) rebuildWidgetsForMode();
    }

    public void applyCommanderFilterSync(List<String> friendlyIds) {
        menu.getCommanderFilterData().replaceFriendlyIds(friendlyIds);
        if (commanderIdList != null) commanderIdList.refresh();
    }

    private void enterFilterMode() {
        filterMode = true;
        LOGGER.info("[TargetScreen] enterFilterMode pos={} localMask={} (menu.mask={})",
                blockPos, localMask, menu.getPlayerFilterData().getMask());
        rebuildWidgetsForMode();
    }

    private void exitFilterMode() {
        filterMode = false;
        LOGGER.info("[TargetScreen] exitFilterMode pos={} localMask={} (menu.mask={})",
                blockPos, localMask, menu.getPlayerFilterData().getMask());
        rebuildWidgetsForMode();
    }

    private void rebuildWidgetsForMode() {
        this.imageHeight = filterMode ? GUI_H_FILTER : GUI_H_TARGET;
        this.init(minecraft, width, height);
    }

    @Override
    protected void init() {
        super.init();
        checkboxes.clear();
        categories.clear();

        if (!filterMode) return;

        LOGGER.info("[TargetScreen] init() building filterMode checkboxes pos={} localMask={} (menu.mask={})",
                blockPos, localMask, menu.getPlayerFilterData().getMask());

        int lx = leftPos, ty = topPos;
        int y0 = ty + CONTENT_TOP + 4;

        for (int i = 0; i < CATEGORIES.length; i++) {
            TargetCategory cat = CATEGORIES[i];
            boolean selected = (localMask & cat.mask()) != 0;
            Checkbox cb = Checkbox.builder(Component.translatable(cat.translationKey), font)
                    .pos(lx + PAD, y0 + i * CHECK_STEP)
                    .selected(selected)
                    .build();
            cb.setTooltip(Tooltip.create(Component.translatable(cat.translationKey + ".tooltip")));
            addRenderableWidget(cb);
            checkboxes.add(cb);
            categories.add(cat);
            LOGGER.info("[TargetScreen] init() checkbox[{}]={} selected={}", i, cat, selected);
        }

        int wlBtnY = y0 + CATEGORIES.length * CHECK_STEP + 4;
        whitelistButton = Button.builder(
                        Component.translatable("gui.cbc_autotarget.whitelist.manage"),
                        btn -> openWhitelistScreen())
                .pos(lx + PAD, wlBtnY)
                .size(GUI_W - PAD * 2, 16)
                .build();
        updateWhitelistBtn();
        addRenderableWidget(whitelistButton);

        int inputW = GUI_W - PAD * 2 - 50 - 3;
        commanderIdInput = new EditBox(font,
                lx + PAD, cmdrInputY(),
                inputW, 16,
                Component.translatable("gui.cbc_autotarget.soul.commander_filter.input_hint"));
        commanderIdInput.setMaxLength(CommanderFilterData.MAX_KEY_LENGTH);
        commanderIdInput.setHint(Component.translatable("gui.cbc_autotarget.soul.commander_filter.input_hint"));
        addRenderableWidget(commanderIdInput);

        int addBtnX = lx + PAD + inputW + 3;
        int addBtnW = (GUI_W - PAD * 2) - inputW - 3;
        addRenderableWidget(
                Button.builder(Component.translatable("gui.cbc_autotarget.whitelist.add"), b -> onAddCommanderId())
                        .pos(addBtnX, cmdrInputY())
                        .size(addBtnW, 16)
                        .build()
        );

        commanderIdList = new CommanderIdList(minecraft,
                GUI_W - PAD * 2,
                CMDR_LIST_H,
                cmdrListY(),
                CMDR_LIST_ITEM_H,
                lx + PAD);
        commanderIdList.refresh();
        addWidget(commanderIdList);
    }

    private int cmdrSepY()   { return topPos + CONTENT_TOP + 4 + CATEGORIES.length * CHECK_STEP + 4 + 16 + 4; }
    private int cmdrTitleY() { return cmdrSepY() + 5; }
    private int cmdrInputY() { return cmdrTitleY() + CMDR_SECTION_TITLE_H + CMDR_GAP; }
    private int cmdrListY()  { return cmdrInputY() + CMDR_INPUT_ROW_H + CMDR_GAP; }

    @Override
    protected void renderContent(GuiGraphics g, int lx, int ty, int mx, int my) {
        if (filterMode) {
            renderFilterContent(g, lx, ty, mx, my);
            return;
        }

        drawWrappedText(g, lx + PAD, ty + HINT_Y, GUI_W - PAD * 2,
                Component.translatable("gui.cbc_autotarget.soul.tab.target.hint").getString(),
                COL_TEXT_DIM);

        drawTargetToggle(g, lx, ty, mx, my);

        drawFilterButton(g, lx, ty, mx, my);
    }

    @Override
    protected boolean showGuardian() { return !filterMode; }

    @Override
    protected String getTabTitle() {
        return filterMode
                ? "🎯  " + Component.translatable("gui.cbc_autotarget.filter.title").getString()
                : super.getTabTitle();
    }

    private void renderFilterContent(GuiGraphics g, int lx, int ty, int mx, int my) {
        int sepY = cmdrSepY();
        g.fill(lx + 4, sepY, lx + GUI_W - 4, sepY + 1, COL_HEADER_SEP);
        String sectionTitle = Component.translatable("gui.cbc_autotarget.soul.commander_filter.section").getString();
        g.drawString(font, sectionTitle, lx + PAD, cmdrTitleY(), SECTION_TITLE_CLR, false);

        String cnt = menu.getCommanderFilterData().getFriendlyIds().size() + "/" + CommanderFilterData.MAX_FRIENDLY_SIZE;
        g.drawString(font, cnt, lx + GUI_W - PAD - font.width(cnt), cmdrTitleY(), COL_COUNTER, false);

        g.fill(lx + PAD, cmdrListY(), lx + GUI_W - PAD, cmdrListY() + CMDR_LIST_H, COL_LIST_BG);
        if (menu.getCommanderFilterData().getFriendlyIds().isEmpty()) {
            String empty = Component.translatable("gui.cbc_autotarget.soul.commander_filter.empty").getString();
            g.drawCenteredString(font, empty, lx + GUI_W / 2, cmdrListY() + CMDR_LIST_H / 2 - 4, COL_TEXT_DIM);
        }

        if (commanderIdList != null) commanderIdList.render(g, mx, my, 0);
    }

    private void drawTargetToggle(GuiGraphics g, int lx, int ty, int mx, int my) {
        int x = lx + 24, y = ty + 48, w = 78, h = 20;
        boolean hov = mx >= x && mx < x+w && my >= y && my < y+h;
        g.fill(x,y,x+w,y+h,targetPlayers ? COL_TOGGLE_ON_BG : COL_TOGGLE_OFF_BG);
        drawBorder(g,x,y,w,h,hov ? COL_ACCENT2 : (targetPlayers ? COL_TOGGLE_ON_BORDER : COL_TOGGLE_OFF_BORDER));
        g.drawCenteredString(font, targetPlayers ? "PLAYERS ON" : "PLAYERS OFF", x+w/2, y+6,
                targetPlayers ? COL_TOGGLE_ON_TEXT : COL_TOGGLE_OFF_TEXT);
    }

    private boolean isToggleHovered(int mx, int my) {
        int x=leftPos+24, y=topPos+48;
        return mx>=x && mx<x+78 && my>=y && my<y+20;
    }

    private void drawFilterButton(GuiGraphics g, int lx, int ty, int mx, int my) {
        int x=lx+218, y=ty+82, w=78, h=20; boolean hov=mx>=x&&mx<x+w&&my>=y&&my<y+h;
        g.fill(x,y,x+w,y+h,hov?COL_FILTER_BG_HOV:COL_FILTER_BG);
        drawBorder(g,x,y,w,h,hov?COL_FILTER_BORDER_HOV:COL_FILTER_BORDER);
        g.drawCenteredString(font,"FILTER",x+w/2,y+6,hov?COL_FILTER_TEXT:COL_TEXT);
        var f=menu.getPlayerFilterData();
        String status=f.isWhitelistEnabled()?f.getWhitelist().size()+" names":"ALL";
        g.drawString(font,status,x+w+4,y+6,COL_TEXT_DIM,false);
        if(hov)g.renderTooltip(font,Component.literal("Open target category and commander filters"),mx,my);
    }

    private boolean isFilterBtnHovered(int mx, int my) {
        int x=leftPos+218,y=topPos+82; return mx>=x&&mx<x+78&&my>=y&&my<y+20;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0 && filterMode && isBackHovered((int) mx, (int) my)) {
            exitFilterMode();
            return true;
        }
        if (button == 0 && !filterMode) {
            if (isToggleHovered((int) mx, (int) my)) {
                targetPlayers = !targetPlayers;
                menu.setTargetPlayers(targetPlayers);
                PacketDistributor.sendToServer(new ToggleMachineSoulTargetPlayersPacket(blockPos));
                return true;
            }
            if (isFilterBtnHovered((int) mx, (int) my)) {
                enterFilterMode();
                return true;
            }
        }

        if (filterMode) {
            boolean[] before = new boolean[checkboxes.size()];
            for (int i = 0; i < checkboxes.size(); i++) before[i] = checkboxes.get(i).selected();
            if (commanderIdList != null && commanderIdList.mouseClicked(mx, my, button)) return true;
            boolean result = super.mouseClicked(mx, my, button);
            for (int i = 0; i < checkboxes.size(); i++) {
                boolean after = checkboxes.get(i).selected();
                if (before[i] != after) onCheckboxToggled(categories.get(i), after);
            }
            return result;
        }

        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        if (filterMode && commanderIdList != null && my >= cmdrListY() && my <= cmdrListY() + CMDR_LIST_H) {
            return commanderIdList.mouseScrolled(mx, my, dx, dy);
        }
        return super.mouseScrolled(mx, my, dx, dy);
    }

    private void onCheckboxToggled(TargetCategory cat, boolean enabled) {
        int maskBefore = localMask;
        if (enabled) localMask |=  cat.mask();
        else         localMask &= ~cat.mask();
        menu.getPlayerFilterData().setMask(localMask);
        LOGGER.info("[TargetScreen] CHECKBOX TOGGLED pos={} category={} enabled={} maskBefore={} maskAfter={} -> sending UpdateMachineSoulPlayerFilterPacket.setMask",
                blockPos, cat, enabled, maskBefore, localMask);
        PacketDistributor.sendToServer(UpdateMachineSoulPlayerFilterPacket.setMask(blockPos, localMask));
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
        Minecraft.getInstance().setScreen(new MachineSoulPlayerFilterScreen(
                this, blockPos, menu.getPlayerFilterData(), menu.getWhitelistMode()
        ));
    }

    private void onAddCommanderId() {
        var commanderFilterData = menu.getCommanderFilterData();
        String id = CommanderFilterData.normalize(commanderIdInput.getValue());
        if (id.isEmpty() || id.length() > CommanderFilterData.MAX_KEY_LENGTH) return;
        if (commanderFilterData.getFriendlyIds().contains(id)) { commanderIdInput.setValue(""); return; }
        if (commanderFilterData.getFriendlyIds().size() >= CommanderFilterData.MAX_FRIENDLY_SIZE) return;
        commanderFilterData.addFriendly(id);
        if (commanderIdList != null) commanderIdList.refresh();
        commanderIdInput.setValue("");
        PacketDistributor.sendToServer(UpdateMachineSoulCommanderFilterPacket.add(blockPos, id));
    }

    private void onRemoveCommanderId(String id) {
        var commanderFilterData = menu.getCommanderFilterData();
        commanderFilterData.removeFriendly(id);
        if (commanderIdList != null) commanderIdList.refresh();
        PacketDistributor.sendToServer(UpdateMachineSoulCommanderFilterPacket.remove(blockPos, id));
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (filterMode && commanderIdInput != null && commanderIdInput.isFocused()) {
            if (key == 256) { exitFilterMode(); return true; }
            if (key == 257) { onAddCommanderId(); return true; }
            return commanderIdInput.keyPressed(key, scan, mods);
        }
        if (filterMode && key == 256) { exitFilterMode(); return true; }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    protected boolean onSaveClicked() {
        onClose();
        return true;
    }

    private class CommanderIdList extends ObjectSelectionList<CommanderIdList.Entry> {

        CommanderIdList(Minecraft mc, int w, int h, int y, int ih, int x) {
            super(mc, w, h, y, ih);
            setX(x);
        }

        void refresh() {
            clearEntries();
            new ArrayList<>(menu.getCommanderFilterData().getFriendlyIds()).forEach(n -> addEntry(new Entry(n)));
        }

        @Override public int getRowWidth() { return GUI_W - PAD * 2; }
        @Override protected int getScrollbarPosition() { return leftPos + GUI_W - PAD - 5; }

        @Override
        public void renderWidget(GuiGraphics g, int mx, int my, float pt) {
            if (getItemCount() == 0) return;

            int rowLeft  = getRowLeft();
            int rowWidth = getRowWidth();
            int top      = getY();

            g.enableScissor(getX(), getY(), getX() + getWidth(), getY() + getHeight());

            int count = getItemCount();
            for (int i = 0; i < count; i++) {
                int rowTop = top + i * itemHeight - (int) getScrollAmount();
                if (rowTop + itemHeight < getY() || rowTop > getY() + getHeight()) continue;
                Entry e = getEntry(i);
                boolean hov = isMouseOver(mx, my) && getEntryAtPosition(mx, my) == e;
                e.render(g, i, rowTop, rowLeft, rowWidth, itemHeight, mx, my, hov, pt);
            }

            g.disableScissor();
        }

        class Entry extends ObjectSelectionList.Entry<Entry> {
            private final String id;
            private final Button removeBtn;

            Entry(String id) {
                this.id = id;
                this.removeBtn = Button.builder(
                        Component.translatable("gui.cbc_autotarget.whitelist.remove"),
                        b -> onRemoveCommanderId(id))
                        .size(40, CMDR_LIST_ITEM_H - 4).build();
            }

            @Override
            public void render(GuiGraphics g, int idx, int top, int left,
                               int w, int h, int mx, int my, boolean hov, float pt) {
                g.fill(left, top, left + w, top + h,
                        idx % 2 == 0 ? COL_ROW_EVEN : COL_ROW_ODD);
                if (hov) g.fill(left, top, left + w, top + h, COL_ROW_HOV);

                int textX     = left + 4;
                int badgeW    = font.width("#");
                int availableW = (left + w - 44) - (textX + badgeW + 2);

                String display = id;
                if (font.width(display) > availableW) {
                    display = font.plainSubstrByWidth(display, Math.max(0, availableW - font.width("…"))) + "…";
                }

                g.drawString(font, "#", textX, top + (h - font.lineHeight) / 2, COL_ROW_BADGE, false);
                g.drawString(font, display, textX + badgeW + 2, top + (h - font.lineHeight) / 2, COL_TEXT, false);

                if (hov && !display.equals(id) && mx >= left && mx < left + w && my >= top && my < top + h) {
                    g.renderTooltip(font, Component.literal(id), mx, my);
                }

                removeBtn.setX(left + w - 42);
                removeBtn.setY(top + 2);
                removeBtn.render(g, mx, my, pt);
            }

            @Override public boolean mouseClicked(double mx, double my, int b) {
                return removeBtn.mouseClicked(mx, my, b);
            }
            @Override public Component getNarration() { return Component.literal(id); }
        }
    }
}
