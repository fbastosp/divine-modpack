// priority: 0

// Visit the wiki for more info - https://kubejs.com/


// File: kubejs/server_scripts/wrought_chamber_gate.js

const REQUIRED_ITEM = 'mowzies_cataclysm:wrought_eye';
// const BOSS_ID = 'mowziesmobs:ferrous_wroughtnaut';
const BOSS_ID = 'mowziesmobs:frostmaw';
const EFFECT_RADIUS = 30;

// Trigger when item is crafted
ItemEvents.crafted(event => {
  if (event.item.id === REQUIRED_ITEM && !event.server.persistentData.wrought_eye_used) {
    event.server.persistentData.wrought_eye_used = true;
    event.server.runCommandSilent(`tellraw @a {"text":"The Wrought Eye has been forged. The chamber’s curse lifts...","color":"green"}`);
  }
});

// Optional: Trigger when item is used too
ItemEvents.rightClicked(REQUIRED_ITEM, event => {
  if (!event.server.persistentData.wrought_eye_used) {
    event.server.persistentData.wrought_eye_used = true;
    event.server.runCommandSilent(`tellraw @a {"text":"The Wrought Eye pulses with power. The chamber’s curse lifts...","color":"green"}`);
  }
});

// Block the boss from taking damage if not unlocked
EntityEvents.hurt(event => {
  const target = event.entity;
  const source = event.source
  const player = source.getPlayer();
  if (target.type === BOSS_ID && !event.server.persistentData.wrought_eye_used && player) {


    event.cancel();
    server.runCommandSilent(`tellraw ${player.username} {"text":You must craft the Wrought Eye to challenge the Ferrous Wroughtnaut!","color":"red"}`);
  }

});
/*
ServerEvents.tick(event => {
  const level = event.server.getLevel('overworld');

  if (!event.server.persistentData.wrought_eye_used) {
    level.getPlayers().forEach(player => {
      const playerPos = player.blockPosition();

      const bosses = level.getEntities().filter(e =>
        e.type === BOSS_ID &&
        e.blockPosition().closerThan(playerPos, EFFECT_RADIUS)
      );

      if (bosses.length > 0) {
        player.addEffect('minecraft:slowness', 100, 1, true, true);
        player.addEffect('minecraft:weakness', 100, 1, true, true);
        player.addEffect('minecraft:blindness', 100, 0, true, true);
        player.tell("§cA curse blocks your path. Forge the Wrought Eye!");
      }
    });
  }
});

*/




