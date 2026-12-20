package island.wardrobe;

import java.lang.reflect.Proxy;
import com.mojang.math.Transformation;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Brightness;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.ClipContext;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.slf4j.LoggerFactory;
import java.util.regex.Pattern;
import static island.wardrobe.WardrobePreferences.EffectMode.FIXED;
import static island.wardrobe.WardrobePreferences.EffectMode.SHUFFLE_ALL;

final class KillEffects {
    private static final String EFFECT_DIRECTORY = "island_items/infinibag/elimination_effect";
    private static final String PART_DIRECTORY = "island_cosmetics/kill_effects";
    private static final String PATH = EFFECT_DIRECTORY + "/";
    private static final String PARTS = PART_DIRECTORY + "/";
    private record Catalog(int revision, List<Effect> effects, Map<String, Effect> byId) {}
    private static Catalog catalog;
    private static final String TRIDENT_EVENT = "cc.pe3epwithyou.trident.client.events.KillEvents";
    private static final org.slf4j.Logger LOG = LoggerFactory.getLogger("Island kill effects");
    private static final Pattern ICONS = Pattern.compile("[\\p{Co}\\p{Cf}]");
    private static final Pattern KILL_LINE = Pattern.compile(
            "^\\s*(?:\\[\\s*]\\s*)?([A-Za-z0-9_]{1,16}) was (slain|shot) by ([A-Za-z0-9_]{1,16})\\.(?:\\s*\\[\\+[^]\\r\\n]*])?\\s*$");
    record ChatKill(String victim, String killer, String kind) {}
    private static boolean listening;
    private record Sighting(Vec3 position, long tick) {}
    private static final Map<String, Sighting> sightings = new HashMap<>();
    private static final Map<String, Long> lastEffect = new HashMap<>();
    private static ClientLevel observedLevel;
    private enum Motion { DROP, RISE, EXPAND, SQUISH, BOUNCE }
    private record Prop(Display.ItemDisplay display, Vec3 anchor, long born, Motion motion, float scale, float yaw) {}
    private static final List<Prop> props = new ArrayList<>();
    private static boolean previewing;
    private static int nextPropId = Integer.MIN_VALUE;

    private enum Preset {
        CHICKEN_JOCKEY("Chicken Jockey", ParticleTypes.CLOUD, ParticleTypes.HAPPY_VILLAGER),
        DEATHS_CHEST("Death's Chest", ParticleTypes.SOUL, ParticleTypes.SMOKE),
        DYNAMITE_DROP("Dynamite Drop", ParticleTypes.FLAME, ParticleTypes.EXPLOSION),
        GRAVE_DROP("Grave Drop", ParticleTypes.ASH, ParticleTypes.POOF),
        HAMMER_DOWN("Hammer Down", ParticleTypes.CRIT, ParticleTypes.CLOUD),
        LIGHT_RING("Light Ring", ParticleTypes.END_ROD, ParticleTypes.WAX_ON),
        LIGHT_STRIKE("Light Strike", ParticleTypes.ELECTRIC_SPARK,
                ColorParticleOption.create(ParticleTypes.FLASH, 0xFFF0FCFF)),
        LOVE_HEART("Love Heart", ParticleTypes.HEART, ParticleTypes.CHERRY_LEAVES),
        SOUL_SUCKING("Soul Sucking", ParticleTypes.SOUL_FIRE_FLAME, ParticleTypes.SOUL),
        SPIDER_SQUISH("Spider Squish", ParticleTypes.ITEM_COBWEB, ParticleTypes.POOF),
        GENERIC("", ParticleTypes.ENCHANT, ParticleTypes.END_ROD);

        final String label;
        final ParticleOptions detail;
        final ParticleOptions accent;
        Preset(String label, ParticleOptions detail, ParticleOptions accent) {
            this.label = label;
            this.detail = detail;
            this.accent = accent;
        }
    }

    static final class Effect {
        private final String id;
        final String label;
        final Identifier icon;
        final Preset preset;
        final List<Identifier> parts;

        Effect(String path, Identifier icon, Map<String, List<Identifier>> packParts) {
            this.id = path.toUpperCase(Locale.ROOT);
            this.icon = icon;
            Preset match = Preset.GENERIC;
            for (var supplied : Preset.values()) {
                if (supplied != Preset.GENERIC && supplied.name().equals(id)) {
                    match = supplied;
                    break;
                }
            }
            preset = match;
            label = preset == Preset.GENERIC ? WardrobeScreen.titleCase(path.replace('/', ' ')) : preset.label;
            int slash = path.indexOf('/');
            String family = slash < 0 ? path : path.substring(0, slash);
            parts = packParts.getOrDefault(family, List.of());
        }

        String name() {
            return id;
        }

        static Effect find(String id) {
            return id == null ? null : catalog(Minecraft.getInstance()).byId().get(id);
        }

        boolean usesFallback() {
            return preset == Preset.GENERIC;
        }
    }

    private KillEffects() {}

    private static Catalog catalog(Minecraft client) {
        if (catalog != null && catalog.revision() == Wardrobe.resourceRevision) return catalog;
        return catalog = scanCatalog(client.getResourceManager(), Wardrobe.resourceRevision);
    }

    private static Catalog scanCatalog(net.minecraft.server.packs.resources.ResourceManager resources, int revision) {
        var parts = new HashMap<String, List<Identifier>>();
        resources.listResources("items/" + PART_DIRECTORY, KillEffects::isMccItem).keySet().stream()
                .map(Wardrobe::itemModelId).sorted().forEach(id -> {
                    String path = id.getPath().substring(PARTS.length());
                    int slash = path.indexOf('/');
                    String group = slash < 0 ? path : path.substring(0, slash);
                    var groupParts = parts.computeIfAbsent(group, ignored -> new ArrayList<>());
                    if (groupParts.size() < 8) groupParts.add(id);
                });
        parts.replaceAll((key, value) -> List.copyOf(value));
        var effects = resources.listResources("items/" + EFFECT_DIRECTORY, KillEffects::isMccItem).keySet().stream()
                .map(Wardrobe::itemModelId)
                .map(id -> new Effect(id.getPath().substring(PATH.length()), id, parts))
                .sorted(java.util.Comparator.comparing((Effect effect) -> effect.label).thenComparing(Effect::name))
                .toList();
        var byId = new HashMap<String, Effect>();
        for (var effect : effects) byId.put(effect.name(), effect);
        return new Catalog(revision, effects, Map.copyOf(byId));
    }

    private static boolean isMccItem(Identifier id) {
        return id.getNamespace().equals("mcc") && id.getPath().endsWith(".json");
    }

    static List<Effect> availableEffects(Minecraft client) {
        return catalog(client).effects();
    }

    static boolean available(Minecraft client, Effect effect) {
        return catalog(client).byId().containsKey(effect.name());
    }

    static boolean listening() {
        return listening;
    }

    @SuppressWarnings("unchecked")
    static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(KillEffects::trackPositions);
        TridentKillfeed.connect();
        ClientReceiveMessageEvents.ALLOW_GAME.register((message, overlay) -> {
            var client = Minecraft.getInstance();
            if (!overlay && IslandTools.isIsland(client)) {
                var kill = parseChatKill(message.getString());
                if (kill != null) {
                    TridentKillfeed.supplyMissingRow(client, kill);
                    onKill(client, kill.victim(), kill.killer(), kill.kind(), "Island message");
                }
            }
            return true;
        });
        LOG.info("Listening for local eliminations through Island kill messages");
        if (!FabricLoader.getInstance().isModLoaded("trident")) return;
        try {
            var events = Class.forName(TRIDENT_EVENT);
            var callback = Class.forName(TRIDENT_EVENT + "$KillEventCallback");
            var name = Class.forName(TRIDENT_EVENT + "$KillEventPlayer").getMethod("getName");
            var event = (Event<Object>) events.getMethod("getKILL").invoke(events.getField("INSTANCE").get(null));
            event.register(Proxy.newProxyInstance(callback.getClassLoader(), new Class<?>[]{callback},
                    (proxy, method, args) -> switch (method.getName()) {
                        case "onKill" -> {
                            if (args[1] != null) {
                                String victim = (String) name.invoke(args[0]);
                                String killer = (String) name.invoke(args[1]);
                                String kind = ((Enum<?>) args[2]).name();
                                var client = Minecraft.getInstance();
                                client.execute(() -> onKill(client, victim, killer, kind, "Trident"));
                            }
                            yield false;
                        }
                        case "toString" -> "Island Wardrobe kill listener";
                        case "hashCode" -> System.identityHashCode(proxy);
                        case "equals" -> proxy == args[0];
                        default -> throw new UnsupportedOperationException(method.getName());
                    }));
            listening = true;
            LOG.info("Subscribed to Trident elimination events");
        } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
            LoggerFactory.getLogger("Island Wardrobe").warn("Could not subscribe to Trident kills", error);
        }
    }

    static ChatKill parseChatKill(String message) {
        if (!message.contains(" was ")) return null;
        var match = KILL_LINE.matcher(ICONS.matcher(message).replaceAll(""));
        if (!match.matches()) return null;
        return new ChatKill(match.group(1), match.group(3), match.group(2).equals("shot") ? "RANGE" : "MELEE");
    }

    private static void onKill(Minecraft client, String victim, String killer, String kind, String source) {
        IslandActivity.elimination(client, victim, killer);
        var local = client.player;
        if (local == null || client.level == null || !IslandTools.isIsland(client) || !Wardrobe.preferences.overrides
                || !isLocalKill(local.getGameProfile().name(), victim, killer, kind)) return;
        var slot = Wardrobe.weapon(local.getMainHandItem());
        if (kind.equals("RANGE") && !ranged(slot)) slot = Wardrobe.weapon(local.getOffhandItem());
        var skin = (kind.equals("RANGE") ? ranged(slot) : kind.equals("MELEE")) ? Wardrobe.modelFor(slot) : null;
        long now = client.level.getGameTime();
        String key = victim.toLowerCase(Locale.ROOT);
        Long previous = lastEffect.get(key);
        if (observedLevel == client.level && previous != null && now - previous < 10) return;
        Effect effect = select(client, skin);
        if (effect == null) {
            rememberElimination(key, now);
            LOG.debug("Local elimination detected ({}, {}); no available effect selected", source, kind);
            return;
        }
        Vec3 position = null;
        for (var player : client.level.players()) {
            if (player != local && player.getGameProfile().name().equalsIgnoreCase(victim)) {
                position = player.position();
                break;
            }
        }
        if (position == null && observedLevel == client.level) {
            var seen = sightings.get(key);
            if (seen != null && now - seen.tick() <= 20) position = seen.position();
        }
        if (position != null) {
            rememberElimination(key, now);
            int models = play(client, effect, position);
            LOG.info("Local elimination effect {} spawned ({} 3D parts, {}, {})", effect.label, models, source, kind);
        } else {
            LOG.debug("Local elimination detected ({}, {}); {} skipped because the victim position was unavailable",
                    source, kind, effect.label);
        }
    }

    private static void rememberElimination(String key, long tick) {
        if (lastEffect.size() >= 128) lastEffect.clear();
        lastEffect.put(key, tick);
    }

    private static void trackPositions(Minecraft client) {
        if (observedLevel != client.level) {
            if (observedLevel != null) {
                for (var prop : props) removeProp(observedLevel, prop);
            }
            props.clear();
            observedLevel = client.level;
            sightings.clear();
            lastEffect.clear();
        }
        if (client.level != null && !props.isEmpty()) updateProps(client.level);
        var local = client.player;
        var prefs = Wardrobe.preferences;
        if (local == null || client.level == null || local.tickCount % 2 != 0 || !prefs.overrides
                || (prefs.killEffect.isEmpty() && prefs.effectMode == FIXED && prefs.killEffectBySkin.isEmpty())
                || !IslandTools.isIsland(client)) return;
        long now = client.level.getGameTime();
        sightings.values().removeIf(seen -> now - seen.tick() > 20);
        for (var player : client.level.players()) {
            if (player == local || player.isSpectator() || player.distanceToSqr(local) > 128 * 128) continue;
            String key = player.getGameProfile().name().toLowerCase(Locale.ROOT);
            if (sightings.size() < 128 || sightings.containsKey(key)) {
                sightings.put(key, new Sighting(player.position(), now));
            }
        }
    }

    static boolean isLocalKill(String local, String victim, String killer, String kind) {
        return local.equalsIgnoreCase(killer) && victim != null && !victim.equalsIgnoreCase(local)
                && !kind.equals("DISCONNECT") && !kind.equals("REVIVE");
    }

    private static boolean ranged(String slot) {
        return slot.equals("bows") || slot.equals("short_bows") || slot.contains("crossbow") || slot.equals("tridents");
    }

    private static Effect select(Minecraft client, Identifier skin) {
        var prefs = Wardrobe.preferences;
        var assigned = skin == null ? null : Effect.find(prefs.killEffectBySkin.get(skin.toString()));
        if (assigned != null && available(client, assigned)) return assigned;
        if (prefs.effectMode == FIXED) {
            var equipped = Effect.find(prefs.killEffect);
            return equipped != null && available(client, equipped) ? equipped : null;
        }
        var effects = availableEffects(client);
        List<Effect> pool = prefs.effectMode == SHUFFLE_ALL ? effects : effects.stream()
                .filter(effect -> prefs.favorite(effect.icon.toString())).toList();
        return pool.isEmpty() ? null : pool.get(ThreadLocalRandom.current().nextInt(pool.size()));
    }

    static boolean preview(Minecraft client, Effect effect) {
        var player = client.player;
        var level = client.level;
        if (player == null || level == null || effect == null || !available(client, effect)) return false;
        Vec3 direction = player.getLookAngle();
        Vec3 start = player.getEyePosition();
        Vec3 end = start.add(direction.scale(3));
        var hit = level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        double distance = Math.min(2.75, start.distanceTo(hit.getLocation()) - 0.25);
        if (distance < 0.55) return false;
        Vec3 horizontal = new Vec3(-direction.z, 0, direction.x).scale(0.31);
        Vec3 origin = start.add(direction.scale(distance)).add(horizontal).add(0, -0.65, 0);
        int models;
        previewing = true;
        try {
            models = play(client, effect, origin);
        } finally {
            previewing = false;
        }
        LOG.info("Kill effect preview {} spawned ({} 3D parts)", effect.label, models);
        return true;
    }

    private static int play(Minecraft client, Effect effect, Vec3 origin) {
        int before = props.size();
        var random = ThreadLocalRandom.current();
        for (int i = 0; i < (previewing ? 16 : 8); i++) {
            double angle = i * Math.PI / (previewing ? 8 : 4);
            double dx = Math.cos(angle);
            double dz = Math.sin(angle);
            double radius = effect.preset == Preset.LIGHT_RING ? 0.85 : random.nextDouble(0.12, 0.42);
            double height = effect.preset == Preset.LIGHT_STRIKE ? i * 0.16 : 0.3 + random.nextDouble(0.45);
            double speed = effect.preset == Preset.SOUL_SUCKING ? -0.09 : 0.09;
            client.particleEngine.createParticle(effect.preset.detail, origin.x + dx * radius, origin.y + height,
                    origin.z + dz * radius, dx * speed, random.nextDouble(0.02, 0.14), dz * speed);
        }
        client.particleEngine.createParticle(effect.preset.accent, origin.x, origin.y + 0.55, origin.z, 0, 0.07, 0);
        switch (effect.preset) {
            case DEATHS_CHEST -> {
                prop(client, "deaths_chest/body", origin, 0, 0.35, 0.58F, 0);
                prop(client, "deaths_chest/head", origin, 0, 0.72, 0.58F, 0);
            }
            case GRAVE_DROP -> {
                prop(client, "grave_drop/core", origin, 0, 0.23, 0.70F, 0);
                prop(client, "grave_drop/skull", origin, 0, 0.75, 0.50F, 0);
                for (int i = 1; i <= 3; i++) {
                    prop(client, "grave_drop/bone_" + i, origin, (i - 2) * 0.34, 0.25, 0.46F, i);
                }
            }
            case HAMMER_DOWN -> {
                prop(client, "hammer_down/hammer_left", origin, -0.36, 0.8, 0.65F, 0.5F);
                prop(client, "hammer_down/hammer_right", origin, 0.36, 0.8, 0.65F, -0.5F);
            }
            case LIGHT_STRIKE -> prop(client, "zeus_bolt/bolt", origin, 0, 1.1, 0.68F, 0);
            case LOVE_HEART -> localProp(client, "heart", origin, 0, 0.85, 0.96F, 0);
            case CHICKEN_JOCKEY -> localProp(client, "chicken_rider", origin, 0, 0.65, 0.98F, 0);
            case SPIDER_SQUISH -> localProp(client, "spider", origin, 0, 0.28, 1.08F, 0);
            case SOUL_SUCKING -> localProp(client, "soul", origin, 0, 0.72, 0.91F, 0);
            case LIGHT_RING -> localProp(client, "ring", origin, 0, 0.35, 1.50F, 0);
            case DYNAMITE_DROP -> modelProp(client, Identifier.fromNamespaceAndPath("mcc",
                    "island_cosmetics/general/accessory/dynamite_stick/bundle"), origin, 0, 0.50, 0.85F, 0);
            case GENERIC -> {
                for (int part = 0; part < effect.parts.size(); part++) {
                    float yaw = part * 6.2831855F / effect.parts.size();
                    double offset = part == 0 ? 0 : 0.28;
                    modelProp(client, effect.parts.get(part), origin.add(0, 0, Math.sin(yaw) * offset),
                            Math.cos(yaw) * offset, 0.55 + (part % 3) * 0.13, 0.72F, yaw);
                }
            }
        }
        return props.size() - before;
    }

    private static void localProp(Minecraft client, String path, Vec3 origin, double x, double y, float scale, float yaw) {
        modelProp(client, Identifier.fromNamespaceAndPath("island_wardrobe", "kill_effects/" + path),
                origin, x, y, scale, yaw);
    }

    private static void prop(Minecraft client, String path, Vec3 origin, double x, double y, float scale, float yaw) {
        modelProp(client, Identifier.fromNamespaceAndPath("mcc", "island_cosmetics/kill_effects/" + path),
                origin, x, y, scale, yaw);
    }

    private static void modelProp(Minecraft client, Identifier model, Vec3 origin, double x, double y,
                                  float scale, float yaw) {
        var level = client.level;
        if (level == null || props.size() >= 24) return;
        if (client.getResourceManager().getResource(model.withPath(id -> "items/" + id + ".json")).isEmpty()) return;
        var display = new Display.ItemDisplay(EntityType.ITEM_DISPLAY, level);
        while (level.getEntity(nextPropId) != null) nextPropId++;
        display.setId(nextPropId++);
        display.setItemStack(Wardrobe.preview(model));
        display.setItemTransform(ItemDisplayContext.NONE);
        display.setBrightnessOverride(new Brightness(15, 15));
        var motion = switch (model.getPath()) {
            case "kill_effects/heart", "kill_effects/soul" -> Motion.RISE;
            case "kill_effects/ring" -> Motion.EXPAND;
            case "kill_effects/spider" -> Motion.SQUISH;
            case "kill_effects/chicken_rider" -> Motion.BOUNCE;
            default -> Motion.DROP;
        };
        var prop = new Prop(display, origin.add(x, y, 0), level.getGameTime(), motion, previewing ? scale * 1.35F : scale, yaw);
        animate(prop, 0);
        level.addEntity(display);
        props.add(prop);
    }

    private static void updateProps(ClientLevel level) {
        for (var iterator = props.iterator(); iterator.hasNext();) {
            var prop = iterator.next();
            long age = level.getGameTime() - prop.born();
            if (age >= 23 || level.getEntity(prop.display().getId()) != prop.display()) {
                removeProp(level, prop);
                iterator.remove();
                continue;
            }
            animate(prop, age);
        }
    }

    private static void animate(Prop prop, long age) {
        double impact = Math.min(1, age / 7.0);
        float scale = prop.scale();
        float fade = Math.clamp((24 - age) / 5F, 0.10F, 1);
        float xz = scale;
        float y = scale;
        float yaw = prop.yaw();
        double height = 0;
        switch (prop.motion()) {
            case DROP -> height = 1.2 * (1 - impact * impact);
            case RISE -> {
                height = age * 0.045;
                yaw += age * 0.12F;
                xz = y = scale * Math.min(1, 0.45F + age * 0.12F);
            }
            case EXPAND -> xz *= Math.min(1.35F, 0.25F + age * 0.075F);
            case SQUISH -> {
                height = 0.85 * (1 - impact * impact);
                y *= 1 - 0.72F * Math.clamp((age - 6) / 5F, 0, 1);
                xz *= 1.10F;
            }
            case BOUNCE -> {
                height = Math.abs(Math.sin(age * 0.30)) * Math.max(0, 0.72 - age * 0.026);
                yaw += age * 0.10F;
            }
        }
        Vec3 position = prop.anchor().add(0, height, 0);
        prop.display().setPos(position.x, position.y, position.z);
        prop.display().setTransformation(new Transformation(new Vector3f(), new Quaternionf().rotationY(yaw),
                new Vector3f(xz * fade, y * fade, xz * fade), new Quaternionf()));
    }

    private static void removeProp(ClientLevel level, Prop prop) {
        int id = prop.display().getId();
        if (level.getEntity(id) == prop.display()) level.removeEntity(id, Entity.RemovalReason.DISCARDED);
    }
}
