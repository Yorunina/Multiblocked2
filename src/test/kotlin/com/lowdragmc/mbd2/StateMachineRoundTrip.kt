package com.lowdragmc.mbd2

import com.lowdragmc.lowdraglib2.compat.network.ByteBufCodecs
import com.lowdragmc.lowdraglib2.syncdata.AccessorRegistries
import com.lowdragmc.lowdraglib2.syncdata.accessor.direct.PrimitiveAccessor
import com.lowdragmc.lowdraglib2.syncdata.accessor.readonly.INBTSerializableReadOnlyAccessor
import com.lowdragmc.mbd2.common.machine.definition.config.MachineState
import com.lowdragmc.mbd2.common.machine.definition.config.StateMachine
import com.mojang.serialization.Codec
import net.minecraft.core.HolderLookup
import net.minecraft.nbt.NbtIo
import java.io.ByteArrayOutputStream
import java.util.stream.Stream

fun checkStateMachineRoundTrip() {
    // Register only LDLib2's real accessors used here; full init requires game registries.
    AccessorRegistries.registerAccessor(PrimitiveAccessor.of(Codec.INT, ByteBufCodecs.VAR_INT,
        Int::class.java, Int::class.javaObjectType))
    AccessorRegistries.registerAccessor(PrimitiveAccessor.of(Codec.BOOL, ByteBufCodecs.BOOL,
        Boolean::class.java, Boolean::class.javaObjectType))
    AccessorRegistries.registerAccessor(INBTSerializableReadOnlyAccessor())

    val lookup = HolderLookup.Provider.create(Stream.empty())
    val source = StateMachine(MachineState.baseBuilder()
        .child("working") { it.lightLevel(12).child("waiting") }
        .child("cooling") { it.lightLevel(3) }
        .build())
    source.rootState.renderingRadius(93)
    source.rootState.isGlobalVisible(true)
    val encoded = source.serializeNBT(lookup)
    val bytes = ByteArrayOutputStream().also { NbtIo.writeCompressed(encoded, it) }.toByteArray()
    val saved = NbtIo.readCompressed(bytes.inputStream())
    check(saved.getCompound("root").getString("name") == "base")

    val target = StateMachine(StateMachine.createDefault { MachineState.baseBuilder() })
    check(target.hasState("suspend") && target.hasState("waiting"))
    val oldWorking = target.getState("working")
    val oldWaiting = target.getState("waiting")
    repeat(3) {
        target.rootState.addChild("transient")
        target.deserializeNBT(lookup, saved)
        val root = target.rootState
        val working = target.getState("working")
        val waiting = target.getState("waiting")
        check(!target.hasState("transient"))
        check(root.renderingRadius() == 93 && root.isGlobalVisible())
        check(root.children.map { it.name } == listOf("working", "cooling"))
        check(working.children.single() === waiting && waiting.parent === working)
        check(waiting.dimension == 2 && waiting.lightLevel == 12)
        check(target.getState("cooling").lightLevel == 3)
        check(!target.hasState("suspend") && target.getState("suspend") === root)
        check(target.serializeNBT(lookup) == encoded)
    }
    oldWaiting.addChild("ghost")
    check(!target.hasState("ghost")) { "Detached subtree polluted the reloaded state index" }
    check(oldWorking.parent == null && oldWorking.dimension == 0 && oldWaiting.dimension == 1)

    val empty = StateMachine(MachineState.baseBuilder().build()).serializeNBT(lookup)
    target.deserializeNBT(lookup, empty)
    check(target.rootState.children.isEmpty() && target.rootState.renderingRadius() == 64)
    check(!target.rootState.isGlobalVisible() && !target.hasState("working"))
    check(!target.hasState("waiting") && !target.hasState("cooling"))
    check(target.serializeNBT(lookup) == empty)
    println("StateMachine passed: compressed NBT, custom light and radius, inheritance, 3 reloads, detached nodes, empty reset")
}
