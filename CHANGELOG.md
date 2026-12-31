# Changelog / 变更日志

## 1.9.3-neoforge

### 新增功能 / New Features

- 新增万象（Omnira）兼容：女仆背包里同时放有万象法杖和装了水晶的晶格时，会在战斗中按法杖的连发数依次施放晶格里的水晶，不消耗法力，冷却按法杖属性计算。指定目标法术的选取距离放宽到能覆盖远程战斗任务的站位。支持指定与瞄准目标的弹射、爆发和直接施放，以及以自身为目标的护盾、环绕、爆发和不含伤害的直接施放；时间、空间、万象复合微核与混沌理论暂不支持，会被跳过。女仆的万象法术不会命中或推开主人与友军，不含伤害的法术仍对友军生效，改动方块的功能类效果不生效 /
  Added Omnira compatibility: when a maid carries both an Omnira staff and a crystal grid holding crystals, she casts
  the grid's crystals in turn during combat, as many per cast as the staff fires, without spending mana and with
  cooldowns taken from the staff. Chosen-target spells reach as far as the ranged combat task keeps her. Projectile, burst and direct casts at a chosen or aimed target are supported, as
  are self-targeted barriers, orbits, bursts and harmless direct casts; time, space and omni composite microcores and
  Chaos Theory are not supported yet and are skipped. A maid's Omnira spells never hit or push back her owner or
  allies, harmless spells still affect allies, and utility effects that change blocks do not apply

- 新增两个铁魔法末影系法术，不能在铭文台撰写，也不会出现在战利品中，战胜星之魔女后可在她的交易中以 10 绿宝石购买 1 级卷轴：「命轨预兆」预见目标的行动轨迹，在目标原位与预测落点各刻下一个星盘，2.5 秒后同时坍缩，仍留在原位的目标额外受到虚空伤害并被拉回；「镜花星舞」瞬移到目标周围三角位之一，另两点各留下一道星光残影，残影按施法者的实际近战攻击（继承武器、药水效果与饰品加成）先后挥斩，真身随后斩出虚空终结一击，施法者被眩晕时残影立即溃散。星之魔女二阶段也会使用这两个法术，血量降到约 40% 时必定施放一次镜花星舞；自定义挑战配置的二阶段法术中没有镜花星舞时不会强制施放。两个法术均含简体中文、英文与日文文本 /
  Added two Ender spells for Iron's Spells 'n Spellbooks. They cannot be inscribed or looted; level 1 scrolls can be
  bought from the Stellar Witch's trades for 10 emeralds each after she is defeated. Astral Foresight foretells the
  target's path and etches an astrolabe seal at its current position and at its predicted position; both collapse
  after 2.5 seconds, and a target still standing at its original position takes extra void damage and is pulled
  back. Stellar Mirage blinks the caster to one vertex of a triangle around the target while two starlight mirages
  take the other two; the mirages strike in turn with the caster's actual melee attacks, inheriting weapon, effect
  and bauble bonuses, before the caster delivers a finishing void cleave, and stunning the caster shatters the
  mirages at once. The Stellar Witch also uses both spells in her second phase and always casts Stellar Mirage once
  when her health drops to about 40%, unless a custom challenge configuration lists phase-two spells without it. Both
  spells come with Simplified Chinese, English and Japanese text

- 新增道具「拓境」，用 4 个粉红色花簇、1 个回响碎片和 1 张纸合成（上中下三行依次为：花簇；花簇、回响碎片、花簇；纸），可把归隐之地中的隐世之境复制到主世界：在自己归隐之地的隐世之境内右键绑定；回到主世界右键地面选择落点，会显示预览范围；所有玩家退出预览范围后，在范围外附近潜行右键确认，由酒狐念诵后分批完成复制。复制内容包括建筑、容器内的物品、完整的樱花树，以及以樱花树林群系为中心的边缘地形过渡；隐世之境里的女仆会在主世界生成一份副本，主人不变，工作、待命与睡觉位置随之平移；归隐之地中的原结构、物品和女仆全部保留。每座隐世之境只能复制一次，只有该归隐之地或隐世之境的主人可以复制，全服同一时间只进行一个复制。从确认起落点范围被锁定，范围内的方块不能被破坏、放置或交互；复制中途失败或服务器在复制中途关闭时，落点会完整恢复原状，容器物品不会丢失或复制。在主世界执行 `/locate structure touhou_little_maid_spell:hidden_retreat` 可找到最近的复制地点；佩戴梦云水晶的女仆在复制的核心范围内与在归隐之地一样处于无敌状态 /
  Added the Cherry Retreat Imprint, crafted from 4 Pink Petals, 1 Echo Shard and 1 Paper (top to bottom: petals;
  petals, echo shard, petals; paper). It copies a Hidden Retreat from The Retreat into the Overworld: use it inside
  the Hidden Retreat in your own Retreat to bind it, return to the Overworld and use it on the ground to preview the
  landing site, then, once every player has left the preview area, sneak-use it from nearby to confirm, and the
  Winefox recites while the copy is placed in stages. The copy includes the buildings, container contents, whole
  cherry trees, and blended edge terrain with a Cherry Grove biome; maids inside the Hidden Retreat get a copy in the
  Overworld with the same owner and with their work, standby and sleep positions shifted accordingly, while the
  original structure, items and maids stay in The Retreat. Each Hidden Retreat can be copied only once, only by the
  owner of the Retreat or of the Hidden Retreat, and only one copy runs on the server at a time. From confirmation on,
  blocks in the landing site cannot be broken, placed or used; if the copy fails or the server stops midway, the site
  is restored in full, without losing or duplicating container items. In the Overworld,
  `/locate structure touhou_little_maid_spell:hidden_retreat` finds the nearest copy, and maids wearing the
  Dreamcloud Crystal are invulnerable inside a copy's core as they are in The Retreat

- 新增黑框无缝玻璃：在工作台用 8 个玻璃围住 1 个黑色染料，可合成 8 块，也可在本模组的创造模式物品栏中找到。相邻的黑框无缝玻璃会连成一整面，只在外缘显示黑色边框。与普通玻璃一样，需要精准采集才能掉落；它属于 `c:glass_blocks` 标签，可用于接受该标签的配方 /
  Added Black-Framed Connected Glass: craft 8 by surrounding a black dye with 8 glass on a crafting table, or take it
  from this mod's Creative tab. Adjacent blocks join into one pane with a black frame only along its outer edge. Like
  regular glass it only drops when mined with Silk Touch, and it is in the `c:glass_blocks` tag, so recipes that
  accept that tag can use it

- 内置的「星之魔女酒狐」模型包升级到 1.1.0，新增「小星狐」模型，附带待机、手臂、女仆动作与铁魔法施法动画；开启 `compat.toml` 中的 `autoInstallTlmModelPack`（默认开启）时自动安装到游戏目录的 `tlm_custom_pack`，并删除旧版 1.0.0 目录 /
  The bundled Stellar Witch Winefox model pack has been updated to 1.1.0 and adds the Little Star Fox model, with
  idle, arm, maid action and Iron's Spells 'n Spellbooks casting animations; with `autoInstallTlmModelPack` in
  `compat.toml` enabled (the default), it is installed into `tlm_custom_pack` in the game directory and the old 1.0.0
  folder is removed

- 「法术战斗」与「远程法术」任务支持枪械：安装 TaCZ 或 Superb Warfare 时，给女仆主手放一把枪、背包里放对应弹药，她会在战斗中开枪射击，不再拿枪托近战。施法期间或目标被遮挡时，她只暂停射击，换弹照常完成，射击冷却不会重置，因此可以同时携带法术书。女仆坐下或骑乘时不开枪 /
  The Spell Combat and Ranged Spell tasks now support guns: with TaCZ or Superb Warfare installed, give a maid a gun in
  her main hand and matching ammo in her inventory, and she shoots at her targets instead of hitting them with the gun
  butt. While she is casting or the target is out of sight she only pauses firing, so reloads still finish and the
  fire cooldown is not reset, which lets her carry spell books as well. Maids do not shoot while sitting or riding

- 「法术战斗」与「远程法术」任务下，没有攻击目标时女仆会在附近随意走动、看向身边的玩家；发现敌人后立即停止闲逛，投入战斗 /
  Under the Spell Combat and Ranged Spell tasks, maids now wander around and look at nearby players when they have no
  target, and stop wandering to fight as soon as an enemy appears

- 新增 Spell Engine 兼容（1.10.9 及以上），适用于 Wizards、Paladins & Priests 等以 Spell Engine 为前置的模组：女仆可使用主手、副手或背包里带法术的法杖、剑、法术书等物品，支持瞬发、吟唱与引导法术；蓄力法术、近战挥砍、射箭类与被动法术不会施放。施法不消耗符文与耐久；冷却取法术自带的冷却，自带冷却为 0 的法术按它的吟唱时长计冷却（与玩家读条一样计入女仆的急速属性），最短 1 秒。治疗与增益法术的受益者是女仆自己与主人，其他玩家不受益。女仆施法时有循环吟唱声与光束表现，GeckoLib 模型还会摆出吟唱姿势。女仆的法术不伤害主人与友军；法术黑名单配置同样适用于 Spell Engine 的法术 /
  Added Spell Engine compatibility (1.10.9 or newer), covering Wizards, Paladins & Priests and other mods built on
  Spell Engine: maids use staves, swords, spell books and other items that carry spells in their main hand, offhand
  or backpack, and cast instant spells, spells with a cast time and channelled spells; charge-type spells, melee
  swings, bow spells and passive spells are not cast. Casting spends no runes or durability; the cooldown is the
  spell's own, and a spell whose own cooldown is 0 gets a cooldown equal to its cast time (shortened by the maid's
  haste attribute, as the cast bar is for players), never shorter than 1 second. Healing and buff spells benefit the
  maid herself and her owner, not other players. Maids play the looping cast sound and show beams while casting, and
  GeckoLib models also take a casting pose. A maid's spells never damage her owner or allies; the spell blacklist
  setting applies to Spell Engine spells as well

### 修复 / Bug Fixes

- 修复与 Create 及 Sable（Create Aeronautics 等的前置）同时安装时游戏无法启动的问题：锚定核心的保护不再替换其他模组类里的原有调用，依赖这些调用的模组注入照常生效 /
  Fixed the game failing to start when installed alongside Create and Sable (required by Create Aeronautics and
  others): the Anchor Core's protection no longer replaces existing calls in other mods' classes, so mods that inject
  at those calls keep working

- 修复与万象同时安装时女仆读不到 Goety 聚晶包、聚晶包施法报错的问题 /
  Fixed maids failing to read Goety focus bags, and focus bag casting throwing errors, when Omnira is installed

- 修复星之魔女的挑战者离开她所在的维度后仍被视为挑战进行中，盔甲不掉耐久、星芒短剑打不开挑战配置的问题；回到她所在的维度后挑战照常继续。同一名玩家先后向两位星之魔女发起挑战时，其中一场结束不会结束另一场；管理员用 `/maidspell_winefox <星之魔女> destroy` 移除挑战中的星之魔女后，挑战者不再一直处于挑战进行中 /
  Fixed Stellar Witch challengers still counting as mid-challenge after leaving her dimension, which kept their armor
  from losing durability and the Starglint Dagger from opening the challenge configuration; the challenge resumes
  when they return to her dimension. When a player has challenged two Stellar Witches in turn, one challenge ending
  no longer ends the other, and challengers no longer stay mid-challenge after an operator removes the Stellar Witch
  with `/maidspell_winefox <stellar witch> destroy`

- 修复星之魔女抛出誓约魂符时挑战者已下线或尚未收到就下线，魂符与蛋糕丢失的问题；现在挑战者重新登录时补发 /
  Fixed the oath's Soul Spell and cake being lost when the challenger was offline when the Stellar Witch threw the
  Soul Spell, or logged out before receiving it; they are now handed over the next time the challenger logs in

- 修复星之魔女会模仿挑战者的点石成掘、幽冥锤等破坏地形的法术，以及回溯、传送门、口袋维度、天使之翼、召唤骏马等传送、飞行或召唤法术的问题；她也不再模仿 `combat.toml` 中 `spellBlacklist` 列出的法术，模仿的法术施放出错时不再卡在施法状态 /
  Fixed the Stellar Witch imitating the challenger's terrain-breaking spells such as Touch Dig and Spectral Hammer,
  and teleporting, flight or summoning spells such as Recall, Portal, Pocket Dimension, Angel Wings and Summon Horse; she also no longer
  imitates spells listed in `spellBlacklist` in `combat.toml`, and no longer gets stuck casting when an imitated spell
  fails with an error

- 修复星之魔女挑战配置中自定义了法术池且不含破法回响时，她仍会施放破法回响的问题 /
  Fixed the Stellar Witch still casting Spellbreaking Echo when a custom spell pool without it was set in the
  challenge configuration

- 修复挑战中被打到 1 点生命而退场的女仆在战斗结束后停在空闲状态的问题，现在恢复退场前的工作模式；星之魔女被移除后，退场的女仆约 2 秒内自动解除退场 /
  Fixed maids that retired from a challenge at 1 health staying idle after the fight; they now return to the task
  they had before retiring, and retired maids leave the retired state within about 2 seconds after the Stellar Witch
  is removed

- 修复星之魔女的每日限购在读档后重新计时，已售罄的商品可能要多等一天才恢复的问题 /
  Fixed the Stellar Witch's daily purchase limits restarting their timer after a save was reloaded, so sold-out
  offers could take an extra day to restock

- 修复掌心黑洞的显示问题：超新星吸积盘接缝闪烁，开启光影后出现黑块或缺面；蓄力时黑洞偶尔缩成小点或变成约 3 倍大小；星之魔女隐身时黑洞位置与大小不对；脱手下落时一格一格跳动；涟漪没有对齐到手下方 /
  Fixed several Palm Black Hole display problems: flickering seams on the supernova accretion disk, with black
  patches or missing faces under shader packs; the black hole sometimes shrinking to a dot or growing to about three
  times its size while charging; wrong position and size while the Stellar Witch is invisible; stepwise jumps while
  falling after release; and ripples not lining up under the hand

- 修复玩家挑战失败后，星之魔女的行礼动作被手持物品的姿势盖住，以及她上一个动作尚未播完时吟唱动画被挡住的问题 /
  Fixed the Stellar Witch's curtsy after a player loses a challenge being overridden by her held-item pose, and her
  casting animation being blocked by the tail end of her previous action

- 修复对装备锚定核心的女仆使用文文的相机时，可能同时留下照片和女仆、造成女仆复制的问题；现在只有照片确实带上女仆数据并掉落后女仆才会被收起，否则整体取消。用照片放出女仆失败时（例如同一只女仆已在世界中）不再消耗照片 /
  Fixed Aya's Camera possibly leaving both a photo and the maid behind when used on a maid with the Anchor Core,
  duplicating her; the maid is now stored only once the photo actually carries her data and has dropped, otherwise
  nothing happens. A Photo is no longer used up when releasing the maid fails, such as when the same maid is
  already in the world

- 修复装备锚定核心的女仆跨维度传送到无人加载的区块后停止活动、所在区块也不再被强加载的问题 /
  Fixed maids with the Anchor Core freezing and losing their chunk loading after travelling to another dimension and
  landing in a chunk nobody had loaded

- 修复装备锚定核心的女仆被其他模组仅在客户端移除后，画面中消失或留下不动残影、而服务端仍保留她的问题；用魂符收起、死亡、换维度等正常移除照常同步 /
  Fixed maids wearing the Anchor Core disappearing from view or leaving a frozen afterimage when another mod removed
  them on the client only while the server still kept them; storing them in a Soul Spell, death, dimension changes and
  other normal removals still sync as usual

- 修复末影腰包的远程操作对已死亡或旁观模式的玩家仍然有效，以及睡觉时或进入归隐之地的转场中仍能传送到女仆的问题；远程打开的女仆界面关闭约 3 秒后远程会话失效，在近处直接打开的界面在走出约 8 格后关闭 /
  Fixed Ender Pocket remote actions still working for dead or spectating players, and teleporting to a maid still
  being possible while sleeping or during the transition into The Retreat; a remotely opened maid screen's session
  now expires about 3 seconds after the screen is closed, and a maid screen opened up close now closes once the
  player moves more than about 8 blocks away

- 修复退出世界或断开服务器后进入另一个世界时，末影腰包状态栏和女仆背包旁的末影腰包列表仍显示上一个世界的女仆的问题；用女仆主人清除工具清除主人后，女仆不再留在原主人的末影腰包列表中 /
  Fixed the Ender Pocket status bar and the Ender Pocket list beside the maid inventory still showing maids from the
  previous world after leaving a world or server and joining another; maids whose owner was cleared with the Maid
  Owner Clear Tool no longer stay in the former owner's Ender Pocket list

- 修复魂之书挡下伤害后，其他饰品仍会改写女仆生命值、双心之链仍让主人分摊这次伤害的问题 /
  Fixed other baubles still changing a maid's health, and the Double Heart Chain still passing the damage to her
  owner, after the Soul Book had blocked the hit

- 修复魂之书保护下的女仆及其主人受一次伤可能被扣两次血的问题：其他模组在同一刻按相同数额再次写入生命时，这次写入不再放行 /
  Fixed maids protected by the Soul Book, and their owners, sometimes losing health twice from a single hit when
  another mod wrote the same health loss again in the same tick

- 修复魂之书女仆的主人在生命上限下降后（例如生命提升效果结束），生命值不会截到新上限的问题 /
  Fixed the owner of a maid with the Soul Book keeping health above their new maximum after it dropped, such as when
  Health Boost wore off

- 修复同时装备梦云水晶与双心之链时减伤结算顺序不固定、结果随读档变化的问题；现在先按梦云水晶结算，再由双心之链减半 /
  Fixed damage reduction being applied in an unstable order, with results changing between reloads, when a maid wore
  both the Dreamcloud Crystal and the Double Heart Chain; the Dreamcloud Crystal now applies first, then the Double
  Heart Chain halves the damage

- 修复双心之链在主人处于其他维度、已死亡或处于旁观模式时，仍把女仆受到的伤害分摊给主人的问题 /
  Fixed the Double Heart Chain still sharing a maid's damage with her owner when the owner was in another dimension,
  dead or in spectator mode

- 修复梦云水晶的真实伤害与溅射会波及友方（同一主人的召唤物、同队伍驯服的生物等），以及范围强化会加给其他玩家女仆的问题；现在只作用于敌方，强化只给友方女仆 /
  Fixed the Dreamcloud Crystal's true damage and splash hitting allies, such as summons of the same owner or tamed
  animals on the same team, and its area boost applying to other players' maids; they now affect only enemies, and
  the boost goes only to allied maids

- 修复主人死亡或处于旁观模式时，佩戴发簪的女仆不受任何伤害的问题；主人死亡、不在同一维度或处于旁观模式时，女仆按自身护甲承受伤害 /
  Fixed maids wearing the Hairpin taking no damage at all while their owner was dead or in spectator mode; when the
  owner is dead, in another dimension or in spectator mode, the maid now takes the damage through her own armor

- 修复发簪在主人身上换算女仆伤害时消耗主人的伤害吸收、让主人获得短暂受击无敌时间并清除主人无敌标记的问题；被伤害吸收挡下的部分现在也计入女仆受到的伤害 /
  Fixed the Hairpin consuming the owner's absorption, giving the owner brief hit immunity and clearing the owner's
  invulnerable flag when converting a maid's damage through the owner; the part that absorption would have blocked
  now counts toward the maid's damage

- 修复混沌之书拆分伤害后永久清除目标无敌标记，以及目标死亡后仍继续结算剩余分段的问题 /
  Fixed the Chaos Book permanently clearing the target's invulnerable flag when splitting damage, and continuing to
  deal the remaining hits after the target had died

- 修复破愈咒锋把被护甲、抗性或伤害吸收挡下的伤害也计入禁疗记录，导致下次命中额外压低目标生命值的问题；首次命中的禁疗次数不再翻倍，被拦下的回血不再抬高记录的生命值，女仆误伤友方生物时不产生禁疗记录 /
  Fixed the Wound Rime Blade counting damage blocked by armor, resistance or absorption toward its healing block,
  which pushed the target's health further down on the next hit; the first hit no longer doubles the number of
  blocked heals, blocked heals no longer raise the recorded health, and allies hit by mistake are no longer recorded

- 修复女仆靠其他模组的复活饰品复活后，饰品刚刷新的同类增益效果被当作死亡前的旧效果一并清除的问题 /
  Fixed beneficial effects refreshed by another mod's revive bauble being cleared together with the maid's
  pre-death effects after she was revived

- 修复女仆在拿到铁魔法法术书之前进入过法术战斗（例如被攻击后反击）时，拿到法术书后第一次施法失败、施法动作在重新进入世界前不显示给其他玩家的问题 /
  Fixed maids that had entered spell combat (for example by fighting back after being attacked) before receiving an
  Iron's Spells 'n Spellbooks spell book failing their first cast once they had one, with their casting animation not
  shown to other players until they re-entered the world

- 修复多个法术模组兼容中的问题：拔刀剑的剑技（SA）被打断后有约 5 秒冷却且受冷却缩减影响，换下拔刀剑时立即停止蓄力；新生魔艺的法术只有施放成功后才进入冷却；Psi 会使用女仆持有的全部 CAD，施法前面向目标，并至少有约 0.5 秒冷却；铁魔法的灼烧被打断后不再在地面残留目标区域；诡厄巫法的即时法术可以触发春花-返；妖怪们的归家在没有可用符卡时不再空过一轮 /
  Fixed several spell mod integrations: SlashBlade Slash Arts now have a cooldown of about 5 seconds after being
  interrupted, shortened by cooldown reduction, and charging stops at once when the blade is swapped out; Ars
  Nouveau spells only go on cooldown after a successful cast; Psi uses every CAD the maid carries, faces the target
  before casting and has a cooldown of at least about 0.5 seconds; an interrupted Iron's Spells 'n Spellbooks Scorch
  no longer leaves its target area on the ground; Goety instant spells can trigger Spring Bloom: Return; Youkai's
  Homecoming no longer skips a round when no spell card is available

- 修复玩家在女仆附近时，自己或其他玩家的 Psi 法术伤不到玩家的问题；现在只有女仆施放的 Psi 法术不伤玩家，女仆的投射物在读档后仍然不伤玩家 /
  Fixed players' own or other players' Psi spells failing to hurt players near a maid; only Psi spells cast by maids
  are now harmless to players, and maids' projectiles stay harmless after the world is reloaded

- 修复法术白名单界面中可以拿起或移动法术白名单本身的格子错位的问题，并在法术白名单离开原槽位时关闭界面；未安装铁魔法时在该界面放入物品不再崩溃 /
  Fixed the Spell Whitelist screen locking the wrong inventory slot, which let the Spell Whitelist itself be picked
  up or moved; the screen now closes when the Spell Whitelist leaves its slot, and placing items in it no longer
  crashes the game without Iron's Spells 'n Spellbooks

- 修复女仆放在 Curios 饰品栏中的法术书在读档后不施法、且同一本书的法术被重复计入的问题 /
  Fixed spell books in a maid's Curios slots not being used after the world was reloaded, and the same book's spells
  being counted twice

- 修复月铃兰在精灵秘境内部或附近仍持续发出指引光尘的问题 /
  Fixed Yue Linglan continuing to emit guiding dust inside or near the Elven Realm

- 修复寻风之铃搜索时，玩家在结果返回前断线会让其他玩家的搜索一直排队的问题；同一轮搜索中未被选中的隐世之境不再被占用，之后的搜索仍能找到它们 /
  Fixed a player disconnecting before their Wind Seeking Bell search finished leaving other players' searches stuck
  in the queue; Hidden Retreats that were checked but not chosen in a search are no longer used up and can still be
  found by later searches

- 修复在地表极低处进出归隐之地，或生成隐世之境、圣遗礼拜堂时，服务器可能卡死的问题 /
  Fixed the server possibly freezing when entering or leaving The Retreat, or generating a Hidden Retreat or Relic
  Chapel, where the surface is very low

- 修复登录时的春节（大年初一至初三）与元宵节祝福在 2027 年及以后仍按 2026 年的公历日期发送的问题；现在按当年的农历日期发送，覆盖到 2050 年 /
  Fixed the login greetings for the Spring Festival (the first three days of the lunar new year) and the Lantern
  Festival still using 2026's calendar dates from 2027 on; they now follow each year's lunar dates, through 2050

### 优化 / Improvements

- 馥郁巧思与梦云水晶的效果黑名单、白名单默认值补上了 Spell Engine 系列模组的状态效果，原有条目保留；没有改动过的旧黑名单会自动补上 /
  The default effect blacklists and whitelists of Fragrant Ingenuity and the Dreamcloud Crystal now also cover the
  status effects of the Spell Engine family; existing entries are kept, and blacklists left at their old defaults are
  updated automatically

- 星之魔女的掌心黑洞等标志性或辅助法术施放失败时，不再改射普通远程攻击 /
  The Stellar Witch no longer falls back to a plain ranged attack when a signature or utility spell such as Palm
  Black Hole fails to cast

- 虚空漫步持续期间，星锚珍珠冷却结束后可以再次使用，每次重新获得 35 秒虚空漫步并再次眩晕周围敌人，照常消耗 8 点耐久；此前效果持续期间右键不会生效 /
  The Staranchor Pearl can now be used again while Void Walk is still active once its cooldown ends; each use renews
  Void Walk for 35 seconds and stuns nearby enemies again, costing 8 durability as usual. Previously it did nothing
  while the effect lasted

- 法术战斗模式的女仆索敌改为要求能看见目标，不再限制与目标的高度差：高台上或坑底的敌人在射程内也会被攻击，墙后的敌人不再被锁定 /
  Maids in Spell Combat now require line of sight to a target instead of limiting the height difference: enemies on
  ledges or in pits within range are attacked, while enemies behind walls are no longer targeted

- 混沌之书、紫荆银冠、梦云水晶等造成的真实伤害能对更多其他模组的生物生效，包括把生命值存在自定义数据里的 Boss；服务器日志不再为每次真实伤害输出一行信息 /
  True damage from the Chaos Book, Silver Cercis Crown, Dreamcloud Crystal and others now works on more mobs from other
  mods, including bosses that keep their health in custom data; the server log no longer prints a line for every
  true damage hit

- 用寻风之铃进入归隐之地的转场期间玩家不受伤害（`/kill` 与虚空等无视无敌的伤害除外），到达后不结算摔落伤害；安装 Sodium 等渲染模组时不再黑屏长时间等待；找不到安全落点而建平台时，不再破坏玩家建筑、含水方块与箱子等方块实体 /
  While entering The Retreat with the Wind Seeking Bell, players no longer take damage during the transition, except
  from sources that bypass invulnerability such as `/kill` and the void, and take no fall damage on arrival; the
  screen no longer stays covered for a long time with rendering mods such as Sodium; when no safe landing spot is
  found, the platform built in its place no longer destroys player builds, waterlogged blocks or block entities such
  as chests

- 开启私人归隐之地时，连续约 5 分钟没有玩家、没有锚定核心女仆、也没有进行中的寻风之铃搜索的私人归隐之地会被卸载，以减轻服务器负担；再次进入时重新加载，地形与物品保持不变 /
  With private Retreats enabled, a private Retreat that has had no players, no Anchor Core maids and no Wind Seeking
  Bell search in progress for about 5 minutes is now unloaded to reduce server load; it is loaded again when someone
  enters, with its terrain and items unchanged

- 旧存档补生成星落之庭时不再同步生成未探索的区块，减轻开服和放置结束时的卡顿 /
  Retroactive Starfall Garden generation in existing worlds no longer generates unexplored chunks on the spot,
  reducing stutter at server start and when placement finishes

- 大量放置月铃兰时不再造成单次卡顿，查找精灵秘境时也不再加载远处区块 /
  Placing many Yue Linglan at once no longer causes a spike of lag, and searching for the Elven Realm no longer
  loads distant chunks

### 升级说明 / Upgrade Notes

- 网络协议版本升到 11，客户端与服务端必须同时升级；与 1.9.2 混用时进服即提示版本不符 /
  The network protocol version is now 11, so clients and servers must be updated together; mixing with 1.9.2 is
  rejected with a version mismatch when joining

- 移除三垣连星；旧存档中的三垣连星卷轴或法术书槽位会变成空法术 /
  Removed Three Enclosures; in existing worlds, Three Enclosures scrolls and spell book slots become empty spells

- 旧存档中已与星之魔女缔约的玩家再次与那位星之魔女交谈或出示归星时，缔约记录会迁移到该玩家名下；其他玩家此后也可以与她缔约 /
  In existing worlds, a player who had already sworn the oath has the record moved to their own progress the next
  time they talk to that Stellar Witch or present the Returning Star to her; other players can then swear the oath
  with her as well

- 私人归隐之地是否空闲只看玩家、锚定核心与寻风之铃搜索，不看 `/forceload` 或其他模组的区块加载器；在私人归隐之地里只靠这些手段保持运转的农场或机器，在无人停留约 5 分钟后会随维度卸载而停止 /
  Whether a private Retreat is idle depends only on players, Anchor Cores and Wind Seeking Bell searches, not on
  `/forceload` or other mods' chunk loaders; farms or machines in a private Retreat that rely only on those stop when
  the dimension unloads after about 5 minutes without visitors

- 被真实伤害击杀的生物，若 2 秒内生命值被恢复到 0 以上，会被重新压回 0，最多 3 次；星之魔女不受影响。其他模组带“死后复活进入下一阶段”机制的 Boss 若被真实伤害击杀，下一阶段可能无法触发 /
  Mobs killed by true damage are forced back to 0 health, up to 3 times, if their health is restored within
  2 seconds; the Stellar Witch is exempt. Bosses from other mods that revive into another phase after dying may fail
  to reach that phase when killed by true damage

- 若关闭了 `autoInstallTlmModelPack` 并手动安装模型包，请手动删除 `tlm_custom_pack` 下旧的 `star_witch_winefox-1.0.0` 目录，否则星之魔女酒狐模型会重复出现 /
  If `autoInstallTlmModelPack` is disabled and you install the model pack by hand, delete the old
  `star_witch_winefox-1.0.0` folder from `tlm_custom_pack`, or the Stellar Witch Winefox model will be listed twice

## 1.9.2-neoforge

### 新增功能 / New Features

- 新增两张音乐唱片：「星海 - Stellar Endshore」可在星之魔女的补给交易中以 10 绿宝石购买，不打折、不限购；「Vivaldi - Concerto No.10 in B Minor」在正式挑战中战胜星之魔女时掉落，女仆代打、被判限制或使用自定义配置的挑战不掉落 /
  Added two music discs: "星海 - Stellar Endshore" can be bought from the Stellar Witch's supply trades for 10
  emeralds, with no discount or purchase limit; "Vivaldi - Concerto No.10 in B Minor" drops when the Stellar Witch
  is defeated in a formal challenge, but not when maids fight in the player's place, rewards are restricted, or a
  custom challenge configuration is used
- 新增归隐之地进入转场：在主世界使用寻风之铃时，樱花薄雾先遮住屏幕，传送完成、地形就绪后再散开；共享归隐之地首次进入的说明在雾散开时显示 /
  Added a transition when entering The Retreat: using the Wind Seeking Bell in the Overworld first covers the screen
  with cherry-blossom mist, which clears once the teleport has finished and the terrain is ready; the first-entry
  notice for a shared Retreat appears as the mist clears
- 星之魔女战斗飞行时在身后留下星座印记，瞬移时在起点与终点之间留下一道跃迁轨迹 /
  The Stellar Witch now leaves constellation marks behind her while flying in combat, and a jump trail between the
  start and end points when she blinks
- 星之魔女不再被外部手段移动：`/tp`、爆炸、水流、载具等都无法挪动或带走她，受击击退照常生效；管理员可用 `/maidspell_winefox <星之魔女> tp <坐标>` 移动她。boss 配置新增 `winefoxMovementGuardEnabled`（拒绝外部位移）与 `winefoxPreventRiding`（禁止骑乘或被骑乘）两项，默认开启 /
  The Stellar Witch can no longer be moved by outside means: `/tp`, explosions, flowing water, vehicles and the
  like cannot move or carry her away, while knockback from hits still applies; operators can move her with
  `/maidspell_winefox <stellar witch> tp <position>`. The boss config adds `winefoxMovementGuardEnabled` (reject
  outside movement) and `winefoxPreventRiding` (forbid riding or being ridden), both enabled by default
- 未安装铁魔法时也能在祭坛合成梦云水晶：饰品版以车万女仆的药水保护饰品代替星云核心，联动版去掉星云核心 /
  The Dreamcloud Crystal can now be crafted on the altar without Iron's Spells 'n Spellbooks: the bauble recipe
  uses Touhou Little Maid's Potion Protect Bauble in place of the Nebula Core, and the crossover recipe drops
  the Nebula Core
- 战胜星之魔女后的交易新增 1 级虚空相变卷轴 /
  The Stellar Witch's trades after her defeat now include a level 1 Void Phase scroll

### 修复 / Bug Fixes

- 修复星之魔女吟唱掌心黑洞时会被铁魔法的法术反制打断的问题 /
  Fixed Iron's Spells 'n Spellbooks' Counterspell interrupting the Stellar Witch's Palm Black Hole incantation
- 修复月铃兰搜索精灵秘境的范围换算错误，实际范围远超预期的问题；现约为 5120 格，并按精灵秘境结构集的实际间距换算，数据包修改间距后仍然有效 /
  Fixed Yue Linglan's Elven Realm search range being converted incorrectly and far exceeding the intended range;
  it is now about 5120 blocks and follows the Elven Realm structure set's actual spacing, so it stays correct when
  a data pack changes the spacing
- 修复与 Naraka 等接管生命写入的模组同时安装时，女仆受到致死伤害后卡在残血、无法被击杀的问题；此时魂之书的伤害保护照常生效 /
  Fixed maids getting stuck at low health instead of dying from a lethal hit when installed alongside mods that
  take over health writes, such as Naraka; Soul Book damage protection still applies in this case
- 修复卸下梦云水晶等提高生命上限的饰品后，女仆生命值停在新上限之上的问题 /
  Fixed maids keeping health above their new maximum after removing the Dreamcloud Crystal or other baubles that
  raise max health
- 修复女仆读档后生命值回满的问题，现在保留存档时的生命值 /
  Fixed maids returning to full health after a save was reloaded; they now keep the health they were saved with
- 修复装备魂之书的女仆生成或重新加载后，第一次受到的伤害被当作间隔过近而取消的问题 /
  Fixed the first hit on a maid with the Soul Book being cancelled as too soon after the previous one when the maid
  had just spawned or been reloaded
- 修复发簪把女仆受到的伤害换算到主人身上时，主人被击退、护甲耐久下降的问题 /
  Fixed the owner being knocked back and losing armor durability when the Hairpin converted the maid's damage
  through the owner's armor
- 修复法术战斗中距离最近的实体是友方或坐下待机的女仆时，女仆不去攻击其他敌人的问题 /
  Fixed maids in spell combat not attacking other enemies when the nearest entity was a friendly maid or a maid
  sitting on standby
- 修复女仆法术冷却每秒才结算一次，不足整秒的冷却被缩短的问题 /
  Fixed maid spell cooldowns only ticking down once per second, which shortened cooldowns that were not whole
  seconds
- 修复破法回响会清除施法者友方（主人、同一主人的其他女仆等）的弹射物与召唤物的问题 /
  Fixed Spellbreaking Echo clearing projectiles and summons belonging to the caster's allies, such as the owner and
  other maids of the same owner
- 修复铁魔法法术黑名单（`combat.toml` 中的 `spellBlacklist`）与馥郁巧思效果黑名单（`baubles.toml` 中的 `fragrantIngenuityEffectBlacklist`）不支持配置说明中 `regex:` 正则写法的问题 /
  Fixed the Iron's Spells 'n Spellbooks spell blacklist (`spellBlacklist` in `combat.toml`) and the Fragrant
  Ingenuity effect blacklist (`fragrantIngenuityEffectBlacklist` in `baubles.toml`) not accepting the `regex:`
  patterns described in their comments
- 修复星之魔女读档后可能一直卡在吟唱状态的问题 /
  Fixed the Stellar Witch possibly getting stuck in an incantation after a save was reloaded
- 修复在结构较密集的整合包中星落之庭几乎无法生成的问题：庭院悬于地表上空，不再避让其他结构的计划落点；补生成只避开与庭院高度范围重叠的已有结构，矿井、古城等地下结构不再阻挡 /
  Fixed Starfall Garden almost never generating in modpacks with dense structures: since the garden floats above
  the surface, it no longer avoids other structures' planned locations, and retroactive generation only avoids
  existing structures that overlap its height range, so mineshafts, ancient cities and other underground
  structures no longer block it
- 修复誓约获得的星之魔女女仆每次进入世界时，都会把背包里所有铁魔法法术书扩充到 20 格的问题；现在只有她自带的法术书为 20 格，之后放入的法术书保持原容量 /
  Fixed the Stellar Witch maid from the oath expanding every Iron's Spells 'n Spellbooks spell book in her
  inventory to 20 slots each time she entered the world; only the spell books she comes with have 20 slots now,
  and books added later keep their original capacity
- 修复专用服务器上末影腰包中的女仆名称显示为翻译键的问题 /
  Fixed maid names in the Ender Pocket showing as translation keys on dedicated servers
- 修复未安装 Psi 时，其他模组的假玩家引发爆炸会导致崩溃的问题 /
  Fixed a crash when another mod's fake player caused an explosion without Psi installed
- 修复观星塔木桶里的画没有保留预设图案的问题 /
  Fixed paintings in Starwatch Tower barrels not keeping their preset motifs
- 修复寻风之铃搜索期间把手上的铃挪进背包或箱子后，搜索完成时扣的是被挪走的那组、手上的铃不减少的问题 /
  Fixed the Wind Seeking Bell taking the bell from the stack that had been moved into the inventory or a chest
  during the search, leaving the bells in hand untouched
- 修复安装旧版 CallResponse 时游戏因版本要求无法启动的问题 /
  Fixed the game refusing to start because of a version requirement when an older CallResponse was installed
- 修复未安装铁魔法时成就页仍显示无法达成的「虚空之秘」成就的问题 /
  Fixed the unobtainable "Secret of the Void" advancement still showing without Iron's Spells 'n Spellbooks
- 补上配置界面中 `usefulMagicMaidTerrainProtection` 的中英文名称 /
  Added the missing Chinese and English names for `usefulMagicMaidTerrainProtection` in the configuration screen

### 优化 / Improvements

- 落樱厨舍内部陈设更新，加入干草块、帆布地毯、野洋葱、甜菜箱、营火、炼药锅等布置与一个穿皮革装的盔甲架；未安装铁魔法时使用的模板同步更新 /
  Updated the Cherry Cabin interior with hay bales, canvas rugs, wild onions, beetroot crates, campfires,
  cauldrons and an armor stand in leather gear; the template used without Iron's Spells 'n Spellbooks is updated
  to match
- 女仆同时携带多个模组的法术书时，同一时刻只用其中一种施法，先起手的施法不会被其他法术书抢断；拔刀剑不受此限制 /
  When a maid carries spell books from several mods, only one of them casts at a time, and a cast already under
  way is not cut off by another spell book; SlashBlade is not affected
- 星落之庭的生成密度提高到原来的约 4 倍，相邻两座仍至少相隔 6 个区块 /
  Starfall Garden now generates about four times as often, while neighboring gardens stay at least 6 chunks apart
- 锚定核心拦截其他模组移除女仆更严格：调用链中只要出现不受信任的模组代码就会拦下；跨维度移动始终放行 /
  The Anchor Core now blocks other mods from removing maids more strictly: a removal is blocked whenever untrusted
  mod code appears in the call chain, while dimension changes are always allowed
- 装备锚定核心的女仆被其他模组删除时原地保留，不再回收到魂符或生成恢复箱；用魂符收起与正常死亡不受影响 /
  Maids with the Anchor Core now stay in place when another mod deletes them, instead of being returned to a Soul
  Spell or leaving a recovery chest; storing them in a Soul Spell and dying normally are unaffected
- 装备魂之书的女仆只按正常伤害结算掉血与死亡，其他模组绕过伤害结算直接让她死亡也会被拦下 /
  Maids with the Soul Book now lose health and die only through normal damage handling; other mods that bypass it
  to kill her directly are blocked as well
- 星之魔女二阶段贴近目标后改为绕着目标横向移动出刀，不再原地站定；星影剑阵加入二阶段近战法术，近距离也会施放 /
  In her second phase the Stellar Witch now circles her target while striking at close range instead of standing
  still; Starshadow Sword Array joins her phase-two melee spells and is also cast at close range
- 星云核心掉落后悬浮在空中，不受重力影响 /
  The Nebula Core now floats in the air after it drops instead of falling
- 七星引路的全部伤害提高到原来的 1.5 倍 /
  All damage dealt by Seven-Star Guidance is now 1.5 times its previous value
- 三垣连星改为星之魔女的专属法术，不再能合成或从战利品获得 /
  Three Enclosures is now exclusive to the Stellar Witch and can no longer be crafted or looted
- 梦云水晶的随机效果黑名单默认加入铁魔法的雷暴效果；馥郁巧思的黑名单不变 /
  The Dreamcloud Crystal's random effect blacklist now includes Iron's Spells 'n Spellbooks' Thunderstorm effect
  by default; the Fragrant Ingenuity blacklist is unchanged
- 星途终岸第二段的展示底座换了位置，底座上的物品换成星锚珍珠 /
  In the second section of the Stellar Endshore, the display pedestal has moved and now holds a Staranchor Pearl

### 升级说明 / Upgrade Notes

- 网络协议已更新，客户端与服务端需一起升级 /
  The network protocol has changed; clients and servers must be updated together
- 未改动过的梦云水晶黑名单（`baubles.toml` 中的 `dreamCrystalEffectBlacklist`）会在启动时自动补上雷暴效果，自定义过的列表保持不变 /
  An unmodified Dreamcloud Crystal blacklist (`dreamCrystalEffectBlacklist` in `baubles.toml`) gains the
  Thunderstorm effect automatically on startup; customized lists are left unchanged
- 已生成的落樱厨舍不会更新陈设，观星塔木桶里的画与星途终岸的展示底座也不会改变，只影响新生成的结构 /
  Cherry Cabins that have already generated keep their old interior, and existing Starwatch Tower barrels and
  Stellar Endshore pedestals stay as they were; only newly generated structures are affected
- 星落之庭的新生成密度只作用于尚未生成的区块 /
  The new Starfall Garden density only applies to chunks that have not generated yet

---

## 1.9.1-neoforge

### 新增功能 / New Features

- 女仆饰品栏可装备 Goety 的帽子、冠冕与长袍，Goety 能识别女仆身上的套装效果；不洁圣冠的光环版与普通版效果相同，光环按优先级渲染 /
  Maid bauble slots now accept Goety hats, crowns and robes, and Goety recognizes their set effects on maids;
  the halo variant of the Unholy Hat works the same as the regular one, with its halo rendered by priority
- 女仆施放 Goety 法术时优先使用主手、其次副手的真实法杖，并获得其学派加成；双手没有法杖时，仅携带聚晶包也可施法，背包里的法杖不参与选择，整个施法过程使用同一根法杖 /
  Maids casting Goety spells prefer a real wand in the main hand, then the off hand, and benefit from its school
  bonuses; with neither hand holding a wand, a focus bag alone is enough to cast. Wands in the inventory are not
  selected, and the same wand is used throughout each cast
- 新增强力防友伤选项，可拦截绕过普通伤害事件、直接修改生命值等方式造成的友方伤害；在 `combat.toml` 中设置 `powerfulFriendlyFireProtection`，默认关闭 /
  Added powerful friendly-fire protection against allied damage that bypasses normal damage events, including
  direct health changes; configure `powerfulFriendlyFireProtection` in `combat.toml`. Disabled by default
- 女仆使用 UsefulMagic 时默认不再破坏地形；可在 `compat.toml` 中关闭 `usefulMagicMaidTerrainProtection` 以恢复原有规则，不影响玩家施法 /
  Maids using UsefulMagic no longer destroy terrain by default; disable `usefulMagicMaidTerrainProtection` in
  `compat.toml` to restore the original rules. Player spellcasting is unaffected
- 新增法术射表：女仆佩戴后坐下或骑乘时也会索敌施法 /
  Added the Spell Range Table: maids wearing it also find targets and cast spells while sitting or riding
- 新增结构落樱厨舍（需农夫乐事）与下界魔女足迹系列：玄武岩锻坊、绯红林屋、魂谷一隅、诡林栖所（需铁魔法）；未装铁魔法或 Goety 时改用不含其内容的模板，战利品中的可选模组物品缺失时整张战利品表仍然可用 /
  Added the Cherry Cabin (requires Farmer's Delight) and the Nether Enchantress' Footsteps structures: Basalt
  Forge, Crimson Cabin, Soul Valley Nook and Warped Perch (require Iron's Spells 'n Spellbooks); without Iron's
  Spells 'n Spellbooks or Goety a template without their content is used, and missing optional-mod loot entries
  no longer break the whole loot table
- 下界魔女足迹附带中英日三语的旅行日记，可以和其他旅行日记一样与星之魔女交换星陨石 /
  The Nether Enchantress' Footsteps come with travel journals in Chinese, English and Japanese, which can be
  exchanged with the Stellar Witch for a Star Meteorite like the other journals
- 妖精女仆咖啡厅换用新模板，坡地边缘自动补地基；安装妖怪们的飨宴（Youkais' Feasts）或妖怪们的归家（含 1.21 非官方移植版）之一即可生成 /
  The Fairy Maid Cafe uses a new template and generates with either Youkais' Feasts or Youkai's Homecoming
  (including its unofficial 1.21 port) installed, with foundations filled beneath slope edges
- 隐世女仆按玩家记录归属，每名玩家只会遇到一次隐世女仆；女仆转为物品或重新放出后保留身份；管理员可用 `/maidspell_retreat_maid status|reset <玩家 UUID>` 查询或重置 /
  Hidden Retreat maids are now tracked per player, so each player meets one only once; the maid keeps her identity
  after being turned into an item and released again; operators can query or reset a player's claim with
  `/maidspell_retreat_maid status|reset <player UUID>`
- 兼容 Explorer's Compass 与 FTB Quests：探险家指南针中独立归隐之地显示为可读名称；FTB Quests 中以归隐之地为目标的维度任务在任意玩家的独立归隐之地里都算完成 /
  Explorer's Compass and FTB Quests compatibility: private Retreat dimensions show a readable name in Explorer's
  Compass, and FTB Quests dimension tasks targeting The Retreat also complete in any player's private Retreat
- 星之魔女新增法术「掌心黑洞」「七星引路」「三垣连星」：掌心黑洞为她的专属法术；七星引路不能合成或从战利品获得，可向星之魔女交易卷轴；三垣连星可正常获取。交易卷轴固定为 1 级 /
  The Stellar Witch gains three new spells: Palm Black Hole, Seven-Star Guidance and Three Enclosures. Palm Black
  Hole is exclusive to her; Seven-Star Guidance cannot be crafted or looted, but its scroll can be traded from the
  Stellar Witch; Three Enclosures can be obtained normally. Traded scrolls are always level 1
- 星之魔女新增动态减伤：短时间内承受的伤害越高，后续伤害削减越多，受到高伤一击后的下一击也会减轻；护甲、动态减伤与隐身目标搜索可在配置中调整，挑战配置界面新增护甲选项 /
  The Stellar Witch gains adaptive damage reduction: the more damage she takes in a short time, the more later hits
  are reduced, and the hit after a heavy blow is lessened; her armor, adaptive reduction and invisible-target search
  are configurable, and the challenge configuration screen adds an armor option
- 星之魔女挑战胜利给予经验；誓约所需的常规胜利从三次改为两次，之后还需一场女仆零伤害且挑战者本人伤害占比超过 60% 的专属胜利 /
  Defeating the Stellar Witch in a challenge now awards experience; the oath now requires two regular victories
  instead of three, followed by a victory with no maid damage and over 60% of the damage dealt by the challenger
- 誓约进度按玩家保存，可跨星之魔女累计，死亡重生后保留并兼容旧实体计数；归星的工具提示显示当前进度与下一步提示 /
  Oath progress is saved per player, carries across Stellar Witches and respawns, and migrates legacy entity
  counters; Returning Star tooltips show current progress and the next step
- 新增隐藏进度「虚空之秘」：在星之魔女二阶段挑战失败时获得，首次触发会播放星锚珍珠教学；补充胜负、转阶段与誓约后的随机对话，以及寻找星锚珍珠的闲聊提醒 /
  Added the hidden Secret of the Void advancement for losing a challenge in the Stellar Witch's second phase,
  with a Staranchor Pearl lesson on first completion; added random dialogue for victories, defeats, phase
  transitions and life after the oath, plus ambient reminders to find a Staranchor Pearl
- 星锚珍珠使用时眩晕 6 格内的敌人 6 秒并打断其施法，女仆佩戴时挡下虚空伤害会眩晕 3 格内的敌人；玩家获得的虚空漫步延长至 35 秒，由虚空伤害免疫改为减免 95% 虚空伤害 /
  Using the Staranchor Pearl stuns enemies within 6 blocks for 6 seconds and interrupts their spellcasting, and when
  a maid wearing it blocks void damage, enemies within 3 blocks are stunned; the player's Void Walk now lasts
  35 seconds and reduces void damage by 95% instead of granting immunity
- 每个世界按种子在末地四个方向之一保证生成一座星途终岸，末地荒地也可自然生成 /
  Every world now guarantees one Stellar Endshore at one of four End locations chosen by seed, and it can also
  generate naturally in End Barrens
- 新增日文语言包，日记正文按当前分页排版；配置界面、部分结构实体与战利品名、《女仆与前文明研究记录》等内容暂以英文显示 /
  Added a Japanese translation with journals laid out to the current pagination; the configuration screen,
  some structure entities and loot names, Maids and the Previous Civilization: Research Records and other
  content still fall back to English
- 适配妖怪们的归家 1.21 非官方移植版：女仆可用弹幕、激光与各角色符卡战斗；梦云水晶联动配方在安装该模组时加入灵梦的大蝴蝶结 /
  Added support for the unofficial 1.21 port of Youkai's Homecoming: maids can fight with danmaku, lasers and each
  character's spell cards, and the Dreamcloud Crystal crossover recipe adds the Reimu Hairband when it is installed

### 修复 / Bug Fixes

- 修复寻风之铃飞行中存档重载后飞向世界原点的问题 /
  Fixed the Wind Seeking Bell flying toward the world origin after a save is reloaded mid-flight
- 修复喋血之心按原始伤害而非实际扣血量回复的问题 /
  Fixed Bleeding Heart healing based on raw damage instead of the health actually lost
- 修复女仆身上的效果被拦截后，下一个效果的属性修改丢失的问题 /
  Fixed the next effect's attribute modifiers being lost after an effect on a maid was blocked
- 修复法术战斗中女仆把友方或坐下待机的女仆当作目标的问题 /
  Fixed maids in spell combat targeting friendly maids or maids sitting on standby
- 混沌之书、烬血之戒、春花-返的结算时机与 1.20 版一致：混沌之书拆分伤害后取消原伤害，春花-返改为减免伤害 /
  Chaos Book, Ember Blood Ring and Spring Bloom: Return now resolve at the same point as in the 1.20 version:
  Chaos Book cancels the original damage after splitting it, and Spring Bloom: Return now reduces damage
- 修复发簪把被盾牌或受击间隔挡下的伤害转给主人的问题 /
  Fixed the Hairpin transferring damage to the owner even when it was blocked by a shield or hit cooldown
- 修复可选模组未安装时含其材料的配方报错的问题；梦云水晶跨模组祭坛配方补回纯净邪血与宝刀「付丧」结月 /
  Fixed recipes with optional-mod ingredients erroring when that mod is not installed; the Dreamcloud Crystal
  crossover altar recipe again requires Pure Unholy Blood and Noble -Tukumo- Violet
- 梦云水晶随机正面效果白名单默认值补回农夫乐事、Alex 系列、Cataclysm 等模组（仅影响新生成的配置） /
  Restored Farmer's Delight, Alex's mods, Cataclysm and other namespaces to the default Dreamcloud Crystal random
  beneficial effect whitelist (only affects newly generated configs)
- 修复主人变更后，依赖主人女仆列表的饰品效果仍按旧主人查找女仆的问题 /
  Fixed bauble effects that rely on an owner's maid list still looking up maids under the previous owner after
  the owner changed
- 紫荆银冠对其他模组直接改写血量造成的掉血同样生效 /
  Silver Cercis Crown now also applies to health loss caused by other mods writing health directly
- 修复女仆施放新生魔艺法术成功后没有音效的问题 /
  Fixed maids casting Ars Nouveau spells without playing the spell sound
- 修复女仆施放 UsefulMagic 爆裂魔法时蓄力完成却没有实际效果的问题，范围伤害按友方关系过滤目标 /
  Fixed maids finishing a UsefulMagic Explosion Magic charge without producing its effect; area damage now
  filters targets by ally relationships
- 修复女仆装备梦云水晶后立即打开 Curios 菜单可能因槽位数量不同步而断线的问题 /
  Fixed a possible disconnect from mismatched slot counts when opening the Curios menu immediately after
  equipping a maid with the Dreamcloud Crystal
- 阻止 CallResponse 铁笼捕获星之魔女等受保护的遭遇实体与装备锚定核心的女仆 /
  Prevented CallResponse cages from capturing protected encounter entities such as the Stellar Witch, or maids
  equipped with an Anchor Core
- 修复流转核心与法术强化核心的动画速度与 1.20 版不一致的问题 /
  Fixed the Flow Core and Spell Enhancement Core animation speeds differing from the 1.20 version
- 修复幻化项链切换款式时未校验背包槽位的问题 /
  Fixed the Transmog Necklace not validating inventory slots when switching styles
- 进出归隐之地的落点与 1.20 版一致：原坐标可站立就原地落下，否则落到地表，地表也不可站立时垫一块平台 /
  Entering and leaving The Retreat now places you as in the 1.20 version: you land in place if the original
  position is standable, otherwise on the surface, with a platform placed if the surface is not standable either
- 修复锚定核心在女仆失效或不在票据区块后仍保留强加载的问题；无主女仆也会被强加载 /
  Fixed the Anchor Core keeping chunks force-loaded after its maid became invalid or left the ticketed chunk;
  maids without an owner are now force-loaded as well
- 修复共享归隐之地多名玩家同时搜索隐世之境时结果可能串号的问题，搜索改为依次排队 /
  Fixed Hidden Retreat search results possibly going to the wrong player when several players searched at once in
  a shared Retreat; searches are now queued one at a time
- 修复寻风之铃在搜索结果返回前再次使用会另起一次搜索的问题，现在只提示仍在搜索 /
  Fixed using the Wind Seeking Bell again before its search finished starting another search; it now only reports
  that the search is still running
- 修复烬血之戒在生命超出上限时仍给增伤的问题，现在只按缺失生命加成 /
  Fixed the Ember Blood Ring granting bonus damage while health exceeded the maximum; the bonus now scales only with
  missing health
- 修复星落之庭补生成与其他结构重叠的问题，现在会避让其他结构的计划落点与已有结构 /
  Fixed retroactive Starfall Garden generation overlapping other structures; it now avoids planned and existing
  structures
- 修复星之魔女的最大生命值读数与实际不一致的问题 /
  Fixed the Stellar Witch reporting a maximum health that differed from its actual value
- 修复用刷怪蛋生成的星之魔女只有 1 点生命的问题 /
  Fixed the Stellar Witch spawned from a spawn egg having only 1 health
- 修复结构中生成的星之魔女战斗结束后归位到错误位置的问题 /
  Fixed the Stellar Witch generated in structures returning to the wrong position after combat
- 修复安装 FreeTerraForged 等改写主世界地形的模组后，归隐之地变成一片水的问题；隐世之境选址时确认脚下是实心地面 /
  Fixed The Retreat turning into open water with FreeTerraForged or other mods that rewrite overworld terrain;
  Hidden Retreats now check for solid ground when choosing a site
- 修复与 Legendary Monsters 同时安装时，其小型湮灭弹命中非生物实体导致崩溃的问题 /
  Fixed a crash when Legendary Monsters' small annihilation projectile hit a non-living entity

### 优化 / Improvements

- 星之魔女二阶段剑技连段更连贯：连段中途提前接下一式，最后一击播完整收招；动作没起就不造成近战伤害；每套连段收招后先放一次法术再起下一套 /
  The Stellar Witch's phase-two sword combos are smoother: mid-combo strikes chain early and only the final strike
  plays the full recovery; melee damage is dealt only when the attack animation actually starts; after each combo
  she casts a spell before starting the next one
- 星之魔女在非战斗状态或转阶段期间，不再因其他模组直接改写血量而掉血；非战斗状态下不会被其他生物当作目标 /
  The Stellar Witch no longer loses health from other mods writing her health directly while out of combat or
  during a phase transition, and other mobs no longer target her while she is out of combat
- 星之魔女正式挑战中不再消耗玩家护甲与副手物品的耐久 /
  Formal Stellar Witch challenges no longer wear down the player's armor and off-hand item durability
- 星之魔女二阶段基础承伤倍率默认由 0.5 调整为 0.8，与其他承伤倍率叠乘；已有配置保持原值 /
  The Stellar Witch's default phase-two base damage-taken multiplier increases from 0.5 to 0.8 and stacks with
  other damage multipliers; existing configurations retain their values
- 星云核心与特殊交易的奖励判定改为统计全部非挑战者伤害，包括女仆、召唤物、第三方和环境伤害；默认占比超过 60% 时限制奖励 /
  Nebula Core and special-trade eligibility now counts all damage not dealt by the challenger, including maids,
  summons, third parties and the environment; rewards are restricted when this share exceeds 60% by default
- 铁魔法雷暴保护施法者一方、无主且未参战的中立生物及友方载具乘客链；敌方女仆、宠物、召唤物和敌对骑手仍会被攻击，愤怒或正以玩家、女仆为目标的中立生物也照常落雷 /
  Iron's Spells 'n Spellbooks Thunderstorm protects the caster's allies, unowned noncombatants and allied vehicle
  and passenger chains; enemy maids, pets, summons and hostile riders remain valid targets, as do angry neutral
  mobs or those targeting a player or maid
- 结构女仆保留模板预设的永久效果，转为物品再放出后仍保留，被移除或覆盖后会自动补回 /
  Structure maids retain their template's permanent effects, including after being stored as items and released;
  removed or overridden preset effects are restored automatically
- 更新落樱厨舍与星落之庭的模板布置，星落之庭 9 号模板加入苔石路石神龛 /
  Updated the Cherry Cabin and Starfall Garden layouts; Starfall Garden template 9 now includes a Mossy Waystone shrine
- 星影剑阵改由单一控制器管理，剑数多时更流畅，并加入停顿、闪现与斩击连段；起手动画改为铁魔法的单手横斩 /
  Starshadow Sword Array is now driven by a single controller, runs more smoothly with many swords, and adds
  pauses, blinks and slash combos; its casting animation is now Iron's Spells 'n Spellbooks' one-handed slash
- 女仆佩戴梦云水晶攻击时不再使目标时停 1 秒，相关配置项移除；旧版本遗留的定身生物进入世界时自动恢复行动 /
  Maids wearing the Dreamcloud Crystal no longer freeze their targets for 1 second, and the related config option
  is removed; mobs left frozen by older versions regain their AI when they enter the world
- 混沌之书、破愈咒锋、梦云水晶的受伤前置效果对所有重写了受伤逻辑的模组生物生效，不再只限固定清单 /
  The pre-damage effects of Chaos Book, Wound Rime Blade and Dreamcloud Crystal now apply to every modded mob
  that overrides damage handling, instead of a fixed list
- 星落之庭不再限制生物群系；旧存档补生成改为分多个 tick 写入，开服不再长时间卡顿，写入失败或崩服累计 3 次后不再重试 /
  Starfall Garden is no longer restricted by biome; retroactive generation for existing worlds now writes over
  several ticks so server startup no longer stalls, and gives up after three failed or crashed attempts
- 新增星落之庭生成总开关：在 `worldgen.toml` 中设置 `enableStarfallGarden`，默认开启；关闭后停止自然生成与旧存档补生成 /
  Added `enableStarfallGarden` in `worldgen.toml`, enabled by default; disabling it stops both natural generation
  and retroactive generation in existing saves

### 升级说明 / Upgrade Notes

- 旧配置中未改动过的梦云水晶与馥郁巧思随机正面效果黑名单会自动补上 goety:explosive，自定义过的黑名单保持不变 /
  Unmodified Dreamcloud Crystal and Fragrant Ingenuity random beneficial effect blacklists in existing configs
  automatically gain goety:explosive; customized blacklists are left unchanged
- 如安装 Psi，需要 1.21.1-110 或更新版本 /
  If Psi is installed, version 1.21.1-110 or newer is required
- 如安装 UsefulMagic，需要 3.1.0 或更新版本；UsefulMagic 3.1.1 附带的 CooParticlesAPI 2.5.5.3 会导致专用服务器启动崩溃，属该库自身问题 /
  If UsefulMagic is installed, version 3.1.0 or newer is required; CooParticlesAPI 2.5.5.3, bundled with
  UsefulMagic 3.1.1, crashes dedicated servers on startup, which is an issue in that library
- 如安装农夫乐事，需要 1.3.0 或更新版本 /
  If Farmer's Delight is installed, version 1.3.0 or newer is required
- 如安装妖怪们的飨宴，需要 1.1.1 或更新版本 /
  If Youkais' Feasts is installed, version 1.1.1 or newer is required
- 梦云水晶不再支持玩家通过 Curios 佩戴，仅女仆可用；玩家饰品栏中的梦云水晶请在升级前取下 /
  Dreamcloud Crystal can no longer be worn by players through Curios and is now maid-only; remove it from
  player curio slots before upgrading
- 如安装妖怪们的归家的 1.21 非官方移植版，不能同时安装妖怪们的飨宴 /
  The unofficial 1.21 port of Youkai's Homecoming cannot be installed together with Youkais' Feasts
- 配置文件按功能拆分到 `config/touhou_little_maid_spell/` 下的 `combat.toml`、`baubles.toml`、`retreat.toml`、`compat.toml`、`boss.toml`、`worldgen.toml` 与 `client/ender_pocket.toml`；旧配置会自动迁移并保留备份 /
  Config files are split by feature into `combat.toml`, `baubles.toml`, `retreat.toml`, `compat.toml`, `boss.toml`
  and `worldgen.toml`, plus `client/ender_pocket.toml`, under `config/touhou_little_maid_spell/`; old configs are
  migrated automatically and backed up
- 网络协议已更新，客户端与服务端需一起升级 /
  The network protocol has changed, so clients and servers must upgrade together

---

## 1.9.0-neoforge

### 新增功能 / New Features

- 新增「星之魔女」Boss：两阶段挑战、自定义血条与音乐、星芒短剑挑战配置、奖励及誓约女仆 /
  Added the Stellar Witch boss with a two-phase challenge, custom boss bar and music, Starglint Dagger challenge
  settings, rewards and an oath that grants a Stellar Witch maid
- 新增观星术士与观星罗盘：观星术士提供交易，罗盘可在末地寻找星途终岸 /
  Added the Astro Mancer merchant and Starwatch Compass, which locates Stellar Endshore in the End
- 新增末地结构「观星塔」「星途终岸」，包含观星术士、星之魔女、战利品和日记 /
  Added Starwatch Tower and Stellar Endshore structures in the End, featuring the Astro Mancer, Stellar Witch,
  loot and journals
- 新增主世界结构「星落之庭」与「启程之地」「星途终岸」进度；每份存档只生成一座庭院，并支持旧存档补生成 /
  Added Starfall Garden in the Overworld and the Where the Journey Begins and Stellar Endshore advancements;
  one garden generates per save, with retroactive generation supported for existing worlds
- 新增 9 个星之魔女系列铁魔法法术，其中「伴星黑洞」「破法回响」可正常获取，其余 7 个为专属法术 /
  Added nine Stellar Witch spells for Iron's Spells 'n Spellbooks: Companion Black Hole and Spellbreaking Echo
  are normally obtainable, while the other seven are exclusive spells
- 新增星影长剑、星影法杖、星之魔女法帽、星芒短剑，以及星锚珍珠、星云核心、星陨石、仪式剑柄与归星 /
  Added Starshadow Longsword, Starshadow Staff, Stellar Witch's Hat, Starglint Dagger,
  Staranchor Pearl, Nebula Core, Star Meteorite, Ritual Hilt and Returning Star
- 梦云水晶支持玩家通过 Curios 佩戴，提供属性强化、伤害保护、冷却清除、复活、耐久修复与饰品组合效果；祭坛配方改用星云核心 /
  Dreamcloud Crystal can now be worn by players through Curios, granting attribute bonuses, damage protection,
  cooldown resets, revival, durability repair and bauble synergies; its altar recipes now use Nebula Core
- 末影腰包支持视距外与跨维度远程管理女仆、滚动列表，以及女仆状态栏、位置编辑与逐只显示开关；装备锚定核心的女仆可作为传送目标 /
  Ender Pocket now supports maid management at long distances and across dimensions, a scrollable list,
  a maid HUD with position editing and per-maid visibility, and teleportation to maids equipped with an Anchor Core
- 新增魔女足迹-绿洲、天体／流星／魔法酒狐／星空花海四幅画作、星荧花簇，以及女仆手册里的「万法皆通」分类与条目 /
  Added Enchantress' Footsteps - Oasis, four paintings (Astronomical Object, Falling Star, Magic Wine Fox and
  Starry Flower Sea), Starshine Flower Cluster and the Mastery of All Spells category and entries in the maid handbook

### 修复 / Bug Fixes

- 修复女仆施法中收纳、卸载、跨维度、死亡或复活后的法术状态与冷却清理，避免状态串到其他存档；修复部分施法动画 /
  Fixed spell-state and cooldown handling when maids are stored, unloaded, change dimensions, die or revive,
  prevented state leaking between saves and corrected casting animations
- 修复铁魔法白名单增益法术在战斗中指向敌人、施放后未恢复攻击目标的问题 /
  Fixed whitelisted Iron's Spells 'n Spellbooks buffs targeting enemies during combat and failing to restore
  the combat target afterward
- 修复女仆佩戴梦云水晶时在受击间隔内重复追加伤害、时停生物卸载或重启后永久失去 AI 的问题 /
  Fixed maid Dreamcloud Crystal attacks adding damage during blocked hits and frozen mobs permanently losing AI
  after unloading or restarting
- 修复饰品卸下、女仆离开世界与真正死亡后的残留状态；被复活救下时保留仍应有效的饰品状态 /
  Fixed residual bauble state after unequipping, leaving the world or actual death, while preserving valid
  bauble state when revival prevents death
- 修复锚定女仆存盘、跨维度与重启后的数据和区块加载；主人离线时也能更新女仆位置，并正确移除失效锚定记录 /
  Fixed anchored maid data and chunk loading across saves, dimension changes and restarts; maid positions
  now update while owners are offline, and stale anchor records are removed correctly
- 修复私人归隐之地随机种子未独立生效、隐世之境重复生成、寻风之铃搜索中心错误与强加载区块残留；修正共享模式首次进入提示 /
  Fixed private Retreat seeds not taking effect independently, duplicate Hidden Retreat generation,
  incorrect Wind Seeking Bell search origins and lingering forced chunks; corrected shared-mode entry messages
- 修复已有结构模板中的物品、流体、女仆步高、效果属性与椅子数据，修正隐世樱花树高度、魔女足迹地基层与挂画位置 /
  Fixed item, fluid, maid step-height, effect-attribute and chair data in existing structure templates,
  and corrected Hidden Cherry Tree height, Enchantress' Footsteps foundations and painting positions

### 优化 / Improvements

- 适配 Goety 3.1.4，完善六种法术联动的兼容与生命周期管理 /
  Added compatibility with Goety 3.1.4 and improved compatibility and lifecycle handling across six spell integrations
- 完善玩家、女仆、宠物、召唤物与法术实体的友方识别，支持实用魔法召唤物；铁魔法黑洞与雷暴遵循友方归属 /
  Improved ally resolution for players, maids, pets, summons and spell entities, including UsefulMagic summons;
  Iron's Spells 'n Spellbooks Black Hole and Thunderstorm now respect ally ownership
- 完善可选模组缺席时的结构、配方、标签与战利品加载；未安装铁魔法时，隐世之境相关箱子提供替代战利品 /
  Improved structure, recipe, tag and loot handling when optional mods are absent; relevant Hidden Retreat chests
  provide fallback loot without Iron's Spells 'n Spellbooks
- 完善结构、物品与配置的中英文文本，补充旅行日记、入魔骑士日记和《女仆与前文明研究记录》的本地化与分页 /
  Improved English and Chinese structure, item and configuration text, and localized and repaginated travel journals,
  the Corrupted Knight diary and Maids and the Previous Civilization: Research Records
- 创造模式物品栏拆分为「饰品」「杂项」两页；优化结构搜索缓存、结构检测频率与归隐数据回写 /
  Split creative inventory content into Baubles and Miscellaneous tabs; improved structure-search caching,
  structure detection frequency and Retreat data updates
- 新增专用服、集成服、共享归隐、最小依赖与真实客户端回归测试，覆盖法术、饰品、结构及远程管理 /
  Added dedicated-server, integrated-server, shared-Retreat, minimal-dependency and real-client regression
  tests covering spells, baubles, structures and remote management

### 升级说明 / Upgrade Notes

- 星之魔女、观星术士、观星塔、星途终岸及新增铁魔法装备与法术需要安装铁魔法；星落之庭和画作不依赖铁魔法 /
  Stellar Witch, Astro Mancer, Starwatch Tower, Stellar Endshore and the associated equipment and spells require
  Iron's Spells 'n Spellbooks; Starfall Garden and paintings do not
- 车万女仆最低版本为 1.5.3；使用其自带的精灵酒狐与圣女酒狐模型，并自动清理旧版内置模型包；新增「星之魔女酒狐」模型包 /
  Touhou Little Maid 1.5.3 or newer is required; its built-in Elf Wine Fox and Saint Wine Fox models replace
  the old bundled pack, which is cleaned up automatically; a Stellar Witch Winefox model pack is added
- 网络协议已更新，客户端与服务端需一起升级；旧版自动结盟配置已移除，遗留的自动结盟队伍会自动清理 /
  The network protocol has changed, so clients and servers must upgrade together; automatic-alliance
  configuration was removed, and legacy automatically created alliance teams are cleaned up

---

## 1.8.4-neoforge

### 新增功能 / New Features

- 新增「UsefulMagic」法术联动：女仆可携带法术袋（法术书）与法杖，自动为法术球配对并装载法杖后施放弹幕/魔法阵类法术，冷却依法杖真实数值计算 /
  Added UsefulMagic integration — maids can carry spell bags and wands, automatically pairing and loading magic orbs to
  cast danmaku/magic-circle spells, with cooldowns derived from the wand's real values

---

## 1.8.3-neoforge

### 新增功能 / New Features

- 新增弧光十字饰品：女仆装备时持续获得 10 级雷暴与神圣守护 / Added the Arc Cross bauble — the equipped maid continuously
  gains Thunderstorm X and Holy Protection X

### 修复 / Bug Fixes

- 修复馥郁巧思导致女仆无法放出的问题 / Fixed Fragrant Ingenuity preventing maids from being deployed
- 修复 Carry On 删除同步与锚定核心区块加载问题 / Fixed Carry On removal syncing and Anchor Core chunk loading
- 清理女仆死亡与复活时的残留状态 / Cleaned up residual state left on maid death and revival
- 清理运行时残留的法术数据与缓存 / Cleaned up leftover runtime spell data and caches

### 优化 / Improvements

- Goety 依赖切换到官方发布版（`maven.modrinth:goety` 3.0.3），并适配官方版的类与包路径变更 /
  Switched the Goety dependency to the official release (`maven.modrinth:goety` 3.0.3) and adapted the integration to its
  class and package changes
- 优化通用盟友归属判定 / Optimized the shared ally-ownership resolution
- 缓存月铃兰结构搜索结果以降低开销 / Cached Yue Linglan structure-search results to reduce overhead
- 调整圣遗礼拜堂（Relic Sanctum）结构 / Adjusted the Relic Sanctum structure

---

## 1.8.2-neoforge

### 修复 / Bug Fixes

- 修复浮波狐叶和融岩狐叶无法合成的问题 / Fixed Floating Fox Leaf and Molten Fox Leaf being uncraftable
- 修正 minecraft tag 目录命名为 1.21 单数形式（`block`/`item`），修复花朵、花盆相关标签不生效的问题 / Renamed minecraft tag
  directories to the 1.21 singular form (`block`/`item`), fixing flower and flower-pot tags not taking effect
- 移除客户端启动时的二次异步资源重载，避免与初始 reload 产生竞态导致客户端卡死 / Removed the redundant async resource reload
  on client startup to avoid a race with the initial reload that could freeze the client

### 新增功能 / New Features

- 双心链新增最大生效距离配置（默认 32 格），超出距离时伤害不再分摊给主人 / Double Heart Chain now has a configurable max
  effective distance (default 32 blocks) — damage is no longer shared with the owner beyond this range
- 新增伤害分摊致死的死亡消息 / Added death messages for damage-sharing kills

### 优化 / Improvements

- 锚定核心放行 Carry On 模组的拾取行为，允许被携带 / Anchor Core now allows Carry On pickup behavior

---

## 1.8.1-neoforge

### 新增功能 / New Features

- 新增「拔刀剑：重逢」联动，女仆可装备拔刀剑自动施放连段或直接剑技 / Added Slash Blade: Resharpened integration — maids can
  wield SlashBlades and auto-cast combo or direct techniques

### 修复 / Bug Fixes

- 修复专用服务端清理女仆铁魔法 recast 时的崩溃 / Fixed dedicated-server crash when cleaning up maid Iron's Spells 'n
  Spellbooks recasts
- 解除对 Curios 的强依赖，将 Curios 相关逻辑迁移至独立 compat 模块，未安装 Curios 时不再影响梦云水晶等饰品功能 / Removed
  hard dependency on Curios — Curios-related logic moved to a dedicated compat module so Dreamcloud Crystal and other
  baubles work without Curios installed
- 修复入魔骑士和暗影刺客战利品表加载异常 / Fixed loot table loading errors for Corrupted Knight and Shadow Assassin

### 优化 / Improvements

- 更新圣遗礼拜堂结构文件 / Updated Relic Sanctum structure file

---

## 1.8.0-neoforge

### 新增功能 / New Features

- 新增 Iron的法术与魔法书（铁魔法）联动 NPC：入魔骑士、暗影刺客、精灵守卫、圣素构造体，包含渲染、AI、生成、刷怪蛋、掉落与日记文本 /
  Added Iron's Spells 'n Spellbooks compatibility NPCs: Corrupted Knight, Shadow Assassin, Elf Templar and Holy
  Construct, with rendering, AI, spawning, spawn eggs, loot and diary text
- 新增大型结构：圣遗礼拜堂、精灵秘境、堕天圣堂，并适配 1.21 结构数据 / Added large structures: Relic Chapel, Elven Realm and
  Fallen Sanctum, with 1.21 structure data support
- 更新魔女足迹系列结构：蘑菇岛屋、林间栖所、墓园 / Updated Enchantress' Footsteps structures: Mushroom Island House, Woods
  Perch and Graveyard
- 新增默认精灵酒狐/圣女酒狐女仆模型包，供结构生成使用 / Added default Elf Wine Fox/Saint Wine Fox maid model pack for
  structure spawns
- 新增饰品：浮波狐叶、熔岩狐叶，支持女仆踏水/踏熔岩、轨迹方块、火焰保护与主人共享效果 / Added Floating Fox Leaf and Molten
  Fox Leaf baubles, supporting maid water/lava walking, trail blocks, fire protection and owner-shared effects
- 新增花朵与功能方块：猩红朱华、月铃兰、净墟幽兰、镇石及盆栽变体 / Added flowers and utility blocks: Scarlet Zhuhua, Yue
  Linglan, Jingxu Youlan, Suppression Stone and potted variants
-
月铃兰可为女仆提供恢复/抗性并指引精灵秘境，净墟幽兰可净化女仆负面效果并清除周围生物药水效果，镇石可阻止周围区块敌对生物自然生成 /
Yue Linglan grants maid Regeneration/Resistance and guides to Elven Realm, Jingxu Youlan cleanses maid harmful effects
and nearby mob effects, and Suppression Stone prevents nearby hostile natural spawns
- 新增全局友军识别系统，统一玩家、女仆、召唤物与投射物的归属判断 / Added a global ally resolver for players, maids, summons
  and projectiles
- 锚定核心新增非常规移除保护，可拦截异常移除、外部捕捉和实体转换并恢复被保护女仆 / Anchor Core now protects against hard
  removals, external capture and entity conversion, restoring protected maids

### 修复 / Bug Fixes

- 修复女仆对死亡或已移除实体继续施法的问题 / Fixed maids continuing to cast at dead or removed entities
- 修复新生魔艺（Ars Nouveau）、Psi 与铁魔法的女仆代理施法、召唤施法和重复施法兼容问题 / Fixed maid proxy casting, summon
  casting and recasting compatibility for Ars Nouveau, Psi and Iron's Spells 'n Spellbooks

### 优化 / Improvements

- 法术白名单命名统一（原蓝音符），调整铁魔法新版兼容与法术白名单目标逻辑 / Unified Spell Whitelist naming (formerly Blue
  Note) and adjusted new Iron's Spells 'n Spellbooks compatibility and target logic
- 优化多个模组兼容，包括铁魔法、诡厄巫法、新生魔艺与 Psi，并兼容最新版高版本巫术学 / Improved compatibility across multiple
  mods, including Iron's Spells 'n Spellbooks, Goety, Ars Nouveau and Psi, with support for the latest high-version Ars
  Nouveau
- 优化梦云水晶功能，增强非正面效果拦截和状态保护 / Improved Dreamcloud Crystal functionality, including harmful-effect
  blocking and state protection

---

## 1.7.3-neoforge

### 新增功能 / New Features

- 新增饰品：梦云水晶，包含合成表、效果黑白名单、负面效果免疫和真伤开关 / Added new bauble: Dreamcloud Crystal, with recipe, effect blacklist/whitelist, negative-effect immunity and true damage toggle
- 补充晋升光环的冰雹云转换效果 / Added hailstorm cloud conversion effect for Ascension Halo
- 新增「万法皆通」成就 / Added "Master of All Spells" advancement
- 旧版材质作为可选资源包提供 / Legacy textures provided as optional resource pack
- 新增 /hurt 调试命令和重置隐世之境额度命令 / Added /hurt debug command and Hidden Retreat quota reset command

### 修复 / Bug Fixes

- 修复女仆无法受到任何伤害的问题 (#46) / Fixed maid being unable to take any damage (#46)
- 修复女仆攻击目标不识别召唤物的问题 (#42) / Fixed maid attack target not recognizing summoned mobs (#42)
- 修复未安装铁魔法时无法启动的问题 / Fixed unable to launch without Iron's Spellbooks
- 修复归隐之地相关问题：错误调度主世界函数 (#41)、私人模式下无法限制隐世之境生成、与机械动力和瓦尔基里的兼容性 / Fixed multiple The Retreat issues: incorrect overworld function scheduling (#41), Hidden Retreat structure generation not restricted in private mode, compatibility with Create and Valkyrien Skies
- 修复发簪、双心之链、混沌之书等饰品在真伤场景下的兼容问题 / Fixed compatibility issues for Hairpin, Double Heart Chain, Chaos Book and other baubles under true damage
- 修复部分数据包、翻译键缺失和材质动画问题 / Fixed various datapack, missing translation key and texture animation issues

### 优化 / Improvements

- 同步 1.20 分支的饰品内容与兼容性改动 / Synced bauble content and compatibility changes from 1.20 branch
- 归隐之地传送逻辑优化，不再将玩家重生点设置到该维度 / The Retreat teleportation logic optimized, no longer sets player respawn point to this dimension
- 梦云水晶仇恨、tooltip 与状态追踪优化 / Dreamcloud Crystal aggro, tooltip and state tracking improvements
- 真伤实现调整并迁移至 coremod / True damage implementation refined and moved to coremod
- 一些性能优化和逻辑修复 / Various performance optimizations and logic fixes

---

## 1.7.0-neoforge

### 新增功能 / New Features

- 更新隐世之境结构，修改女仆模型 / Updated Hidden Retreat structure, modified maid model
- 诡厄巫法兼容（仅结构，聚晶功能暂未实现）/ Goety compatibility (structure only, focus crystal feature not yet implemented)
- 添加构建流水线 / Added build pipeline
- 寻风之铃渲染优化，修复不飞出问题 / Wind Seeking Bell rendering optimization, fixed projectile not launching issue
- 寻风之铃限制最大飞行高度 / Added maximum height limit to Wind Seeking Bell
- 归隐之地支持配置结构生成白名单 / The Retreat dimension now supports configurable structure generation whitelist
- 添加配置用于禁用归隐之地中敌对生物生成 / Added config option to disable hostile mob spawning in The Retreat
- 兼容 C2ME，保证隐世之境区块分配并发安全 / Added C2ME compatibility with concurrency-safe chunk allocation for Hidden
  Retreat

### 修复 / Bug Fixes

- 修复药水效果缺少引用问题 (#37) / Fixed missing potion effect reference issue (#37)
- 修复女仆妖精咖啡厅依赖 / Fixed Fairy Maid Cafe dependencies
- 修复寻风之铃不消耗的问题 / Fixed Wind Seeking Bell not being consumed
- 避免隐世之境在其他地方生成，允许隐世樱花树在隐世之境内生成 / Prevented Hidden Retreat from generating in unintended
  locations, allowed Hidden Cherry Trees to generate inside it
- 避免 locate 指令搜索隐世之境（避免可能的崩服）/ Prevented locate command from searching Hidden Retreat (avoids potential
  server crash)
- 避免可选模组未安装而发生类加载错误 / Prevented class loading errors when optional mods are not installed
- 处理 ServerLevelAccessor 避开渲染用的逻辑世界，修复与 Create 模组的兼容问题 / Handle ServerLevelAccessor to skip
  render-only logic levels, fixing compatibility with Create mod
- 移植 main 分支的关键 bug 修复 / Ported critical bug fixes from main branch

### 优化 / Improvements

- 优化隐世之境地形检测与寻风之铃搜索性能 / Optimized Hidden Retreat terrain detection and Wind Seeking Bell search
  performance
- 隐世樱花树生成添加水面检测，避免生成在水面上 / Added water surface detection when generating Hidden Cherry Trees to
  prevent floating on water
- 优化水域检测逻辑，优化 C2ME 兼容 / Optimized water area detection logic and C2ME compatibility
- 目标管理统一使用 Brain 的 ATTACK_TARGET 记忆 / Unified target management using Brain's ATTACK_TARGET memory
- 锚定核心白名单更新 / Updated Anchor Core whitelist
- 归隐之地维度参数调整 / Adjusted The Retreat dimension parameters
- 补充缺少的翻译键 / Added missing translation keys

---

## 1.6.5.2-neoforge

### 新增功能 / New Features

- 更新妖精女仆咖啡厅结构 / Updated Fairy Maid Cafe structure
- 更新远程法术图标 / Updated ranged spell icons

### 修复 / Bug Fixes

- 修复锚定核心女仆跟随消失问题 (#33) / Fixed issue where maids disappeared when following with Anchor Core (#33)
- 修复寻风之铃不消耗的问题 / Fixed Wind Seeking Bell not being consumed
- 避免女仆妖精咖啡厅女仆模型替换，修复结构 / Prevented Fairy Maid Cafe maid model replacement, fixed structure
- 避免隐世之境在其他地方生成，允许隐世樱花树在隐世之境生成 / Prevented Hidden Retreat from generating elsewhere, allowed
  Hidden Cherry Trees to generate in Hidden Retreat
- 避免 locate 指令搜索隐世之境（避免可能的崩服） / Prevented locate command from searching Hidden Retreat (avoiding
  potential server crashes)
- 避免可选模组未安装而发生类加载错误 / Prevented class loading errors when optional mods are not installed

### 优化 / Improvements

- 归隐之地维度调整 / Adjusted The Retreat dimension
- 传送到归隐之地时异步区块加载 / Asynchronous chunk loading when teleporting to The Retreat
- 锚定核心白名单更新 / Updated Anchor Core whitelist

---
