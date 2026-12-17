package com.lowdragmc.mbd2

import com.google.gson.JsonParser
import com.lowdragmc.mbd2.api.recipe.MBDRecipe
import com.lowdragmc.mbd2.api.recipe.MBDRecipeSerializer
import com.lowdragmc.mbd2.api.recipe.RecipeLogic
import com.lowdragmc.mbd2.api.recipe.RecipeLogic.Status
import io.netty.buffer.Unpooled
import java.io.ByteArrayOutputStream
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.nbt.NbtIo
import net.minecraft.nbt.Tag
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.resources.ResourceLocation

fun checkStructure() {
    val id = MBD2.id("p3_frame")
    val iron = """{"x":0,"y":0,"z":1,"block":"minecraft:iron_block"}"""
    val cap = """{"x":0,"y":1,"z":1,"block":"minecraft:glass"}"""
    fun parse(parts: String? = null) = MBDRecipe.parse(id, JsonParser.parseString("""{"type":"mbd2:p3_frame",
        "inputs":{"item":"minecraft:cobblestone","count":2},"outputs":{"item":"minecraft:gravel"},
        "duration":200${if (parts == null) "" else ",\"structure\":[$parts]"}}""").asJsonObject)
    val recipe = parse("$iron,$cap")
    val standalone = RecipeLogic { _, _ -> }
    standalone.serverTick(recipe, true, true) { error("Settled without a structure") }
    check(standalone.progress == 0 && standalone.status == Status.INCOMPLETE) { "Missing structure started a job" }
    check(recipe != parse()) { "Structure missing from recipe identity" }
    check(recipe != parse(iron))
    check(recipe == parse("$cap,$iron"))
    check(runCatching { parse("") }.isFailure)
    check(runCatching { parse("$iron,$iron") }.isFailure)
    check(runCatching { parse(iron.replace("1", "0")) }.isFailure)
    check(runCatching { parse(iron.replace("1", "0.5")) }.isFailure)
    check(!parse().save().contains("structure"))
    val ser = MBDRecipeSerializer(id)
    val buf = FriendlyByteBuf(Unpooled.buffer())
    try {
        ser.toNetwork(buf, recipe)
        check(ser.fromNetwork(id, buf) == recipe && buf.readableBytes() == 0)
    } finally {
        buf.release()
    }
    println("Structure: identity, unordered offsets, invalid parts, legacy NBT and network round trip passed")
}

fun checkFrame(recipe: MBDRecipe) {
    val pattern = checkNotNull(recipe.structure())
    val origin = BlockPos(-16, 70, 15)
    val iron = ResourceLocation.parse("minecraft:iron_block")
    val glass = ResourceLocation.parse("minecraft:glass")
    val bricks = ResourceLocation.parse("minecraft:bricks")
    val air = ResourceLocation.parse("minecraft:air")
    for (facing in Direction.Plane.HORIZONTAL) {
        val back = origin.relative(facing.opposite)
        val side = back.relative(facing.clockWise)
        val cells = mutableMapOf(back to iron, back.above() to glass, side to bricks)
        check(pattern.matches(origin, facing, cells::get))
        check(!pattern.matches(origin, facing.opposite, cells::get))
        for ((pos, block) in cells.toMap()) {
            cells[pos] = air
            check(!pattern.matches(origin, facing, cells::get))
            cells[pos] = if (block == glass) iron else glass
            check(!pattern.matches(origin, facing, cells::get))
            cells.remove(pos)
            check(!pattern.matches(origin, facing, cells::get))
            cells[pos] = block
        }
    }
    val rear = origin.south()
    val cells = mutableMapOf(rear to iron, rear.east() to bricks)
    fun logic() = RecipeLogic({ _, _ -> }, { it.matches(origin, Direction.NORTH, cells::get) })
    val reloaded = MBDRecipe.load(recipe.save())
    for (batches in 1..2) for (pause in 1 until recipe.duration()) {
        var job = logic()
        var stock = batches * recipe.inputCount()
        var made = 0
        fun tick() {
            val match = if (stock >= recipe.inputCount()) reloaded else null
            job.serverTick(match, true, true) {
                check(match != null && cells[rear.above()] == glass)
                stock -= match.inputCount()
                made += match.outputCount()
            }
        }
        cells.remove(rear.above())
        tick()
        cells[rear.above()] = bricks
        tick()
        check(job.status == Status.INCOMPLETE && job.progress == 0 && made == 0)
        cells[rear.above()] = glass
        repeat(batches) { batch ->
            repeat(pause) { tick() }
            check(job.status == Status.WORKING && job.progress == pause)
            cells[rear.above()] = air
            tick()
            val bytes = ByteArrayOutputStream().also { NbtIo.writeCompressed(job.save(), it) }.toByteArray()
            job = logic().also { it.load(NbtIo.readCompressed(bytes.inputStream())) }
            check(job.status == Status.INCOMPLETE && job.progress == pause && job.lastRecipe == recipe)
            cells.remove(rear.above())
            repeat(recipe.duration() + 1) { tick() }
            check(job.progress == pause && made == batch && stock == 2 * (batches - batch))
            cells[rear.above()] = glass
            repeat(recipe.duration() - pause - 1) { tick() }
            check(job.progress == recipe.duration() - 1 && made == batch)
            tick()
            check(job.status == Status.IDLE && job.progress == 0 && made == batch + 1)
        }
        repeat(recipe.duration()) { tick() }
        check(stock == 0 && made == batches)
    }
    val gate = logic()
    fun step(current: MBDRecipe?, status: Status, progress: Int, rpm: Float = 0f, on: Boolean = true, room: Boolean = true) {
        gate.serverTick(current, on, room, rpm) { error("Unexpected settlement") }
        check(gate.status == status && gate.progress == progress)
    }
    val drive = MBDRecipe.load(recipe.save().apply { putInt("minRPM", 8) })
    step(drive, Status.WORKING, 1, -8f)
    cells.remove(rear)
    step(drive, Status.INCOMPLETE, 1, 8f)
    gate.serverTick(drive, { error("Redstone query reached unloaded neighbours") }, true, 8f) { error("Settled") }
    step(drive, Status.INCOMPLETE, 1, on = false)
    cells[rear] = iron
    step(drive, Status.SUSPEND, 1, on = false)
    step(drive, Status.NO_POWER, 1)
    step(drive, Status.WAITING, 1, 8f, room = false)
    step(drive, Status.WORKING, 2, 8f)
    cells.remove(rear)
    step(drive, Status.INCOMPLETE, 2)
    step(null, Status.IDLE, 0)
    step(drive, Status.INCOMPLETE, 0, 8f)
    cells[rear] = iron
    step(recipe, Status.WORKING, 1)
    cells.remove(rear)
    step(reloaded, Status.INCOMPLETE, 1)
    val changed = MBDRecipe.load(recipe.save().apply {
        getList("structure", Tag.TAG_COMPOUND.toInt()).getCompound(0).putString("block", "minecraft:stone")
    })
    step(changed, Status.INCOMPLETE, 0)
    val basic = MBDRecipe.load(recipe.save().apply { remove("structure") })
    step(basic, Status.WORKING, 1)
    println("Frame script: four orientations; each part missing/wrong/unavailable; 1 and 2 batches at all ${recipe.duration() - 1} pause points, compressed restarts, material balance, removal, recipe change and combined gates passed")
}
