package ic2.port.equipment.mixin;

import ic2.port.config.ExperimentalConfig;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagEntry;
import net.minecraft.tags.TagLoader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Restrict only the two private recipe tags. Common tags must stay usable by other mods. */
@Mixin(TagLoader.class)
abstract class CircuitTagMixin {
    @Shadow @Final private String directory;

    @Inject(method="load",at=@At("RETURN"))
    private void ic2$circuits(CallbackInfoReturnable<Map<Identifier,List<TagLoader.EntryWithSource>>> result) {
        if (!directory.equals("tags/item") || !ExperimentalConfig.flag("recipes/requireIc2Circuits",false)) return;
        for (var kind : List.of("basic","advanced")) {
            var key=Identifier.parse("ic2:recipe_circuits/"+kind);
            var id=Identifier.parse(kind.equals("basic") ? "ic2:circuit" : "ic2:advanced_circuit");
            var value=new TagLoader.EntryWithSource(TagEntry.element(id),"ic2");
            result.getReturnValue().put(key,new ArrayList<>(List.of(value)));
        }
    }
}
