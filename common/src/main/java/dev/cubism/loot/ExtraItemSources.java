package dev.cubism.loot;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.MapCodec;
import dev.cubism.CubismMod;
import dev.cubism.worldgen.CubeSettings;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.EnchantedBookItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraft.world.level.storage.loot.predicates.LootItemConditionType;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The trades, gifts and drops that give a finite cube the items that its structures may not generate. The setting
 * belongs to the overworld generator, so every dimension reads it there.
 * <p>
 * A trade set {@code data/cubism/trade_set/<path>.json} names the trades of {@code data/cubism/villager_trade} and how
 * many of them a merchant gets. A trade whose item this version of the game lacks is left out.
 */
public final class ExtraItemSources {
	private static final Logger LOGGER = LoggerFactory.getLogger(CubismMod.MOD_ID);

	public static final LootItemConditionType CONDITION = new LootItemConditionType(Condition.CODEC);

	/** True in a cube world that has the setting on. Other worlds keep vanilla loot. */
	public static boolean enabled(ServerLevel level) {
		return CubeSettings.of(level.getServer().overworld().getChunkSource().getGenerator()).extraItemSources();
	}

	/** Adds the trade set {@code cubism:<path>} to the offers of a merchant, if the setting is on and the set exists. */
	public static void addTradeSet(ServerLevel level, RandomSource random, MerchantOffers offers, String path) {
		if (enabled(level)) {
			addTrades(level, random, offers, path);
		}
	}

	/** Adds the trade set {@code cubism:<path>} to the offers of a merchant whatever the setting. */
	public static void addTrades(ServerLevel level, RandomSource random, MerchantOffers offers, String path) {
		JsonObject set = read(level, "trade_set/" + path + ".json");
		if (set == null) {
			return;
		}
		List<MerchantOffer> trades = new ArrayList<>();
		for (JsonElement name : GsonHelper.getAsJsonArray(set, "trades")) {
			ResourceLocation id = ResourceLocation.parse(name.getAsString());
			MerchantOffer offer = offer(level, read(level, "villager_trade/" + id.getPath() + ".json"));
			if (offer != null) {
				trades.add(offer);
			}
		}
		int amount = GsonHelper.getAsInt(set, "amount", 1);
		for (int i = 0; i < amount && !trades.isEmpty(); i++) {
			offers.add(trades.remove(random.nextInt(trades.size())));
		}
	}

	private static @Nullable JsonObject read(ServerLevel level, String path) {
		Optional<Resource> resource = level.getServer().getResourceManager().getResource(ResourceLocation.fromNamespaceAndPath(CubismMod.MOD_ID, path));
		if (resource.isEmpty()) {
			return null;
		}
		try (Reader reader = resource.get().openAsReader()) {
			return JsonParser.parseReader(reader).getAsJsonObject();
		} catch (IOException | RuntimeException e) {
			LOGGER.warn("Could not read the trade {}", path, e);
			return null;
		}
	}

	private static @Nullable MerchantOffer offer(ServerLevel level, @Nullable JsonObject trade) {
		if (trade == null) {
			return null;
		}
		ItemStack gives = stack(level, GsonHelper.getAsJsonObject(trade, "gives"));
		ItemStack wants = stack(level, GsonHelper.getAsJsonObject(trade, "wants"));
		if (gives == null || wants == null) {
			return null;
		}
		return new MerchantOffer(
			new ItemCost(wants.getItem(), wants.getCount()),
			gives,
			GsonHelper.getAsInt(trade, "max_uses", 1),
			GsonHelper.getAsInt(trade, "xp", 0),
			GsonHelper.getAsFloat(trade, "reputation_discount", 0.05F)
		);
	}

	/** The stack of a trade, or null when the game has no such item. Of the components, only stored enchantments are read. */
	private static @Nullable ItemStack stack(ServerLevel level, JsonObject json) {
		Optional<Item> item = BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(GsonHelper.getAsString(json, "id")));
		if (item.isEmpty() || item.get() == Items.AIR) {
			return null;
		}
		JsonObject components = GsonHelper.getAsJsonObject(json, "components", null);
		JsonObject stored = components == null ? null : GsonHelper.getAsJsonObject(components, "minecraft:stored_enchantments", null);
		if (stored != null) {
			Registry<Enchantment> enchantments = level.registryAccess().registryOrThrow(Registries.ENCHANTMENT);
			for (Map.Entry<String, JsonElement> entry : stored.entrySet()) {
				Optional<Holder.Reference<Enchantment>> enchantment = enchantments.getHolder(
					ResourceKey.create(Registries.ENCHANTMENT, ResourceLocation.parse(entry.getKey()))
				);
				if (enchantment.isEmpty()) {
					return null;
				}
				return EnchantedBookItem.createForEnchantment(new EnchantmentInstance(enchantment.get(), entry.getValue().getAsInt()));
			}
		}
		return new ItemStack(item.get(), GsonHelper.getAsInt(json, "count", 1));
	}

	/** Loot tables use this as the condition {@code cubism:extra_item_sources}. */
	public record Condition() implements LootItemCondition {
		public static final MapCodec<Condition> CODEC = MapCodec.unit(new Condition());

		@Override
		public LootItemConditionType getType() {
			return CONDITION;
		}

		@Override
		public boolean test(LootContext context) {
			return enabled(context.getLevel());
		}
	}

	public static void register() {
		Registry.register(BuiltInRegistries.LOOT_CONDITION_TYPE, ResourceLocation.fromNamespaceAndPath(CubismMod.MOD_ID, "extra_item_sources"), CONDITION);
	}

	private ExtraItemSources() {
	}
}
