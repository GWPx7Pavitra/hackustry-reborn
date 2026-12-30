package hackustry.content;

import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.math.*;
import arc.struct.*;
import arc.util.*;
import hackustry.game.*;
import mindustry.*;
import mindustry.entities.*;
import mindustry.entities.bullet.*;
import mindustry.game.*;
import mindustry.gen.*;
import mindustry.graphics.*;
import mindustry.type.*;
import mindustry.world.*;
import mindustry.world.blocks.defense.*;
import mindustry.world.blocks.storage.*;

/** Shared invincible helper methods and reusable mode-aware cheat block build behaviors. */
public final class HackusatedBuildBase {
    public static final Color CYAN = Color.valueOf("3df5e6");
    public static final Color MAGENTA = Color.valueOf("ff4fd8");
    public static final Color GOLD = Color.valueOf("ffd65c");

    private HackusatedBuildBase() {}

    public static boolean isInvincible() {
        return PlayModePolicy.isAllowed(PlayModePolicy.Action.INDESTRUCTIBLE_DEFENSES);
    }

    public static void stayAlive(Building b) {
        if (!isInvincible()) return;
        b.dead = false;
        b.health = b.maxHealth;
    }

    public static boolean allowRemove(Building b) {
        return !isInvincible() || Groups.isClearing || Vars.state.isMenu() || b.tile == null || b.tile.block() != b.block;
    }

    /** Base class for mode-aware standalone custom buildings (vulnerable in Campaign/Assisted, invincible in Unrestricted/Legacy). */
    public static class InvincibleBuilding extends Building {
        @Override public void updateTile() { stayAlive(this); }
        @Override public void draw() { Draw.rect(block.region, x, y); }
        @Override public boolean collision(Bullet other) {
            if (!isInvincible()) return super.collision(other);
            return true;
        }
        @Override public void damage(float d) { if (isInvincible()) stayAlive(this); else super.damage(d); }
        @Override public void damage(float d, boolean e) { if (isInvincible()) stayAlive(this); else super.damage(d, e); }
        @Override public void damage(Team s, float d) { if (isInvincible()) stayAlive(this); else super.damage(s, d); }
        @Override public void damage(Bullet b, Team s, float d) { if (isInvincible()) stayAlive(this); else super.damage(b, s, d); }
        @Override public void damagePierce(float a) { if (isInvincible()) stayAlive(this); else super.damagePierce(a); }
        @Override public void damagePierce(float a, boolean e) { if (isInvincible()) stayAlive(this); else super.damagePierce(a, e); }
        @Override public void damageContinuous(float a) { if (isInvincible()) stayAlive(this); else super.damageContinuous(a); }
        @Override public void damageContinuousPierce(float a) { if (isInvincible()) stayAlive(this); else super.damageContinuousPierce(a); }
        @Override public void damageArmorMult(float a, float m) { if (isInvincible()) stayAlive(this); else super.damageArmorMult(a, m); }
        @Override public void damageArmorMult(float a, float m, boolean e) { if (isInvincible()) stayAlive(this); else super.damageArmorMult(a, m, e); }
        @Override public void damageContinuousArmorMult(float a, float m) { if (isInvincible()) stayAlive(this); else super.damageContinuousArmorMult(a, m); }
        @Override public void kill() { if (isInvincible()) stayAlive(this); else super.kill(); }
        @Override public void killed() { if (isInvincible()) stayAlive(this); else super.killed(); }
        @Override public void remove() { if (allowRemove(this)) super.remove(); else stayAlive(this); }
    }

    /** Mode-aware WallBuild supporting bullet absorption & clean deconstruction. */
    public static class InvincibleWallBuild extends Wall.WallBuild {
        public InvincibleWallBuild(Wall parent) {
            parent.super();
        }
        @Override public void updateTile() { super.updateTile(); stayAlive(this); }
        @Override public boolean collision(Bullet other) {
            if (!isInvincible()) return super.collision(other);
            return true;
        }
        @Override public void damage(float d) { if (isInvincible()) stayAlive(this); else super.damage(d); }
        @Override public void damage(float d, boolean e) { if (isInvincible()) stayAlive(this); else super.damage(d, e); }
        @Override public void damage(Team s, float d) { if (isInvincible()) stayAlive(this); else super.damage(s, d); }
        @Override public void damage(Bullet b, Team s, float d) { if (isInvincible()) stayAlive(this); else super.damage(b, s, d); }
        @Override public void damagePierce(float a) { if (isInvincible()) stayAlive(this); else super.damagePierce(a); }
        @Override public void damagePierce(float a, boolean e) { if (isInvincible()) stayAlive(this); else super.damagePierce(a, e); }
        @Override public void damageContinuous(float a) { if (isInvincible()) stayAlive(this); else super.damageContinuous(a); }
        @Override public void damageContinuousPierce(float a) { if (isInvincible()) stayAlive(this); else super.damageContinuousPierce(a); }
        @Override public void damageArmorMult(float a, float m) { if (isInvincible()) stayAlive(this); else super.damageArmorMult(a, m); }
        @Override public void damageArmorMult(float a, float m, boolean e) { if (isInvincible()) stayAlive(this); else super.damageArmorMult(a, m, e); }
        @Override public void damageContinuousArmorMult(float a, float m) { if (isInvincible()) stayAlive(this); else super.damageContinuousArmorMult(a, m); }
        @Override public void kill() { if (isInvincible()) stayAlive(this); else super.kill(); }
        @Override public void killed() { if (isInvincible()) stayAlive(this); else super.killed(); }
        @Override public void remove() { if (allowRemove(this)) super.remove(); else stayAlive(this); }
    }

    /**
     * Indestructible reflecting wall with guaranteed (damage-independent) deflection for eligible
     * projectiles and counter-lightning. Uses a bounded bullet-id counter to prevent recursive
     * ping-pong reflections between opposing mirror walls.
     */
    public static class ReflectWallBuild extends InvincibleWallBuild {
        private static final int MAX_TRACKED_BULLETS = 2048;
        private static final int MAX_REFLECTIONS_PER_BULLET = 1;
        private static final IntIntMap reflectCounts = new IntIntMap();

        public static void clearReflectionHistory() {
            reflectCounts.clear();
        }

        public static int reflectionCount(Bullet bullet) {
            return bullet == null ? 0 : reflectCounts.get(bullet.id, 0);
        }

        public static boolean isReflectable(Bullet bullet) {
            if (bullet == null || bullet.type == null || bullet.vel == null) return false;
            if (!bullet.type.reflectable) return false;
            // Mindustry defaults BulletType.reflectable = true even on beam/hitscan/lightning types.
            if (bullet.type instanceof LaserBulletType
                || bullet.type instanceof ContinuousBulletType
                || bullet.type instanceof PointBulletType
                || bullet.type instanceof LightningBulletType) {
                return false;
            }
            return bullet.vel.len() > 0.1f;
        }

        public ReflectWallBuild(Wall parent) {
            super(parent);
        }

        @Override
        public boolean collision(Bullet other) {
            if (!isInvincible()) return super.collision(other);
            stayAlive(this);
            hit = 1f;
            if (other == null) return true;

            // Ignore bullets already owned by this wall or friendly/already-reflected projectiles.
            if (other.owner == this || other.team == this.team) return false;

            int priorReflections = reflectCounts.get(other.id, 0);
            if (priorReflections >= MAX_REFLECTIONS_PER_BULLET) {
                return true;
            }

            Wall wall = (Wall) block;
            if (wall.lightningChance > 0f && !Vars.net.client() && Mathf.chance(wall.lightningChance)) {
                Lightning.create(team, wall.lightningColor, wall.lightningDamage, x, y, other.rotation() + 180f, wall.lightningLength);
                if (!Vars.headless && wall.lightningSound != null && tile != null) {
                    wall.lightningSound.at(tile, Mathf.random(0.9f, 1.1f));
                }
            }

            if (!isReflectable(other)) {
                return true;
            }

            if (!Vars.headless && wall.deflectSound != null && tile != null) {
                wall.deflectSound.at(tile, Mathf.random(0.9f, 1.1f));
            }
            other.trns(-other.vel.x, -other.vel.y);
            float penX = Math.abs(x - other.x);
            float penY = Math.abs(y - other.y);
            if (penX > penY) {
                other.vel.x *= -1f;
            } else {
                other.vel.y *= -1f;
            }
            other.owner = this;
            other.team = this.team;
            other.time += 1f;

            if (reflectCounts.size >= MAX_TRACKED_BULLETS) {
                reflectCounts.clear();
            }
            reflectCounts.put(other.id, priorReflections + 1);
            return false;
        }
    }

    /** Mode-aware StorageBuild preserving full vanilla core merging, detaching, deconstruction, and reload rules. */
    public static class InvincibleStorageBuild extends StorageBlock.StorageBuild {
        public InvincibleStorageBuild(StorageBlock parent) {
            parent.super();
        }
        @Override public void draw() {
            Building ref = linkedCore != null ? linkedCore : this;
            float frac = 0f;
            if (ref.items != null && ref.block != null && ref.block.itemCapacity > 0) {
                int cap = ref.block.itemCapacity;
                int max = 0;
                for (Item it : Vars.content.items()) {
                    int c = ref.items.get(it);
                    if (c > max) max = c;
                }
                frac = arc.math.Mathf.clamp(max / (float) cap);
            }
            if (frac < 0.01f) Draw.color(0.70f, 0.72f, 0.78f);
            Draw.rect(block.region, x, y);
            Draw.color();
            if (frac >= 0.01f) {
                float half = block.size * Vars.tilesize * 0.42f;
                float barH = half * 1.6f * frac;
                Color col = frac >= 0.90f ? GOLD : CYAN;
                Draw.color(col, 0.75f);
                Fill.rect(x - half + 1.4f, y - half * 0.8f + barH * 0.5f, 1.8f, barH);
                if (frac >= 0.90f) {
                    Draw.color(GOLD, 0.35f + 0.3f * arc.math.Mathf.absin(Time.time, 6f, 1f));
                    Lines.stroke(1.3f);
                    Lines.square(x, y, half);
                }
                Draw.reset();
            }
        }
        @Override public void damage(float d) { if (isInvincible()) stayAlive(this); else super.damage(d); }
        @Override public void damage(float d, boolean e) { if (isInvincible()) stayAlive(this); else super.damage(d, e); }
        @Override public void damage(Team s, float d) { if (isInvincible()) stayAlive(this); else super.damage(s, d); }
        @Override public void damage(Bullet b, Team s, float d) { if (isInvincible()) stayAlive(this); else super.damage(b, s, d); }
        @Override public void damagePierce(float a) { if (isInvincible()) stayAlive(this); else super.damagePierce(a); }
        @Override public void damagePierce(float a, boolean e) { if (isInvincible()) stayAlive(this); else super.damagePierce(a, e); }
        @Override public void damageContinuous(float a) { if (isInvincible()) stayAlive(this); else super.damageContinuous(a); }
        @Override public void damageContinuousPierce(float a) { if (isInvincible()) stayAlive(this); else super.damageContinuousPierce(a); }
        @Override public void damageArmorMult(float a, float m) { if (isInvincible()) stayAlive(this); else super.damageArmorMult(a, m); }
        @Override public void damageArmorMult(float a, float m, boolean e) { if (isInvincible()) stayAlive(this); else super.damageArmorMult(a, m, e); }
        @Override public void damageContinuousArmorMult(float a, float m) { if (isInvincible()) stayAlive(this); else super.damageContinuousArmorMult(a, m); }
        @Override public void kill() { if (isInvincible()) stayAlive(this); else super.kill(); }
        @Override public void killed() { if (isInvincible()) stayAlive(this); else super.killed(); }
        @Override public void remove() { if (allowRemove(this)) super.remove(); else stayAlive(this); }
    }

    /** Mode-aware DPS meter wall that tracks live damage/sec and displays it floating above the tile. */
    public static class DpsWallBuild extends Wall.WallBuild {
        private float accumDamage = 0f;
        private float windowTimer = 0f;
        private float lastDps = 0f;
        private float totalDamage = 0f;

        public DpsWallBuild(Wall parent) {
            parent.super();
        }

        private void record(float amount) {
            if (amount > 0f && !Float.isNaN(amount) && !Float.isInfinite(amount)) {
                accumDamage += amount;
                totalDamage += amount;
            }
            stayAlive(this);
        }

        @Override
        public void updateTile() {
            super.updateTile();
            stayAlive(this);
            windowTimer += Time.delta / 60f;
            if (windowTimer >= 1f) {
                lastDps = accumDamage / windowTimer;
                accumDamage = 0f;
                windowTimer = 0f;
            }
        }

        @Override
        public void draw() {
            Draw.rect(block.region, x, y);
            if (lastDps > 0f || totalDamage > 0f) {
                Draw.z(Layer.overlayUI);
                float worldY = y + block.size * 4f + 4f;
                String text = format(lastDps) + " DPS";
                var font = mindustry.ui.Fonts.outline;
                boolean wasScaled = font.usesIntegerPositions();
                float oldScaleX = font.getData().scaleX;
                float oldScaleY = font.getData().scaleY;
                try {
                    font.setUseIntegerPositions(false);
                    font.getData().setScale(0.22f);
                    font.setColor(GOLD);
                    font.draw(text, x, worldY, Align.center);
                } finally {
                    font.getData().setScale(oldScaleX, oldScaleY);
                    font.setUseIntegerPositions(wasScaled);
                }
                Draw.reset();
            }
        }

        private String format(float v) {
            if (v >= 1_000_000f) return Strings.fixed(v / 1_000_000f, 1) + "M";
            if (v >= 1_000f) return Strings.fixed(v / 1_000f, 1) + "K";
            return Strings.fixed(v, 0);
        }

        @Override public boolean collision(Bullet other) {
            if (other != null) record(other.damage);
            return isInvincible() || super.collision(other);
        }
        @Override public void damage(float d) { record(d); if (!isInvincible()) super.damage(d); }
        @Override public void damage(float d, boolean e) { record(d); if (!isInvincible()) super.damage(d, e); }
        @Override public void damage(Team s, float d) { record(d); if (!isInvincible()) super.damage(s, d); }
        @Override public void damage(Bullet b, Team s, float d) { record(d); if (!isInvincible()) super.damage(b, s, d); }
        @Override public void damagePierce(float a) { record(a); if (!isInvincible()) super.damagePierce(a); }
        @Override public void damagePierce(float a, boolean e) { record(a); if (!isInvincible()) super.damagePierce(a, e); }
        @Override public void damageContinuous(float a) { record(a); if (!isInvincible()) super.damageContinuous(a); }
        @Override public void damageContinuousPierce(float a) { record(a); if (!isInvincible()) super.damageContinuousPierce(a); }
        @Override public void damageArmorMult(float a, float m) { record(a); if (!isInvincible()) super.damageArmorMult(a, m); }
        @Override public void damageArmorMult(float a, float m, boolean e) { record(a); if (!isInvincible()) super.damageArmorMult(a, m, e); }
        @Override public void damageContinuousArmorMult(float a, float m) { record(a); if (!isInvincible()) super.damageContinuousArmorMult(a, m); }
        @Override public void kill() { if (isInvincible()) stayAlive(this); else super.kill(); }
        @Override public void killed() { if (isInvincible()) stayAlive(this); else super.killed(); }
        @Override public void remove() { if (allowRemove(this)) super.remove(); else stayAlive(this); }
    }

    /** Shared CoreBuild for Omega Core, Hyperion Nexus Core, and Chrono Micro Core (mode-aware vulnerability & refills). */
    public static class CheatCoreBuild extends CoreBlock.CoreBuild {
        private final float auraRange;
        private final Color ringColor;
        private float passiveTimer = 0f;

        public CheatCoreBuild(CoreBlock parent, float auraRange, Color ringColor) {
            parent.super();
            this.auraRange = auraRange;
            this.ringColor = ringColor;
        }

        @Override
        public void updateTile() {
            super.updateTile();
            stayAlive(this);
            if (Vars.net.client()) return;

            passiveTimer += Time.delta;
            if (passiveTimer >= 30f) {
                passiveTimer = 0f;
                if (items != null) {
                    if (PlayModePolicy.isAllowed(PlayModePolicy.Action.ALL_ITEM_REFILL)) {
                        if (HackusatedBlocks.omegaCoreAutoRefill) {
                            for (Item item : Vars.content.items()) {
                                if (items.get(item) < storageCapacity) {
                                    items.set(item, storageCapacity);
                                }
                            }
                        }
                    } else if (PlayModePolicy.currentMode() == PlayModePolicy.Mode.ASSISTED
                        && PlayModePolicy.isAllowed(PlayModePolicy.Action.DISCOVERED_ITEM_REFILL)) {
                        // Assisted mode: replenish ONLY legitimately unlocked/discovered items (never alwaysUnlocked bypasses).
                        for (Item item : Vars.content.items()) {
                            if (!PlayModePolicy.isLegitimatelyDiscovered(item)) continue;
                            int cur = items.get(item);
                            if (cur < storageCapacity) {
                                items.set(item, Math.min(storageCapacity, cur + 10));
                            }
                        }
                    }
                }
                boolean doHeal = PlayModePolicy.isAllowed(PlayModePolicy.Action.INDESTRUCTIBLE_DEFENSES)
                    ? HackusatedBlocks.omegaCoreAuraHeal
                    : PlayModePolicy.isAllowed(PlayModePolicy.Action.PASSIVE_CORE_HEAL);
                if (doHeal && Vars.indexer != null) {
                    Vars.indexer.eachBlock(this, auraRange, Building::damaged, b -> b.heal(b.maxHealth()));
                }
            }
        }

        @Override
        public void draw() {
            Draw.rect(block.region, x, y);
            float pulse = 0.25f + 0.15f * arc.math.Mathf.absin(Time.time, 8f, 1f);
            Draw.color(ringColor, pulse);
            Lines.stroke(2f);
            Lines.circle(x, y, block.size * 2.5f + arc.math.Mathf.absin(Time.time, 8f, 2f));
            Draw.reset();
        }

        @Override public void damage(float d) { if (isInvincible()) stayAlive(this); else super.damage(d); }
        @Override public void damage(float d, boolean e) { if (isInvincible()) stayAlive(this); else super.damage(d, e); }
        @Override public void damage(Team s, float d) { if (isInvincible()) stayAlive(this); else super.damage(s, d); }
        @Override public void damage(Bullet b, Team s, float d) { if (isInvincible()) stayAlive(this); else super.damage(b, s, d); }
        @Override public void damagePierce(float a) { if (isInvincible()) stayAlive(this); else super.damagePierce(a); }
        @Override public void damagePierce(float a, boolean e) { if (isInvincible()) stayAlive(this); else super.damagePierce(a, e); }
        @Override public void damageContinuous(float a) { if (isInvincible()) stayAlive(this); else super.damageContinuous(a); }
        @Override public void damageContinuousPierce(float a) { if (isInvincible()) stayAlive(this); else super.damageContinuousPierce(a); }
        @Override public void damageArmorMult(float a, float m) { if (isInvincible()) stayAlive(this); else super.damageArmorMult(a, m); }
        @Override public void damageArmorMult(float a, float m, boolean e) { if (isInvincible()) stayAlive(this); else super.damageArmorMult(a, m, e); }
        @Override public void damageContinuousArmorMult(float a, float m) { if (isInvincible()) stayAlive(this); else super.damageContinuousArmorMult(a, m); }
        @Override public void kill() { if (isInvincible()) stayAlive(this); else super.kill(); }
        @Override public void killed() { if (isInvincible()) stayAlive(this); else super.killed(); }
        @Override public void remove() { if (allowRemove(this)) super.remove(); else stayAlive(this); }
    }
}
