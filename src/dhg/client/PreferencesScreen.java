package dhg.client;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Local settings work at the title screen, before a player, level or dialog exists. */
final class PreferencesScreen extends GlassScreen {
    private final Screen parent;
    PreferencesScreen(Screen parent){
        super(Component.literal(dhg.Brand.NAME+" · 界面设置"));
        this.parent=parent;
        openPreferences();
    }
    @Override void content(){throw new IllegalStateException("Settings-only screen");}
    @Override public void onClose(){
        // #if 2
        minecraft.gui.setScreen(parent);
        // #else
        minecraft.setScreen(parent);
        // #end
    }
    @Override public boolean isPauseScreen(){return true;}
}
