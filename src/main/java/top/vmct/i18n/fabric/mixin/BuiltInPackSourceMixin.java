package top.vmct.i18n.fabric.mixin;

import java.util.function.Consumer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import top.vmct.i18n.FabricVanillaResources;

@Mixin(targets = "net.minecraft.class_7678", remap = false)
abstract class BuiltInPackSourceMixin {
    @Inject(method = "method_14453(Ljava/util/function/Consumer;)V", at = @At("RETURN"), remap = false)
    private void vmct$addLocalizationPack(Consumer<Object> accept, CallbackInfo callback) {
        FabricVanillaResources.add(this, accept);
    }
}
