package cn.hotcoco.tacz.mixin;

import cn.hotcoco.tacz.PanelView;
import net.minecraft.client.renderer.entity.state.ItemFrameRenderState;
import org.spongepowered.asm.mixin.*;

@Mixin(ItemFrameRenderState.class)
abstract class PanelStateMixin implements PanelView.Holder {
    @Unique private PanelView hotcocoPanel;
    public void hotcocoPanel(PanelView view) { hotcocoPanel=view; }
    public PanelView hotcocoPanel() { return hotcocoPanel; }
}
