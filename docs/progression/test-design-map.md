# Progression map

Generated from `test-design.yaml` by `tools\progression.ps1`. Do not edit: change the design file.

An arrow means "must be open first". Under each stage: what opens it.

```mermaid
flowchart TD
  subgraph act1["Act 1 (test)"]
    first_blood["First blood<br/><i>kill minecraft:zombie</i>"]
    raider_hunter["Raider hunter<br/><i>kill &#35;minecraft:raiders</i>"]
    deep_explorer["Deep explorer<br/><i>enter biome minecraft:deep_dark or obtain minecraft:echo_shard</i>"]
  end
  subgraph act2["Act 2 (test)"]
    nether_veteran["Nether veteran<br/><i>enter dimension minecraft:the_nether and kill minecraft:blaze</i>"]
    diamond_age["Diamond age<br/><i>advancement minecraft:story/mine_diamond</i>"]
    quest_reward["Quest reward<br/><i>by command only</i>"]
  end
  first_blood --> raider_hunter
  raider_hunter --> nether_veteran
  first_blood --> quest_reward
```
