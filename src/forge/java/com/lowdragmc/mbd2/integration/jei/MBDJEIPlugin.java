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
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.TreeMap;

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
        if (tool != null) {
            result.removeIf(in -> in.slot() == tool.slot());
            result.add(tool);
        }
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
        final IDrawable icon, arrow, progress;

        Category(MBDMachineDefinition machine, IGuiHelper gui) {
            this.machine = machine;
            type = new RecipeType<>(machine.id(), MBDRecipe.class);
            icon = gui.createDrawableItemLike(machine.item());
            arrow = gui.getRecipeArrow();
            progress = gui.createAnimatedRecipeArrow(50);
        }

        @Override public RecipeType<MBDRecipe> getRecipeType() { return type; }
        @Override public Component getTitle() { return machine.item().getDescription(); }
        @Override public IDrawable getIcon() { return icon; }
        @Override public int getWidth() { return 160; }
        @Override public int getHeight() { return 113; }
        @Override public ResourceLocation getRegistryName(MBDRecipe recipe) { return recipe.id(); }

        private void preview(IRecipeLayoutBuilder builder, MBDRecipe recipe, int x, int y, List<ResourceLocation> items, String key) {
            var tool = machine.jeiTools().get(recipe.id());
            var stacks = items.stream().map(id -> tool != null && id.equals(tool.item()) && tool.nbt() != null
                    ? tool.stack() : ForgeRegistries.ITEMS.getValue(id).getDefaultInstance()).toList();
            builder.addSlot(RecipeIngredientRole.RENDER_ONLY, x, y).setStandardSlotBackground().addItemStacks(stacks)
                    .addRichTooltipCallback((view, tooltip) -> I18n.get(key).lines().forEach(line -> tooltip.add(Component.literal(line))));
        }

        private void icons(IRecipeLayoutBuilder builder, MBDRecipe recipe, int y, List<ResourceLocation> items, String key) {
            for (int i = 0; i < items.size(); i++) {
                preview(builder, recipe, 6 + i * 20, y, List.of(items.get(i)), key);
            }
        }

        private static void indicator(IRecipeLayoutBuilder builder, int x, List<ItemStack> stacks, String key) {
            builder.addSlot(RecipeIngredientRole.RENDER_ONLY, x, 35).addItemStacks(stacks)
                    .addRichTooltipCallback((view, tooltip) -> tooltip.add(Component.translatable(key)));
        }

        @Override
        public void setRecipe(IRecipeLayoutBuilder builder, MBDRecipe recipe, IFocusGroup focuses) {
            for (var in : displayInputs(machine, recipe)) {
                var slot = builder.addInputSlot(6 + in.slot() * 24, 5).setStandardSlotBackground();
                if (in.tag()) slot.addIngredients(Ingredient.of(TagKey.create(Registries.ITEM, in.item())));
                else slot.addItemStack(in.stack());
                slot.addRichTooltipCallback((view, tooltip) -> {
                    tooltip.add(Component.translatable("mbd2.jei.slot", in.slot() + 1));
                    if (!in.consume()) tooltip.add(Component.translatable("mbd2.jei.keep"));
                });
            }
            int x = 114;
            for (var out : recipe.outputs()) {
                builder.addOutputSlot(x, 5).setOutputSlotBackground().addItemStack(out.stack());
                x += 22;
            }
            indicator(builder, 4, List.of(new ItemStack(Items.CLOCK)), "mbd2.jei.time");
            if (recipe.minRPM() > 0) {
                var gauge = ForgeRegistries.ITEMS.getValue(ResourceLocation.parse("create:speedometer"));
                if (gauge != null) indicator(builder, 49, List.of(new ItemStack(gauge)), "mbd2.jei.speed");
            }
            if (recipe.structure() != null) {
                var counts = new TreeMap<ResourceLocation, Integer>();
                recipe.structure().blocks().values().forEach(id -> counts.merge(id, 1, Integer::sum));
                var parts = counts.entrySet().stream().map(e -> new ItemStack(ForgeRegistries.BLOCKS.getValue(e.getKey()), e.getValue()))
                        .filter(stack -> !stack.isEmpty()).toList();
                if (!parts.isEmpty()) indicator(builder, 113, parts, "mbd2.jei.parts");
            }
            var guide = machine.jeiGuides().get(recipe.id());
            if (guide == null) return;
            String key = recipe.id().toLanguageKey("recipe");
            icons(builder, recipe, 59, guide.primary(), key);
            icons(builder, recipe, 87, guide.detail(), key + ".detail");
            if (!guide.inputExamples().isEmpty()) preview(builder, recipe, 6, 5, guide.inputExamples(), "mbd2.jei.example");
            if (!guide.resultExamples().isEmpty()) preview(builder, recipe, 114, 5, guide.resultExamples(), "mbd2.jei.example");
        }

        private static void hint(GuiGraphics graphics, String key, int y, int accent, int icons) {
            var font = Minecraft.getInstance().font;
            graphics.fill(1, y, 159, y + 25, 0x21000000);
            graphics.fill(1, y, 3, y + 25, accent);
            int x = 7 + icons * 20;
            var label = Component.translatable(I18n.exists(key + ".short") ? key + ".short" : key);
            var lines = font.split(label, 157 - x);
            for (int i = 0; i < Math.min(2, lines.size()); i++) {
                graphics.drawString(font, lines.get(i), x, y + (lines.size() == 1 ? 8 : 3) + i * 10,
                        i == 0 ? accent : 0xff393939, false);
            }
        }

        @Override
        public void draw(MBDRecipe recipe, IRecipeSlotsView slots, GuiGraphics graphics, double mx, double my) {
            var font = Minecraft.getInstance().font;
            var guide = machine.jeiGuides().get(recipe.id());
            arrow.draw(graphics, 79, 5);
            progress.draw(graphics, 79, 5);
            for (var in : displayInputs(machine, recipe)) {
                graphics.drawCenteredString(font, in.consume() ? Integer.toString(in.slot() + 1) :
                        Component.translatable("mbd2.jei.retain").getString(), 14 + 24 * in.slot(), 24,
                        in.consume() ? 0xffffffff : 0xff97ffae);
            }
            if (guide != null && !guide.inputExamples().isEmpty()) {
                graphics.drawCenteredString(font, Component.translatable("mbd2.jei.sample"), 14, 24, 0xffffe193);
            }
            if (recipe.outputs().isEmpty()) {
                if (guide != null && !guide.resultExamples().isEmpty()) {
                    graphics.drawCenteredString(font, Component.translatable("mbd2.jei.sample"), 122, 24, 0xffffe193);
                } else graphics.drawString(font, Component.translatable("mbd2.jei.effect"), 109, 9, 0x404040, false);
            }
            String time = recipe.duration() % 20 == 0 ? recipe.duration() / 20 + "s" : recipe.duration() + "t";
            graphics.drawString(font, time, 22, 39, 0x404040, false);
            if (recipe.minRPM() > 0) graphics.drawString(font, "≥" + recipe.minRPM() + " RPM", 66, 39, 0x404040, false);
            if (recipe.structure() != null) graphics.drawString(font, Component.translatable("mbd2.jei.frame"), 130, 39, 0x764517, false);
            String key = recipe.id().toLanguageKey("recipe");
            if (guide != null) {
                hint(graphics, key, 55, 0xff215765, guide.primary().size());
                hint(graphics, key + ".detail", 83, 0xff794019, guide.detail().size());
            } else if (I18n.exists(key)) {
                graphics.drawWordWrap(font, Component.translatable(key), 4, 55, getWidth() - 8, 0x404040);
            }
        }
    }
}
