ServerEvents.recipes(event => {
  event.custom({
    type: 'mbd2:p2_press',
    inputs: { item: 'minecraft:cobblestone', count: 2 },
    outputs: { item: 'minecraft:gravel', count: 1 },
    duration: 200
  }).id('mbd2:p2_press')
})
