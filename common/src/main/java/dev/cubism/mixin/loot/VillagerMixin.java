package dev.cubism.mixin.loot;

import dev.cubism.loot.ExtraItemSources;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.entity.npc.VillagerProfession;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A villager in a world with extra item sources has one more trade at some levels, from a set of its profession and level. */
@Mixin(Villager.class)
public abstract class VillagerMixin {
	@Inject(method = "updateTrades", at = @At("TAIL"))
	private void cubism$addExtraItemTrades(CallbackInfo ci) {
		Villager self = (Villager) (Object) this;
		if (!(self.level() instanceof ServerLevel level)) {
			return;
		}
		VillagerData data = self.getVillagerData();
		String profession = BuiltInRegistries.VILLAGER_PROFESSION.getKey(data.getProfession()).getPath();
		ExtraItemSources.addTradeSet(level, self.getRandom(), self.getOffers(), profession + "/level_" + data.getLevel());
		if (data.getLevel() == 2 && data.getProfession() == VillagerProfession.ARMORER) {
			ExtraItemSources.addTrades(level, self.getRandom(), self.getOffers(), "armorer/heavy_upgrade_smithing_template");
		}
	}
}
