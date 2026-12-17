package com.lowdragmc.mbd2

import com.lowdragmc.mbd2.api.recipe.MBDRecipe
import com.lowdragmc.mbd2.api.recipe.RecipeLogic
import net.minecraft.resources.ResourceLocation
import net.minecraft.util.GsonHelper

fun checkSource() {
    for ((start, rate, duration) in listOf(Triple(250,8,600), Triple(1000,16,1200), Triple(1000,8,200))) {
        val job = MBDRecipe.parse(ResourceLocation.parse("mbd2:test"), GsonHelper.parse("""{
          "type":"mbd2:p3_source", "duration":$duration, "sourceStart":$start, "sourcePerTick":$rate,
          "inputs":{"item":"minecraft:coal"},"outputs":{"item":"minecraft:diamond"}}"""))
        var work = RecipeLogic { _,_ -> }
        var finished = 0
        fun step() = work.serverTick(job, true, true) { finished++ }
        step()
        check(work.progress == 0 && work.status.name == "NO_SOURCE") { "empty source advanced: ${work.progress}" }
        val total = start + rate * duration
        var supply = total - 1
        var transfers = 0
        while (supply > 0) {
            val send = minOf(supply, RecipeLogic.SOURCE_CAPACITY - work.source)
            check(send > 0)
            transfers++
            work.addSource(send)
            supply -= send
            work.serverTick(job,false,true) { error("paused") }
            work.serverTick(job,true,false) { error("blocked") }
            while (work.source >= rate + if (work.progress == 0) start else 0) {
                step()
                check(total - 1 - supply - work.source == start + work.progress * rate)
            }
            step()
            check(work.status.name == "NO_SOURCE")
            val data = work.save()
            work = RecipeLogic { _,_ -> }
            work.load(data)
            check(work.lastRecipe == job)
        }
        repeat(50) { step() }
        check(work.progress == duration - 1 && work.source == rate - 1 && finished == 0)
        work.addSource(1)
        step()
        step()
        check(work.progress == 0 && work.source == 0 && finished == 1)
        println("Source passed: $duration ticks, cost=$total transfers=$transfers; short 1/restart/resume/one settlement")
    }
}
