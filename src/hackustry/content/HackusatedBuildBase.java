package hackustry.content;

import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.util.*;
import mindustry.*;
import mindustry.game.*;
import mindustry.gen.*;
import mindustry.graphics.*;
import mindustry.type.*;
import mindustry.world.*;
import mindustry.world.blocks.defense.*;
import mindustry.world.blocks.storage.*;

/** Shared invincible helper methods and reusable cheat block build behaviors. */
public final class HackusatedBuildBase {
    public static final Color CYAN = Color.valueOf("3df5e6");
    public static final Color MAGENTA = Color.valueOf("ff4fd8");
    public static final Color GOLD = Color.valueOf("ffd65c");

    private HackusatedBuildBase() {}

    public static void stayAlive(Building b) {
        b.dead = false;
        b.health = b.maxHealth;
    }

    public static boolean allowRemove(Building b) {
        return Groups.isClearing || Vars.state.isMenu() || b.tile == null || b.tile.block() != b.block;
    }

    /** Base class for invincible standalone custom cheat buildings. */
    public static class InvincibleBuilding extends Building {
        @Override public void updateTile() { stayAlive(this); }
        @Override public void draw() { Draw.rect(block.region, x, y); }
        @Override public boolean collision(Bullet other) { return true; }
        @Override public void damage(float d) { stayAlive(this); }
        @Override public void damage(float d, boolean e) { stayAlive(this); }
        @Override public void damage(Team s, float d) { stayAlive(this); }
        @Override public void damage(Bullet b, Team s, float d) { stayAlive(this); }
        @Override public void damagePierce(float a) { stayAlive(this); }
        @Override public void damagePierce(float a, boolean e) { stayAlive(this); }
        @Override public void damageContinuous(float a) { stayAlive(this); }
        @Override public void damageContinuousPierce(float a) { stayAlive(this); }
        @Override public void damageArmorMult(float a, float m) { stayAlive(this); }
        @Override public void damageArmorMult(float a, float m, boolean e) { stayAlive(this); }
        @Override public void damageContinuousArmorMult(float a, float m) { stayAlive(this); }
        @Override public void kill() { stayAlive(this); }
        @Override public void killed() { stayAlive(this); }
        @Override public void remove() { if (allowRemove(this)) super.remove(); else stayAlive(this); }
    }

    /** Indestructible WallBuild supporting bullet absorption & clean deconstruction. */
    public static class InvincibleWallBuild extends Wall.WallBuild {
        public InvincibleWallBuild(Wall parent) {
            parent.super();
        }
        @Override public void updateTile() { super.updateTile(); stayAlive(this); }
        @Override public boolean collision(Bullet other) { return true; }
        @Override public void damage(float d) { stayAlive(this); }
        @Override public void damage(float d, boolean e) { stayAlive(this); }
        @Override public void damage(Team s, float d) { stayAlive(this); }
        @Override public void damage(Bullet b, Team s, float d) { stayAlive(this); }
        @Override public void damagePierce(float a) { stayAlive(this); }
        @Override public void damagePierce(float a, boolean e) { stayAlive(this); }
        @Override public void damageContinuous(float a) { stayAlive(this); }
        @Override public void damageContinuousPierce(float a) { stayAlive(this); }
        @Override public void damageArmorMult(float a, float m) { stayAlive(this); }
        @Override public void damageArmorMult(float a, float m, boolean e) { stayAlive(this); }
        @Override public void damageContinuousArmorMult(float a, float m) { stayAlive(this); }
        @Override public void kill() { stayAlive(this); }
        @Override public void killed() { stayAlive(this); }
        @Override public void remove() { if (allowRemove(this)) super.remove(); else stayAlive(this); }
    }

    /** Indestructible DPS meter wall that tracks live damage/sec and displays it floating above the tile. */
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
            return true;
        }
        @Override public void damage(float d) { record(d); }
        @Override public void damage(float d, boolean e) { record(d); }
        @Override public void damage(Team s, float d) { record(d); }
        @Override public void damage(Bullet b, Team s, float d) { record(d); }
        @Override public void damagePierce(float a) { record(a); }
        @Override public void damagePierce(float a, boolean e) { record(a); }
        @Override public void damageContinuous(float a) { record(a); }
        @Override public void damageContinuousPierce(float a) { record(a); }
        @Override public void damageArmorMult(float a, float m) { record(a); }
        @Override public void damageArmorMult(float a, float m, boolean e) { record(a); }
        @Override public void damageContinuousArmorMult(float a, float m) { record(a); }
        @Override public void kill() { stayAlive(this); }
        @Override public void killed() { stayAlive(this); }
        @Override public void remove() { if (allowRemove(this)) super.remove(); else stayAlive(this); }
    }

    /** Shared CoreBuild for Omega Core, Hyperion Nexus Core, and Chrono Micro Core. */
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
                if (HackusatedBlocks.omegaCoreAutoRefill && items != null) {
                    for (Item item : Vars.content.items()) {
                        if (items.get(item) < storageCapacity) {
                            items.set(item, storageCapacity);
                        }
                    }
                }
                if (HackusatedBlocks.omegaCoreAuraHeal && Vars.indexer != null) {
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

        @Override public void damage(float d) { stayAlive(this); }
        @Override public void damage(float d, boolean e) { stayAlive(this); }
        @Override public void damage(Team s, float d) { stayAlive(this); }
        @Override public void damage(Bullet b, Team s, float d) { stayAlive(this); }
        @Override public void damagePierce(float a) { stayAlive(this); }
        @Override public void damagePierce(float a, boolean e) { stayAlive(this); }
        @Override public void damageContinuous(float a) { stayAlive(this); }
        @Override public void damageContinuousPierce(float a) { stayAlive(this); }
        @Override public void damageArmorMult(float a, float m) { stayAlive(this); }
        @Override public void damageArmorMult(float a, float m, boolean e) { stayAlive(this); }
        @Override public void damageContinuousArmorMult(float a, float m) { stayAlive(this); }
        @Override public void kill() { stayAlive(this); }
        @Override public void killed() { stayAlive(this); }
        @Override public void remove() { if (allowRemove(this)) super.remove(); else stayAlive(this); }
    }
}
