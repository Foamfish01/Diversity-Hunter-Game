package dhg.client;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ServerboundCustomClickActionPacket;
import net.minecraft.server.dialog.*;
import net.minecraft.server.dialog.action.CustomAll;
import net.minecraft.server.dialog.body.PlainMessage;
import net.minecraft.server.dialog.input.TextInput;

/** Non-pausing overlay. Only DHG actions can be emitted from this screen. */
public final class HunterHud extends Screen {
    private final MultiActionDialog page;
    private final Map<String, EditBox> fields = new LinkedHashMap<>();
    private int x, y, panelWidth, panelHeight, row, inputY;
    private boolean sent;

    public static boolean accepts(MultiActionDialog page) {
        return page.common().externalTitle().map(c -> c.getString().equals("dhg:hud")).orElse(false)
            && page.actions().size() <= 10 && page.common().body().size() <= 8 && page.common().inputs().size() <= 3
            && page.common().inputs().stream().allMatch(i -> i.control() instanceof TextInput)
            && page.common().body().stream().allMatch(b -> b instanceof PlainMessage)
            && page.actions().stream().allMatch(a -> a.action().orElse(null) instanceof CustomAll click
                && click.id().getNamespace().equals("diversityhunter"));
    }
    public HunterHud(MultiActionDialog page) {
        super(page.common().title());
        this.page = page;
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override protected void init() {
        int rows = (page.actions().size()+1)/2;
        int fixed = 57 + page.common().body().size()*13 + page.common().inputs().size()*25;
        row = Math.clamp((height-10-fixed)/Math.max(1,rows), 19, 26);
        panelWidth = Math.min(width-16, 354);
        panelHeight = fixed + row*rows;
        x = (width-panelWidth)/2;
        y = (height-panelHeight)/2;
        inputY = y+35+page.common().body().size()*13;
        int top = inputY;
        for (var input : page.common().inputs()) {
            var t = (TextInput)input.control();
            EditBox box = new EditBox(font, x+119, top, panelWidth-132, 19, t.label());
            box.setMaxLength(t.maxLength());
            var previous = fields.put(input.key(), box);
            box.setValue(previous == null ? t.initial() : previous.getValue());
            addRenderableWidget(box);
            top += 25;
        }
        int col = (panelWidth-28)/2;
        for (int i=0; i<page.actions().size(); i++) {
            var option = page.actions().get(i);
            int w = i+1 == page.actions().size() && i%2 == 0 ? panelWidth-24 : col;
            addRenderableWidget(new Tile(x+12+(i%2)*(col+4), top+(i/2)*row, w, row-3,
                option.button().label(), button -> submit(option)));
        }
    }
    private void submit(ActionButton option) {
        if (sent || minecraft.getConnection() == null) return;
        sent = true;
        var data = new CompoundTag();
        fields.forEach((key, box) -> data.putString(key, box.getValue()));
        var click = (CustomAll)option.action().orElseThrow();
        minecraft.getConnection().send(new ServerboundCustomClickActionPacket(click.id(), Optional.of(data)));
        onClose();
    }
    private static int color(Component c) {
        var rgb = c.getStyle().getColor();
        return rgb == null ? 0xFFE4EDF0 : 0xFF000000 | rgb.getValue();
    }
    private void paint(GuiGraphicsExtractor g) {
        int right = x+panelWidth, bottom = y+panelHeight;
        g.fill(x+3,y+4,right+3,bottom+4,0x5905090C);
        g.fill(x,y,right,bottom,0xF10E191F);
        g.fill(x,y,right,y+2,0xFF64E5C0);
        g.fill(x+12,y+27,right-12,y+28,0xFF32434B);
        g.text(font, title.getString(), x+12,y+11,0xFFF6FBFA,false);
        g.text(font,"DHG",right-35,y+11,0xFF65E5C0,false);
        int line = y+33;
        for (var part : page.common().body()) {
            var c = ((PlainMessage)part).contents();
            g.text(font, font.plainSubstrByWidth(c.getString(), panelWidth-24), x+12,line,color(c),false);
            line += 13;
        }
        int top = inputY+5;
        for (var input : page.common().inputs()) {
            var label = ((TextInput)input.control()).label();
            g.text(font,label.getString(),x+12,top,0xFFB7C7CC,false);
            top += 25;
        }
        g.text(font,"ESC  关闭",x+12,bottom-15,0xFF9CB2B9,false);
        String hint = "/dhg  对话框";
        g.text(font,hint,right-12-font.width(hint),bottom-15,0xFF9CB2B9,false);
    }
    // #if 4
    @Override public void extractBackground(GuiGraphicsExtractor g) {}
    @Override public void extractRenderState(GuiGraphicsExtractor g) {
        paint(g);
        super.extractRenderState(g);
    }
    // #else
    @Override public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float delta) {}
    @Override public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
        paint(g);
        super.extractRenderState(g, mx, my, delta);
    }
    // #end
    private static final class Tile extends Button {
        Tile(int x, int y, int w, int h, Component text, OnPress click) {
            super(x, y, w, h, text, click, DEFAULT_NARRATION);
        }
        // #if 4
        @Override protected void extractContents(GuiGraphicsExtractor g) {
        // #else
        @Override protected void extractContents(GuiGraphicsExtractor g, int mx, int my, float dt) {
        // #end
            int x = getX(), y = getY(), w = getWidth(), h = getHeight();
            int ink = color(getMessage());
            boolean hover = isHovered() || isFocused();
            g.fill(x,y,x+w,y+h,hover ? 0xFF354F59 : 0xFF203039);
            g.fill(x,y,x+(hover ? 3 : 1),y+h,ink);
            var font = Minecraft.getInstance().font;
            g.centeredText(font, font.plainSubstrByWidth(getMessage().getString(), w-8),x+w/2,y+(h-8)/2,ink);
        }
    }
}
