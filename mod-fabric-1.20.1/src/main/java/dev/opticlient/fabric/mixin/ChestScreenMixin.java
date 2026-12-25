package dev.opticlient.fabric.mixin;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.GenericContainerScreen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 상자(1~6줄, 큰 상자·엔더 상자·통·서버 상자형 메뉴) 배경을 줄 수별 한 장짜리 텍스처로 그린다.
 * 바닐라는 generic_54.png 를 위 조각 + 아래 조각으로 잘라 붙여서 큰 그림이 줄 수마다 잘린다.
 * 리소스팩에 assets/tabi/textures/gui/container/generic_9x{줄수}.png 가 있을 때만 동작하고,
 * 없으면(다른 팩 사용 등) 바닐라 그리기를 그대로 둔다. 텍스처는 2배 HD(512x512), 좌표는 바닐라 256 기준.
 */
@Mixin(GenericContainerScreen.class)
public abstract class ChestScreenMixin extends HandledScreen<GenericContainerScreenHandler> {
    @Shadow @Final private int rows;

    @Unique private Identifier opticlient$rowsTexture;
    @Unique private boolean opticlient$checked;

    protected ChestScreenMixin(GenericContainerScreenHandler handler, PlayerInventory inventory, Text title) {
        super(handler, inventory, title);
    }

    @Inject(method = "drawBackground", at = @At("HEAD"), cancellable = true, require = 0)
    private void opticlient$drawSinglePiece(DrawContext context, float delta, int mouseX, int mouseY, CallbackInfo ci) {
        if (!opticlient$checked) { // 화면을 열 때 한 번만 확인 (매 프레임 리소스 조회 안 함)
            opticlient$checked = true;
            if (rows >= 1 && rows <= 6) {
                Identifier id = new Identifier("tabi", "textures/gui/container/generic_9x" + rows + ".png");
                if (MinecraftClient.getInstance().getResourceManager().getResource(id).isPresent()) {
                    opticlient$rowsTexture = id;
                }
            }
        }
        if (opticlient$rowsTexture == null) return;
        int x = (this.width - this.backgroundWidth) / 2;
        int y = (this.height - this.backgroundHeight) / 2;
        int h = rows * 18 + 17 + 96; // 바닐라가 그리는 높이 (위 조각 + 아래 조각)
        context.drawTexture(opticlient$rowsTexture, x, y, 0, 0, this.backgroundWidth, h, 256, 256);
        ci.cancel();
    }
}
