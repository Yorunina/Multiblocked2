package com.lowdragmc.mbd2

import com.lowdragmc.mbd2.api.capability.recipe.IO
import com.lowdragmc.mbd2.api.recipe.content.ContentModifier
import com.lowdragmc.mbd2.common.machine.definition.MBDMachineDefinition
import com.lowdragmc.mbd2.common.trait.ConnectedIO
import com.lowdragmc.mbd2.integration.kubejs.MBDKubeJSPlugin
import com.lowdragmc.mbd2.integration.kubejs.events.MBDMachineRegistryEventJS
import dev.latvian.mods.kubejs.event.EventGroup
import dev.latvian.mods.kubejs.script.ScriptType
import dev.latvian.mods.kubejs.util.ClassFilter
import java.nio.file.Path
import net.minecraft.core.Direction
import net.minecraftforge.fml.common.Mod
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext
import net.minecraftforge.fml.loading.FMLPaths

fun main() {
    val entry = MBD2::class.java
    check(entry.getAnnotation(Mod::class.java).value == "mbd2")
    entry.getConstructor(FMLJavaModLoadingContext::class.java)
    check(MBD2.id("machine").toString() == "mbd2:machine")

    FMLPaths.loadAbsolutePaths(Path.of("").toAbsolutePath())
    val filter = ClassFilter()
    filter.deny("com.lowdragmc.")
    MBDKubeJSPlugin().registerClasses(ScriptType.STARTUP, filter)
    check(filter.isAllowed(IO::class.java.name))
    check(filter.isAllowed(ContentModifier::class.java.name))
    check(!filter.isAllowed(entry.name))
    check(filter.isAllowed(MBDMachineDefinition.Builder::class.java.name))
    check(filter.isAllowed(com.lowdragmc.mbd2.common.machine.MachinePanel::class.java.name)) { "Panel builder is not accessible to startup scripts" }
    check(filter.isAllowed(MBDMachineRegistryEventJS::class.java.name))
    check(filter.isAllowed(com.lowdragmc.mbd2.integration.create.machine.CreateKineticMachineDefinition.Builder::class.java.name))
    check(IO.BOTH.support(IO.IN) && IO.BOTH.support(IO.OUT) && !IO.IN.support(IO.OUT))
    check(ContentModifier.of(1.5, 2.0).apply(4).toDouble() == 8.0)

    val sides = ConnectedIO()
    sides.setRightIO(false)
    check(!sides.getConnection(Direction.NORTH, Direction.EAST))
    check(sides.getConnection(Direction.NORTH, Direction.WEST))
    check(!sides.getConnection(Direction.SOUTH, Direction.WEST))
    checkStateMachineRoundTrip()
    checkItemProcessing()
    MBDKubeJSPlugin().registerEvents()
    val machineEvent = EventGroup.getGroups()["MBDRegistryEvents"]?.handlers?.get("machine")
    check(machineEvent != null) { "Missing MBDRegistryEvents.machine startup event" }
    check(machineEvent.scriptTypePredicate.test(ScriptType.STARTUP) && !machineEvent.scriptTypePredicate.test(ScriptType.SERVER))
    checkRotation()
    checkGeneration()
    checkSource()
    checkStructure()
    checkScriptMachines()
    checkRecipeReload()
    checkSingleMachine()
    println("Forge baseline passed: entry signature, id, KubeJS filter, IO, content modifier, side selection")
}
