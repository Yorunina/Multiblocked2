ServerEvents.recipes(event => {
  function press(id, input, output, duration, start, rate) {
    event.custom({type: 'mbd2:p3_source', inputs: {item: input}, outputs: {item: output},
      duration: duration, sourceStart: start, sourcePerTick: rate}).id('mbd2:p3_source/' + id)
  }
  press('low', 'minecraft:cobblestone', 'minecraft:gravel', 600, 250, 8)
  press('high', 'minecraft:sand', 'minecraft:glass', 1200, 1000, 16)
  press('drill', 'minecraft:coal', 'minecraft:charcoal', 200, 1000, 8)
})
