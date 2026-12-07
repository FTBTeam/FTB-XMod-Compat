package dev.ftb.mods.ftbxmodcompat.ftbquests.jei;

import dev.architectury.fluid.FluidStack;
import dev.architectury.injectables.annotations.ExpectPlatform;
import dev.ftb.mods.ftblibrary.util.Lazy;
import dev.ftb.mods.ftbquests.client.ClientQuestFile;
import dev.ftb.mods.ftbquests.registry.ModDataComponents;
import dev.ftb.mods.ftbxmodcompat.FTBXModCompat;
import dev.ftb.mods.ftbxmodcompat.ftbquests.QuestItems;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.ingredients.IIngredientType;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.ingredients.subtypes.ISubtypeInterpreter;
import mezz.jei.api.ingredients.subtypes.UidContext;
import mezz.jei.api.recipe.*;
import mezz.jei.api.registration.IAdvancedRegistration;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.ISubtypeRegistration;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

@JeiPlugin
public class FTBQuestsJEIIntegration implements IModPlugin {
	private static final ResourceLocation UID = ResourceLocation.fromNamespaceAndPath(FTBXModCompat.MOD_ID, "ftbquests_jei");
	public static @Nullable IJeiRuntime runtime;
	private static final Lazy<RecipeIdCache> recipeTypeMap = Lazy.of(FTBQuestsJEIIntegration::computeRecipeIdCache);

	@Override
	public void onRuntimeAvailable(IJeiRuntime r) {
		runtime = FTBXModCompat.isFTBQuestsLoaded ? r : null;
		recipeTypeMap.invalidate();

		if (ClientQuestFile.exists()) {
			ClientQuestFile.INSTANCE.updateLootCrates();
		}
	}

	@Override
	public void onRuntimeUnavailable() {
		runtime = null;
		recipeTypeMap.invalidate();
	}

	@Override
	public ResourceLocation getPluginUid() {
		return UID;
	}

	@Override
	public void registerItemSubtypes(ISubtypeRegistration r) {
		if (FTBXModCompat.isFTBQuestsLoaded) {
			r.registerSubtypeInterpreter(VanillaTypes.ITEM_STACK, QuestItems.lootCrate(),
					new ISubtypeInterpreter<>() {
						@Override
						public Object getSubtypeData(ItemStack ingredient, UidContext context) {
							return ingredient.getOrDefault(ModDataComponents.LOOT_CRATE.get(), "");
						}

						@Override
						public String getLegacyStringSubtypeInfo(ItemStack ingredient, UidContext context) {
							return "";
						}
					});
		}
	}

	@Override
	public void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {
		if (FTBXModCompat.isFTBQuestsLoaded) {
			registration.addRecipeCatalysts(JEIRecipeTypes.QUEST, QuestItems.questBook());
			registration.addRecipeCatalysts(JEIRecipeTypes.LOOT_CRATE, QuestItems.lootCrate());
		}
	}

	@Override
	public void registerCategories(IRecipeCategoryRegistration r) {
		if (FTBXModCompat.isFTBQuestsLoaded) {
			r.addRecipeCategories(new QuestCategory(r.getJeiHelpers().getGuiHelper()));
			r.addRecipeCategories(new LootCrateCategory(r.getJeiHelpers().getGuiHelper()));
		}
	}

	@Override
	public void registerAdvanced(IAdvancedRegistration registration) {
		if (FTBXModCompat.isFTBQuestsLoaded) {
			registration.addTypedRecipeManagerPlugin(JEIRecipeTypes.QUEST, QuestRecipeManagerPlugin.INSTANCE);
			registration.addTypedRecipeManagerPlugin(JEIRecipeTypes.LOOT_CRATE, LootCrateRecipeManagerPlugin.INSTANCE);
		}
	}

	public static void showRecipes(ItemStack stack) {
		if (runtime != null) {
			runtime.getIngredientManager().createTypedIngredient(VanillaTypes.ITEM_STACK, stack, false)
					.ifPresent(ingredient -> runtime.getRecipesGui().show(
							runtime.getJeiHelpers().getFocusFactory().createFocus(RecipeIngredientRole.OUTPUT, ingredient)
					));
		}
	}

	public static void showRecipes(FluidStack fluidStack) {
		if (runtime != null) {
			fluidIngredientType(fluidStack).asTypedIngredient().ifPresent(ingredient ->
					runtime.getRecipesGui().show(runtime.getJeiHelpers().getFocusFactory().createFocus(RecipeIngredientRole.OUTPUT, ingredient)
					));
		}
	}

	@ExpectPlatform
	public static IngredientInfo<FluidStack> fluidIngredientType(@SuppressWarnings("unused") FluidStack fluidStack) {
		throw new AssertionError();
	}

	private static <V> boolean showRecipesOfType(V ingredient, IIngredientType<V> ingredientType, ResourceLocation recipeTypeId, @Nullable ResourceLocation recipeId) {
		IJeiRuntime runtime = FTBQuestsJEIIntegration.runtime;
		if (runtime == null) return false;

		IRecipeManager rm = runtime.getRecipeManager();
		IFocusFactory ff = runtime.getJeiHelpers().getFocusFactory();
		IFocus<V> focus = ff.createFocus(RecipeIngredientRole.OUTPUT, ingredientType, ingredient);

		return rm.getRecipeType(recipeTypeId).map(type -> show(rm, focus, type, recipeId)).orElse(false);
	}

	private static <T, S> boolean show(IRecipeManager rm, IFocus<S> focus, RecipeType<T> type, @Nullable ResourceLocation recipeId) {
		assert FTBQuestsJEIIntegration.runtime != null;

		var category = rm.getRecipeCategory(type);
		var recipes = rm.createRecipeLookup(type)
				.limitFocus(List.of(focus))
				.get()
				.filter(recipe -> recipeId == null || recipeId.equals(category.getRegistryName(recipe)))
				.toList();

		if (!recipes.isEmpty()) {
			FTBQuestsJEIIntegration.runtime.getRecipesGui().showRecipes(category, recipes, List.of(focus));
			return true;
		}
		return false;
	}

	private static RecipeIdCache computeRecipeIdCache() {
		var runtime = FTBQuestsJEIIntegration.runtime;
		RecipeIdCache cache = new RecipeIdCache(new HashSet<>());

		if (runtime != null) {
			IRecipeManager rm = runtime.getRecipeManager();
			rm.createRecipeCategoryLookup().get().forEach(cat -> {
						cache.typeIds.add(cat.getRecipeType().getUid());
					}
			);
		}

		return cache;
	}

	public static RecipeIdCache getRecipeIdCache() {
		return recipeTypeMap.get();
	}

	public record RecipeIdCache(Set<ResourceLocation> typeIds) {
	}

	// platform-independent ingredient info
	public record IngredientInfo<V>(V ingredient, IIngredientType<V> ingredientType) {
		public static IngredientInfo<ItemStack> itemStack(ItemStack stack) {
			return new IngredientInfo<>(stack, VanillaTypes.ITEM_STACK);
		}

		public static IngredientInfo<FluidStack> fluidStack(FluidStack stack) {
			return FTBQuestsJEIIntegration.fluidIngredientType(stack);
		}

		public boolean show(@Nullable ResourceLocation recipeType, @Nullable ResourceLocation recipeId) {
			assert runtime != null;
			if (recipeType == null) {
				asTypedIngredient().ifPresent(typed -> runtime.getRecipesGui().show(
						runtime.getJeiHelpers().getFocusFactory().createFocus(RecipeIngredientRole.OUTPUT, typed)
				));
				return true;
			} else {
				return showRecipesOfType(ingredient, ingredientType, recipeType, recipeId);
			}
		}

		public Optional<ITypedIngredient<V>> asTypedIngredient() {
			assert runtime != null;
			return runtime.getIngredientManager().createTypedIngredient(ingredientType, ingredient, false);
		}
	}
}
