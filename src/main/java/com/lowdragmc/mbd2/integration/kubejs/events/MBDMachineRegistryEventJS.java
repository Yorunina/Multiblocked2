package com.lowdragmc.mbd2.integration.kubejs.events;

import com.lowdragmc.mbd2.common.machine.definition.MBDMachineDefinition;
import com.lowdragmc.mbd2.integration.create.machine.CreateKineticMachineDefinition;
import dev.latvian.mods.kubejs.event.StartupEventJS;
import net.minecraft.resources.ResourceLocation;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class MBDMachineRegistryEventJS extends StartupEventJS {
    private final Map<ResourceLocation, MBDMachineDefinition.Builder> machineBuilders = new LinkedHashMap<>();

    public MBDMachineDefinition.Builder create(String machineType, String machineID) {
        if (!machineID.matches("mbd2:[a-z0-9_][a-z0-9_-]*")) throw new IllegalArgumentException("Invalid machine id: " + machineID);
        var id = ResourceLocation.parse(machineID);
        MBDMachineDefinition.Builder builder = switch (machineType) {
            case "single" -> MBDMachineDefinition.builder();
            case "source" -> MBDMachineDefinition.builder().source(true);
            case "kinetic" -> new CreateKineticMachineDefinition.Builder();
            default -> throw new IllegalArgumentException("Unknown machine type: " + machineType);
        };
        builder.id(id);
        if (machineBuilders.putIfAbsent(id, builder) != null) throw new IllegalArgumentException("Duplicate machine: " + id);
        return builder;
    }

    public List<MBDMachineDefinition> buildDefinitions() {
        return machineBuilders.entrySet().stream().map(entry -> {
            var id = entry.getKey();
            return entry.getValue().id(id)
                    .recipeLogicSettings(new MBDMachineDefinition.ConfigRecipeLogicSettings(true, id, true)).build();
        }).toList();
    }

}
