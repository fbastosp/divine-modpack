// priority: 0

// Visit the wiki for more info - https://kubejs.com/

console.info('Hello, World! (Loaded server scripts)')


// File: kubejs/server_scripts/test.js


/*
// ✅ Kill Forgotten Guardian to unlock Nether
EntityEvents.death(event => {
  const killer = event.source.getPlayer();
  const entity = event.entity;
  const data = event.server.persistentData;

  if (entity.type === 'undergarden:forgotten_guardian' && !data.nether_unlocked) {
    data.nether_unlocked = true;

    // Only runs once globally
    event.server.runCommandSilent(`tellraw @a {"text":"The Forgotten Guardian has fallen... The Nether is now accessible.","color":"green"}`);
  }
});

// ✅ Prevent fire placement (portal lighting) if not unlocked

BlockEvents.rightClicked(event => {
  const { player, item, block, server } = event;

  if (!player || !item || !block) return;

  // Only trigger if the player uses flint and steel on obsidian
  if (item.id === 'minecraft:flint_and_steel' && block.id === 'minecraft:obsidian') {
    const data = server.persistentData;

    if (!data.nether_unlocked) {

      server.runCommandSilent(`tellraw ${player.username} {"text":"Kill a Forgotten Guardian to access the Nether.","color":"red"}`);
      event.cancel();
    }
  }
});

*/




// priority: 0

console.info('[KubeJS] Loaded nether gating script');

const NETHER_DIM = 'minecraft:the_nether';
const OVERWORLD_DIM = 'minecraft:overworld';

let previousDimensions = {};

PlayerEvents.tick(event => {
  const player = event.player;
  const server = player.server;
  const sdata = server.persistentData;
  const uuid = player.uuid;

  // Only check once per dimension entry
  const currentDim = player.level.dimension;
  const previousDim = previousDimensions[uuid];

  if (currentDim !== previousDim) {
    previousDimensions[uuid] = currentDim;

    // If player entered the Nether but it’s still locked
    if (currentDim === NETHER_DIM && !sdata.nether_unlocked) {
      const pos = player.persistentData.lastOverworldPos;

      // If player had a last known Overworld position
      if (pos) {
        player.teleportTo(OVERWORLD_DIM, pos.x, pos.y, pos.z, player.yRot, player.xRot);
      } else {
        // Fallback: send to world spawn
        const spawn = server.overworld().getSharedSpawnPos();
        player.teleportTo(OVERWORLD_DIM, spawn.x, spawn.y + 1, spawn.z, player.yRot, player.xRot);
      }

      player.tell(Text.of("§cDefeat a Forgotten Guardian to access the Nether."));
    }
  }

  // Track last Overworld position
  if (currentDim === OVERWORLD_DIM) {
    player.persistentData.lastOverworldPos = {
      x: player.x,
      y: player.y,
      z: player.z
    };
  }
});

// When a Forgotten Guardian dies, unlock Nether
EntityEvents.death(event => {
  const entity = event.entity;
  const server = event.server;

  if (entity.type === 'undergarden:forgotten_guardian') {
    const sdata = server.persistentData;

    if (!sdata.nether_unlocked) {
      sdata.nether_unlocked = true;

      // Notify all players once
      server.runCommandSilent(`tellraw @a {"text":"The Forgotten Guardian has fallen... The Nether is now accessible.","color":"green"}`);
    }
  }
});







