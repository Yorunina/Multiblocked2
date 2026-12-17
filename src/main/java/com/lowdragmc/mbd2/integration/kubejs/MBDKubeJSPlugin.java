package com.lowdragmc.mbd2.integration.kubejs;

import com.google.gson.JsonParser;
import com.lowdragmc.mbd2.common.machine.WorkHooks;
import com.lowdragmc.mbd2.common.machine.MachineWork;
import com.lowdragmc.mbd2.common.machine.MachinePanel;
import com.lowdragmc.mbd2.api.capability.recipe.IO;
import com.lowdragmc.mbd2.api.recipe.content.ContentModifier;
import com.lowdragmc.mbd2.common.machine.definition.MBDMachineDefinition;
import com.lowdragmc.mbd2.integration.create.machine.CreateKineticMachineDefinition;
import com.lowdragmc.mbd2.integration.kubejs.events.MBDMachineRegistryEventJS;
import com.lowdragmc.mbd2.integration.kubejs.events.MBDStartupEvents;
import dev.latvian.mods.kubejs.KubeJSPlugin;
import dev.latvian.mods.kubejs.generator.DataJsonGenerator;
import dev.latvian.mods.kubejs.script.BindingsEvent;
import dev.latvian.mods.kubejs.script.ScriptType;
import dev.latvian.mods.kubejs.util.ClassFilter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.shapes.Shapes;

import java.util.List;

public class MBDKubeJSPlugin extends KubeJSPlugin {
    private static List<ResourceLocation> machineIds = List.of();

    @Override
    public void registerEvents() {
        MBDStartupEvents.REGISTRY_EVENTS.register();
    }

    public static List<MBDMachineDefinition> collectMachines() {
        var event = new MBDMachineRegistryEventJS();
        MBDStartupEvents.MACHINE.post(ScriptType.STARTUP, event);
        var machines = event.buildDefinitions();
        machineIds = machines.stream().map(MBDMachineDefinition::id).toList();
        return machines;
    }

    @Override
    public void generateDataJsons(DataJsonGenerator generator) {
        for (var id : machineIds) {
            generator.json(id.withPrefix("loot_tables/blocks/"), JsonParser.parseString("""
                    {"type":"minecraft:block","pools":[{"rolls":1,
                     "entries":[{"type":"minecraft:item","name":"%s"}],
                     "conditions":[{"condition":"minecraft:survives_explosion"}]}]}
                    """.formatted(id)));
        }
    }

    @Override
    public void registerClasses(ScriptType type, ClassFilter filter) {
        filter.allow(IO.class);
        filter.allow(ContentModifier.class);
        if (type == ScriptType.SERVER) {
            filter.allow(WorkHooks.class);
            filter.allow(WorkHooks.Callback.class);
            filter.allow(MachineWork.class);
        }
        if (type == ScriptType.STARTUP) {
            filter.allow(MBDMachineRegistryEventJS.class);
            filter.allow(MBDMachineDefinition.Builder.class);
            filter.allow(MachinePanel.class);
            filter.allow(CreateKineticMachineDefinition.Builder.class);
        }
    }

    @Override
    public void registerBindings(BindingsEvent bindings) {
        if (bindings.getType() == ScriptType.SERVER) bindings.add("MBDWork", WorkHooks.reload());
        bindings.add("Shapes", Shapes.class);
    }
}
