# Smart Mending 1.0.0 (Fabric, Minecraft 1.21.11, client-side)

**Status: core logic passes simulation tests. The Fabric layer has NOT been compiled or run in game.**
Test in singleplayer with spare armor first.

## Build
- Local: install JDK 21 and Gradle 9, run `gradle build`. JAR: `build/libs/smartmending-1.0.0.jar`.
- No setup: push this folder to a GitHub repo, open Actions, download `smartmending-jar`.

## Install
Fabric Loader 0.19.3+, Fabric API 0.141.4+1.21.11, put the JAR in `.minecraft/mods`.

## Use
Hold XP bottles and throw. Armor moves only after the first throw, and returns when you switch
away or stop for 5 seconds. Settings: `/smartmending`.

## How it decides
- Vanilla Mending only picks damaged pieces, so full pieces are never removed.
- Bottles are counted in inventory, hotbar and offhand (not shulkers), at 14 durability each on average.
- If that covers all damage, nothing is removed. Otherwise each piece gets a share in proportion
  to durability lost, and comes off once it has had its share.

## Limits and compromises
- Each orb picks a damaged worn piece at random, so shares are approximate.
- Swapping changes which piece is repaired, not the total durability restored.
- A damaged Mending item in the offhand also absorbs XP and is not moved.
- Removed armor does not protect you.
- On disconnect or death the mod forgets the session. After a disconnect, armor it removed
  should still be in your inventory; re-equip it yourself. Death follows the server's drop rules.
- The protocol sends no "accepted" reply, so success is checked after a delay.
- Many PvP servers ban automated armor swapping. Check the rules; this does not hide from anti-cheat.

## Test coverage
Simulated: 1-4 damaged pieces, uneven and chest-heavy damage, 7/16/64/128 bottles, short supply,
full inventory, rejected move, stopping midway, slot switch, extra combat damage, open screen.
Not tested: disconnect, and everything in a real client or server.
In a 500-seed simulation (chest 500 damage, others 40, 16 bottles, up to 3 pieces off),
chest damage left was 339 with swapping and 394 without.
