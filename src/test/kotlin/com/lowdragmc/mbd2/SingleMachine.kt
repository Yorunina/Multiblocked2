package com.lowdragmc.mbd2

import com.lowdragmc.mbd2.common.machine.definition.MBDMachineDefinition
import com.lowdragmc.mbd2.common.machine.definition.config.MachineState
import net.minecraft.core.HolderLookup
import net.minecraft.nbt.TagParser
import java.util.stream.Stream

fun checkSingleMachine() {
    val lookup = HolderLookup.Provider.create(Stream.empty())
    val project = TagParser.parseTag("""{data:{definition:{id:"mbd2:other",blockProperties:{destroyTime:3.5f},
        itemProperties:{maxStackSize:16},recipeLogicSettings:{enable:1b,recipeType:"mbd2:press",consumeInputsAfterWorking:1b}}}}""")
    val definition = MBDMachineDefinition.createDefault().loadProductiveTag(lookup, project)
    check(definition.id() == MBD2.id("other"))
    check(definition.blockProperties().destroyTime() == 3.5f && definition.itemProperties().maxStackSize() == 16)
    check(definition.recipeLogicSettings().recipeType() == MBD2.id("press"))
    check(definition.getState("waiting").parent === definition.getState("working"))
    // Plain JVM has only the primitive accessors registered in StateMachineRoundTrip, not renderer or shape codecs.
    val source = MBDMachineDefinition.builder().rootState(MachineState.baseBuilder()
        .child("working") { it.child("waiting") }.child("suspend").build()).build()
    source.getState("working").renderingRadius(42)
    val data = project.getCompound("data").getCompound("definition")
    data.put("stateMachine", source.stateMachine().serializeNBT(lookup))
    val restored = MBDMachineDefinition.createDefault().loadProductiveTag(lookup, project)
    check(restored.getState("working").renderingRadius() == 42)
    data.getCompound("recipeLogicSettings").putBoolean("enable", false)
    restored.loadProductiveTag(lookup, project)
    check(!restored.recipeLogicSettings().enable()) { "Disabled project retained earlier recipe settings" }
    data.getCompound("itemProperties").putInt("maxStackSize", 0)
    check(runCatching { MBDMachineDefinition.createDefault().loadProductiveTag(lookup, project) }.isFailure)
    println("Single machine passed: project ID, properties, recipe binding, state tree restore, invalid stack size")
    MBDMachineDefinition::class.java.getMethod("onRegistry", net.minecraftforge.registries.RegisterEvent::class.java)
    val loader = MBD2::class.java.classLoader
    fun type(name: String) = Class.forName("com.lowdragmc.mbd2.common.$name", false, loader)
    check(net.minecraft.world.level.block.EntityBlock::class.java.isAssignableFrom(type("block.MBDMachineBlock")))
    check(net.minecraft.world.item.BlockItem::class.java.isAssignableFrom(type("item.MBDMachineItem")))
    check(net.minecraft.world.level.block.entity.BlockEntity::class.java.isAssignableFrom(type("blockentity.MachineBlockEntity")))
    val fixture = MBD2::class.java.getResourceAsStream("/mbd2/single_machine.snbt")
    check((fixture != null) == java.lang.Boolean.getBoolean("expectProbe"))
    fixture?.bufferedReader()?.use { reader ->
        val probe = MBDMachineDefinition.createDefault().loadProductiveTag(lookup, TagParser.parseTag(reader.readText()))
        check(probe.id() == MBD2.id("p2_press"))
        check(MBD2::class.java.getResource("/assets/mbd2/blockstates/p2_press.json") != null)
    }
    val block = type("block.MBDMachineBlock")
    val be = type("blockentity.MachineBlockEntity")
    check(block.declaredMethods.any { it.name == "getTicker" })
    val menuType = com.lowdragmc.lowdraglib2.gui.factory.BlockUIMenuType.BlockUI::class.java
    check(menuType.isAssignableFrom(block)) { "Machine is not a LDLib2 block menu" }
    check(block.declaredMethods.any { it.name == "use" && it.returnType == net.minecraft.world.InteractionResult::class.java })
    check(block.declaredMethods.any { it.name == "createUIHolder" }) { "Default block-type check cannot distinguish replacements" }
    println("Machine menu entry: BlockUI, Forge use, per-open holder")
    check(be.declaredMethods.map { it.name }.containsAll(listOf("load", "saveAdditional", "getCapability", "invalidateCaps", "reviveCaps")))
    // Vanilla defaults send an empty chunk tag and no live BE packet, even when LIT changes.
    check(be.getMethod("getUpdateTag").declaringClass == be) { "Missing initial machine chunk snapshot" }
    val packet = be.getMethod("getUpdatePacket")
    check(packet.declaringClass == be && packet.returnType == net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket::class.java) {
        "Missing live machine BE packet"
    }
    val side = be.getMethod("ioForSide", net.minecraft.core.Direction::class.java)
    for (direction in net.minecraft.core.Direction.entries) {
        val io = if (direction == net.minecraft.core.Direction.DOWN) "OUT" else "IN"
        check(side.invoke(null, direction).toString() == io)
    }
    check(!net.minecraftforge.items.IItemHandlerModifiable::class.java.isAssignableFrom(type("trait.item.ItemHandlerWrapper")))
    println("Forge registration signatures passed; isolated probe resources: ${fixture != null}")
}
