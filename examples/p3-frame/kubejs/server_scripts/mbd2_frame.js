ServerEvents.recipes(event => {
  event.custom({
    type: 'mbd2:p3_frame',
    inputs: { item: 'minecraft:cobblestone', count: 2 },
    outputs: { item: 'minecraft:gravel', count: 1 },
    duration: 200,
    structure: [
      { x: 0, y: 0, z: 1, block: 'minecraft:iron_block' },
      { x: 1, y: 0, z: 1, block: 'minecraft:bricks' },
      { x: 0, y: 1, z: 1, block: 'minecraft:glass' }
    ]
  }).id('mbd2:p3_frame')
})