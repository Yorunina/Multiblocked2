package com.lowdragmc.mbd2.common.machine.definition;

import com.lowdragmc.mbd2.MBD2;
import com.lowdragmc.mbd2.api.capability.recipe.IO;
import com.lowdragmc.mbd2.api.recipe.MBDRecipe;
import com.lowdragmc.mbd2.api.recipe.MBDRecipeSerializer;
import com.lowdragmc.mbd2.api.recipe.RecipeItem;
import com.lowdragmc.mbd2.common.block.MBDMachineBlock;
import com.lowdragmc.mbd2.common.blockentity.MachineBlockEntity;
import com.lowdragmc.mbd2.common.item.MBDMachineItem;
import com.lowdragmc.mbd2.common.machine.MBDMachine;
import com.lowdragmc.mbd2.common.machine.MachinePanel;
import com.lowdragmc.mbd2.common.machine.definition.config.MachineState;
import com.lowdragmc.mbd2.common.machine.definition.config.StateMachine;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import lombok.Getter;
import lombok.Setter;
import lombok.experimental.Accessors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegisterEvent;

/** Forge slice of the upstream single_machine definition. No editor, part or client renderer linkage. */
@Getter
@Accessors(fluent = true)
public class MBDMachineDefinition {
    public record ConfigBlockProperties(float destroyTime, float explosionResistance) {
        public ConfigBlockProperties {
            if (!(destroyTime >= 0 && explosionResistance >= 0)) throw new IllegalArgumentException("Invalid strength");
        }
    }
    public record ConfigItemProperties(int maxStackSize) {
        public ConfigItemProperties {
            if (maxStackSize < 1 || maxStackSize > 64) throw new IllegalArgumentException("Invalid stack size");
        }
    }
    public record ConfigRecipeLogicSettings(boolean enable, ResourceLocation recipeType, boolean consumeInputsAfterWorking) {
        public ConfigRecipeLogicSettings {
            if (enable && !consumeInputsAfterWorking) throw new IllegalArgumentException("Only end-of-work consumption is supported");
        }
    }

    private final boolean source;
    private final boolean namedSlots;
    private final List<String> inputs, outputs;
    private final Map<String, Predicate<ItemStack>> filters;
    private final int tankCapacity;
    private final boolean signal;
    private final boolean jei;
    public record JeiGuide(List<ResourceLocation> primary, List<ResourceLocation> detail, List<ResourceLocation> inputExamples,
                           List<ResourceLocation> resultExamples) {}
    private final Map<ResourceLocation, JeiGuide> jeiGuides;
    private final Map<ResourceLocation, RecipeItem> jeiTools;
    private final boolean noMenu;
    private final boolean noOcclusion;
    private final MachinePanel panel;
    private ResourceLocation id;
    protected final StateMachine<?> stateMachine;
    protected ConfigBlockProperties blockProperties;
    protected ConfigItemProperties itemProperties;
    protected ConfigRecipeLogicSettings recipeLogicSettings;

    protected MBDMachineDefinition(Builder builder) {
        this.source = builder.source;
        namedSlots = builder.namedSlots;
        inputs = builder.inputs;
        outputs = builder.outputs;
        filters = Map.copyOf(builder.filters);
        tankCapacity = builder.tankCapacity;
        signal = builder.signal;
        jei = builder.jei;
        jeiTools = Map.copyOf(builder.jeiTools);
        jeiGuides = Map.copyOf(builder.jeiGuides);
        noMenu = builder.noMenu;
        noOcclusion = builder.noOcclusion;
        panel = builder.panel;
        if (panel != null) panel.validate(inputs, outputs);
        this.id = builder.id;
        this.stateMachine = new StateMachine<>(builder.rootState == null ? createDefaultRootState() : builder.rootState);
        this.blockProperties = builder.blockProperties;
        this.itemProperties = builder.itemProperties;
        this.recipeLogicSettings = builder.recipeLogicSettings;
    }

    public MachineState createDefaultRootState() {
        return StateMachine.createDefault(MachineState::baseBuilder);
    }

    public static Builder builder() {
        return new Builder();
    }

    public static MBDMachineDefinition createDefault() {
        return builder().build();
    }

    /** Project envelope and early properties follow loadProductiveTag; item resolution is deferred to recipes. */
    public MBDMachineDefinition loadProductiveTag(HolderLookup.Provider provider, CompoundTag projectTag) {
        var definitionTag = projectTag.getCompound("data").getCompound("definition");
        id = ResourceLocation.parse(definitionTag.getString("id"));
        if (!MBD2.MOD_ID.equals(id.getNamespace()) || id.getPath().isBlank()) throw new IllegalArgumentException("Invalid machine id " + id);
        var blockTag = definitionTag.getCompound("blockProperties");
        blockProperties = new ConfigBlockProperties(
                blockTag.contains("destroyTime") ? blockTag.getFloat("destroyTime") : blockProperties.destroyTime(),
                blockTag.contains("explosionResistance") ? blockTag.getFloat("explosionResistance") : blockProperties.explosionResistance());
        var itemTag = definitionTag.getCompound("itemProperties");
        if (itemTag.contains("maxStackSize")) itemProperties = new ConfigItemProperties(itemTag.getInt("maxStackSize"));
        if (definitionTag.contains("stateMachine")) stateMachine.deserializeNBT(provider, definitionTag.getCompound("stateMachine"));
        var settings = definitionTag.getCompound("recipeLogicSettings");
        if (!settings.getBoolean("enable")) {
            recipeLogicSettings = new ConfigRecipeLogicSettings(false, MBD2.id("dummy"), true);
        } else {
            recipeLogicSettings = new ConfigRecipeLogicSettings(true, ResourceLocation.parse(settings.getString("recipeType")),
                    settings.getBoolean("consumeInputsAfterWorking"));
            if (!MBD2.MOD_ID.equals(recipeLogicSettings.recipeType().getNamespace()) || recipeLogicSettings.recipeType().getPath().isBlank()) {
                throw new IllegalArgumentException("Invalid recipe type " + recipeLogicSettings.recipeType());
            }
            for (var state : new String[]{"working", "waiting", "suspend"}) {
                if (!stateMachine.hasState(state)) throw new IllegalArgumentException("Missing machine state " + state);
            }
        }
        return this;
    }

    private RecipeType<MBDRecipe> recipeType;
    private Block block;
    private Item item;
    private BlockEntityType<BlockEntity> blockEntityType;

    public void onRegistry(RegisterEvent event) {
        if (source && !net.minecraftforge.fml.ModList.get().isLoaded("ars_nouveau")) throw new IllegalStateException(id + " requires Ars Nouveau");
        if (recipeLogicSettings.enable()) {
            var type = recipeLogicSettings.recipeType();
            event.register(ForgeRegistries.Keys.RECIPE_TYPES, helper -> helper.register(type,
                    recipeType = new RecipeType<>() {
                        @Override public String toString() { return type.toString(); }
                    }));
            event.register(ForgeRegistries.Keys.RECIPE_SERIALIZERS, helper -> helper.register(type, new MBDRecipeSerializer(type, rotationIO(), source, inputs.size(), outputs.size())));
        }
        event.register(ForgeRegistries.Keys.BLOCKS, helper -> helper.register(id, block = createBlock()));
        event.register(ForgeRegistries.Keys.ITEMS, helper -> helper.register(id, item = createItem(block)));
        event.register(ForgeRegistries.Keys.BLOCK_ENTITY_TYPES, helper -> helper.register(id,
                blockEntityType = BlockEntityType.Builder.of(this::createBlockEntity, block).build(null)));
    }

    protected IO rotationIO() {
        return IO.NONE;
    }

    protected BlockBehaviour.Properties properties() {
        var properties = BlockBehaviour.Properties.of();
        if (noOcclusion) properties.noOcclusion();
        return properties
                .strength(blockProperties.destroyTime(), blockProperties.explosionResistance())
                .lightLevel(state -> state.getValue(MBDMachineBlock.LIT) ? 12 : 0);
    }

    public Block createBlock() {
        return new MBDMachineBlock(properties(), this);
    }

    public Item createItem(Block block) {
        return new MBDMachineItem((MBDMachineBlock) block, new Item.Properties().stacksTo(itemProperties.maxStackSize()));
    }

    public BlockEntity createBlockEntity(BlockPos pos, BlockState state) {
        if (source) return com.lowdragmc.mbd2.integration.ars.SourceMachine.create(this, pos, state);
        return new MachineBlockEntity(blockEntityType(), pos, state, this::createMachine);
    }

    public MBDMachine createMachine(BlockEntity blockEntity) {
        return new MBDMachine(blockEntity, this);
    }

    public MachineState getState(String name) {
        return stateMachine.getState(name);
    }

    @Setter
    @Accessors(chain = true, fluent = true)
    public static class Builder {
        private List<String> inputs = List.of("input"), outputs = List.of("output");
        private boolean namedSlots;
        private final Map<String, Predicate<ItemStack>> filters = new HashMap<>();
        protected boolean source;
        private int tankCapacity;
        private boolean signal;
        private boolean jei;
        private final Map<ResourceLocation, RecipeItem> jeiTools = new HashMap<>();
        private final Map<ResourceLocation, JeiGuide> jeiGuides = new HashMap<>();
        private boolean noMenu;
        private boolean noOcclusion;
        private MachinePanel panel;

        public Builder jeiGuide(String recipe, String primary, String detail, String inputExamples, String resultExamples) {
            var first = examples(primary);
            var second = examples(detail);
            if (first.size() > 6 || second.size() > 6) throw new IllegalArgumentException("Too many icons: " + recipe);
            jeiGuides.put(ResourceLocation.parse(recipe), new JeiGuide(first, second, examples(inputExamples), examples(resultExamples)));
            return this;
        }

        private static List<ResourceLocation> examples(String ids) {
            return ids.isBlank() ? List.of() : java.util.Arrays.stream(ids.split(",")).map(ResourceLocation::parse).toList();
        }

        public Builder jeiTool(String recipe, String slot, String item, boolean consume) {
            return jeiInput(recipe, slot, item, 1, consume, null);
        }

        public Builder jeiInput(String recipe, String slot, String item, int count, boolean consume, CompoundTag tag) {
            int index = inputs.indexOf(slot);
            if (index < 0) throw new IllegalArgumentException("Unknown input " + slot);
            var tool = new RecipeItem(ResourceLocation.parse(item), count, index, consume, false, tag, true);
            jeiTools.put(ResourceLocation.parse(recipe), tool);
            return this;
        }
        public MachinePanel panel(int width, int height, String folder, int invX, int invY, String slotTexture) {
            return panel = new MachinePanel(width, height, folder, invX, invY, slotTexture);
        }

        public Builder slots(String in, String out) {
            inputs = in.isBlank() ? List.of() : List.of(in.split(","));
            outputs = out.isBlank() ? List.of() : List.of(out.split(","));
            var names = new java.util.HashSet<String>();
            for (var group : List.of(inputs, outputs)) {
                if (group.size() > 18) throw new IllegalArgumentException("Too many slots");
                for (var name : group) if (name.isBlank() || !names.add(name)) throw new IllegalArgumentException("Invalid slot: " + name);
            }
            namedSlots = true;
            return this;
        }

        public Builder filter(String name, boolean whitelist, String items) {
            if (!inputs.contains(name)) throw new IllegalArgumentException("Unknown input " + name);
            var rules = new java.util.ArrayList<Predicate<ItemStack>>();
            for (String entry : items.split(",")) {
                if (entry.startsWith("#")) {
                    var tag = TagKey.create(Registries.ITEM, ResourceLocation.parse(entry.substring(1)));
                    rules.add(stack -> stack.is(tag));
                } else {
                    var key = ResourceLocation.parse(entry);
                    rules.add(stack -> key.equals(ForgeRegistries.ITEMS.getKey(stack.getItem())));
                }
            }
            filters.put(name, stack -> whitelist == rules.stream().anyMatch(rule -> rule.test(stack)));
            return this;
        }

        public Builder fluidTank(int capacity) {
            if (capacity <= 0) throw new IllegalArgumentException("Invalid capacity");
            tankCapacity = capacity;
            return this;
        }
        protected ResourceLocation id = MBD2.id("dummy");
        protected MachineState rootState;
        protected ConfigBlockProperties blockProperties = new ConfigBlockProperties(1.5f, 6);
        protected ConfigItemProperties itemProperties = new ConfigItemProperties(64);
        protected ConfigRecipeLogicSettings recipeLogicSettings = new ConfigRecipeLogicSettings(false, MBD2.id("dummy"), true);

        public Builder strength(float destroyTime, float explosionResistance) {
            return blockProperties(new ConfigBlockProperties(destroyTime, explosionResistance));
        }

        public Builder maxStackSize(int size) {
            return itemProperties(new ConfigItemProperties(size));
        }

        public MBDMachineDefinition build() {
            return new MBDMachineDefinition(this);
        }
    }
}
