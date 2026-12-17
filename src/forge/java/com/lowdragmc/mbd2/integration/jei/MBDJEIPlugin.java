package com.lowdragmc.mbd2.integration.jei;

import com.lowdragmc.mbd2.MBD2;
import com.lowdragmc.mbd2.api.recipe.MBDRecipe;
import com.lowdragmc.mbd2.api.recipe.RecipeItem;
import com.lowdragmc.mbd2.common.block.MBDMachineBlock;
import com.lowdragmc.mbd2.common.machine.definition.MBDMachineDefinition;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@JeiPlugin
public final class MBDJEIPlugin implements IModPlugin {
    private final List<Category> categories = new ArrayList<>();

    @Override public ResourceLocation getPluginUid() { return MBD2.id("jei_plugin"); }

    @Override
    public void registerCategories(IRecipeCategoryRegistration registration) {
        categories.clear();
        for (var block : ForgeRegistries.BLOCKS) {
            if (!(block instanceof MBDMachineBlock machine) || !machine.getDefinition().jei()) continue;
            var category = new Category(machine.getDefinition(), registration.getJeiHelpers().getGuiHelper());
            categories.add(category);
            registration.addRecipeCategories(category);
        }
    }

    static List<MBDRecipe> visible(ResourceLocation id, List<MBDRecipe> recipes) {
        return recipes.stream().filter(r -> id.equals(r.recipeType()) && r.showInJei())
                .sorted(Comparator.comparing(MBDRecipe::id)).toList();
    }

    static List<RecipeItem> displayInputs(MBDMachineDefinition machine, MBDRecipe recipe) {
        var result = new ArrayList<>(recipe.inputs());
        var tool = machine.jeiTools().get(recipe.id());
        if (tool != null) result.add(tool);
        result.sort(Comparator.comparingInt(RecipeItem::slot));
        return result;
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        for (var c : categories) {
            var recipes = level.getRecipeManager().getAllRecipesFor(c.machine.recipeType());
            registration.addRecipes(c.type, visible(c.machine.id(), recipes));
        }
    }

    @Override
    public void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {
        for (var c : categories) registration.addRecipeCatalyst(c.machine.item(), c.type);
    }

    private static final class Category implements IRecipeCategory<MBDRecipe> {
        final MBDMachineDefinition machine;
        final RecipeType<MBDRecipe> type;
        final IDrawable icon, arrow;

        Category(MBDMachineDefinition machine, IGuiHelper gui) {
            this.machine = machine;
            type = new RecipeType<>(machine.id(), MBDRecipe.class);
            icon = gui.createDrawableItemLike(machine.item());
            arrow = gui.getRecipeArrow();
        }

        @Override public RecipeType<MBDRecipe> getRecipeType() { return type; }
        @Override public Component getTitle() { return machine.item().getDescription(); }
        @Override public IDrawable getIcon() { return icon; }
        @Override public int getWidth() { return 160; }
        @Override public int getHeight() { return 108; }
        @Override public ResourceLocation getRegistryName(MBDRecipe recipe) { return recipe.id(); }

        @Override
        public void setRecipe(IRecipeLayoutBuilder builder, MBDRecipe recipe, IFocusGroup focuses) {
            for (var in : displayInputs(machine, recipe)) {
                var slot = builder.addInputSlot(4 + in.slot() * 20, 4).setStandardSlotBackground();
                if (in.tag()) slot.addIngredients(Ingredient.of(TagKey.create(Registries.ITEM, in.item())));
                else slot.addItemStack(in.stack());
                slot.addRichTooltipCallback((view, tooltip) -> {
                    tooltip.add(Component.translatable("mbd2.jei.slot", in.slot() + 1));
                    if (!in.consume()) tooltip.add(Component.translatable("mbd2.jei.keep"));
                });
            }
            int x = 108;
            for (var out : recipe.outputs()) {
                builder.addOutputSlot(x, 4).setStandardSlotBackground().addItemStack(out.stack());
                x += 20;
            }
        }

        @Override
        public void draw(MBDRecipe recipe, IRecipeSlotsView slots, GuiGraphics graphics, double mx, double my) {
            var font = Minecraft.getInstance().font;
            arrow.draw(graphics, 72, 4);
            if (recipe.outputs().isEmpty()) graphics.drawString(font, Component.translatable("mbd2.jei.effect"), 103, 9, 0x404040, false);
            String info = recipe.duration() + " t" + (recipe.minRPM() == 0 ? "" : "   ≥ " + recipe.minRPM() + " RPM");
            graphics.drawString(font, info, 4, 28, 0x404040, false);
            if (recipe.structure() != null) graphics.drawString(font, Component.translatable("mbd2.jei.frame"), 4, 40, 0x404040, false);
            String key = recipe.id().toLanguageKey("recipe");
            if (net.minecraft.client.resources.language.I18n.exists(key)) {
                int y = recipe.structure() == null ? 40 : 52;
                graphics.drawWordWrap(font, Component.translatable(key), 4, y, getWidth() - 8, 0x404040);
            }
        }
    }
}
