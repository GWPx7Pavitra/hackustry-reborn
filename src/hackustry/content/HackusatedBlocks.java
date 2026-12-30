package hackustry.content;

import mindustry.*;
import mindustry.game.*;
import mindustry.gen.*;
import mindustry.type.*;
import mindustry.world.*;
import mindustry.world.blocks.defense.*;
import mindustry.world.blocks.distribution.*;
import mindustry.world.meta.*;

/** Custom Hackusated blocks with invincible, error-free v160.9 behavior. */
public final class HackusatedBlocks {
    public static Block hackusatedConveyor;
    public static Block hackusatedWall;
    public static Block hackusatedWallLarge;

    private HackusatedBlocks() {}

    public static void load() {
        hackusatedConveyor = new Conveyor("hackusated-conveyor") {{
            localizedName = "Hackusated Conveyor";
            description = "Ultra-fast invincible conveyor and unit railgun.";
            category = Category.distribution;
            requirements = ItemStack.empty;
            buildCostMultiplier = 0f;
            buildVisibility = BuildVisibility.hidden;
            inEditor = false;
            alwaysUnlocked = true;
            health = 1_000_000;
            // Fast enough to launch units & transport instantly without NaN impulse overflow
            speed = 1.25f;
            displayedSpeed = 9999f;
            pushUnits = true;
            solid = false;

            buildType = HackusatedConveyorBuild::new;
        }};

        hackusatedWall = new Wall("hackusated-wall") {{
            localizedName = "Hackusated Wall";
            description = "Indestructible 1x1 defense wall. Can still be intentionally deconstructed or erased.";
            category = Category.defense;
            requirements = ItemStack.empty;
            buildCostMultiplier = 0f;
            buildVisibility = BuildVisibility.hidden;
            inEditor = false;
            alwaysUnlocked = true;
            size = 1;
            health = Integer.MAX_VALUE / 4;
            update = true;
            absorbLasers = true;

            buildType = HackusatedWallBuild::new;
        }};

        hackusatedWallLarge = new Wall("hackusated-wall-large") {{
            localizedName = "Large Hackusated Wall";
            description = "Indestructible 2x2 defense wall. Can still be intentionally deconstructed or erased.";
            category = Category.defense;
            requirements = ItemStack.empty;
            buildCostMultiplier = 0f;
            buildVisibility = BuildVisibility.hidden;
            inEditor = false;
            alwaysUnlocked = true;
            size = 2;
            health = Integer.MAX_VALUE / 4;
            update = true;
            absorbLasers = true;

            buildType = HackusatedLargeWallBuild::new;
        }};
    }

    public static void setConveyorVisible(boolean visible) {
        if (hackusatedConveyor == null) return;
        hackusatedConveyor.inEditor = visible;
        hackusatedConveyor.buildVisibility = visible ? BuildVisibility.shown : BuildVisibility.hidden;
    }

    public static void setWallsVisible(boolean visible) {
        if (hackusatedWall != null) {
            hackusatedWall.inEditor = visible;
            hackusatedWall.buildVisibility = visible ? BuildVisibility.shown : BuildVisibility.hidden;
        }
        if (hackusatedWallLarge != null) {
            hackusatedWallLarge.inEditor = visible;
            hackusatedWallLarge.buildVisibility = visible ? BuildVisibility.shown : BuildVisibility.hidden;
        }
    }

    public static class HackusatedConveyorBuild extends Conveyor.ConveyorBuild {
        public HackusatedConveyorBuild() {
            ((Conveyor) hackusatedConveyor).super();
        }

        @Override
        public void updateTile() {
            super.updateTile();
            health = maxHealth;
            dead = false;
        }

        @Override
        public void damage(float damage) {}

        @Override
        public void damage(float damage, boolean withEffect) {}

        @Override
        public void damage(Team source, float damage) {}

        @Override
        public void damage(Bullet bullet, Team source, float damage) {}

        @Override
        public void damagePierce(float amount) {}

        @Override
        public void damagePierce(float amount, boolean withEffect) {}

        @Override
        public void damageContinuous(float amount) {}

        @Override
        public void damageContinuousPierce(float amount) {}

        @Override
        public void damageArmorMult(float amount, float armorMult) {}

        @Override
        public void damageArmorMult(float amount, float armorMult, boolean withEffect) {}

        @Override
        public void damageContinuousArmorMult(float amount, float armorMult) {}

        @Override
        public void kill() {
            dead = false;
            health = maxHealth;
        }

        @Override
        public void killed() {
            dead = false;
            health = maxHealth;
        }
    }

    public static class HackusatedWallBuild extends Wall.WallBuild {
        public HackusatedWallBuild() {
            ((Wall) hackusatedWall).super();
        }

        private void stayAlive() {
            dead = false;
            health = maxHealth;
        }

        @Override
        public void updateTile() {
            super.updateTile();
            stayAlive();
        }

        @Override
        public boolean collision(Bullet other) {
            return true;
        }

        @Override
        public void damage(float damage) { stayAlive(); }

        @Override
        public void damage(float damage, boolean withEffect) { stayAlive(); }

        @Override
        public void damage(Team source, float damage) { stayAlive(); }

        @Override
        public void damage(Bullet bullet, Team source, float damage) { stayAlive(); }

        @Override
        public void damagePierce(float amount) { stayAlive(); }

        @Override
        public void damagePierce(float amount, boolean withEffect) { stayAlive(); }

        @Override
        public void damageContinuous(float amount) { stayAlive(); }

        @Override
        public void damageContinuousPierce(float amount) { stayAlive(); }

        @Override
        public void damageArmorMult(float amount, float armorMult) { stayAlive(); }

        @Override
        public void damageArmorMult(float amount, float armorMult, boolean withEffect) { stayAlive(); }

        @Override
        public void damageContinuousArmorMult(float amount, float armorMult) { stayAlive(); }

        @Override
        public void kill() { stayAlive(); }

        @Override
        public void killed() { stayAlive(); }

        @Override
        public void remove() {
            // Allow clean teardown during map unload/clear or intentional player deconstruct/erase.
            if (Groups.isClearing || Vars.state.isMenu() || tile == null || tile.block() != block) {
                super.remove();
                return;
            }
            stayAlive();
        }
    }

    public static class HackusatedLargeWallBuild extends Wall.WallBuild {
        public HackusatedLargeWallBuild() {
            ((Wall) hackusatedWallLarge).super();
        }

        private void stayAlive() {
            dead = false;
            health = maxHealth;
        }

        @Override
        public void updateTile() {
            super.updateTile();
            stayAlive();
        }

        @Override
        public boolean collision(Bullet other) {
            return true;
        }

        @Override
        public void damage(float damage) { stayAlive(); }

        @Override
        public void damage(float damage, boolean withEffect) { stayAlive(); }

        @Override
        public void damage(Team source, float damage) { stayAlive(); }

        @Override
        public void damage(Bullet bullet, Team source, float damage) { stayAlive(); }

        @Override
        public void damagePierce(float amount) { stayAlive(); }

        @Override
        public void damagePierce(float amount, boolean withEffect) { stayAlive(); }

        @Override
        public void damageContinuous(float amount) { stayAlive(); }

        @Override
        public void damageContinuousPierce(float amount) { stayAlive(); }

        @Override
        public void damageArmorMult(float amount, float armorMult) { stayAlive(); }

        @Override
        public void damageArmorMult(float amount, float armorMult, boolean withEffect) { stayAlive(); }

        @Override
        public void damageContinuousArmorMult(float amount, float armorMult) { stayAlive(); }

        @Override
        public void kill() { stayAlive(); }

        @Override
        public void killed() { stayAlive(); }

        @Override
        public void remove() {
            if (Groups.isClearing || Vars.state.isMenu() || tile == null || tile.block() != block) {
                super.remove();
                return;
            }
            stayAlive();
        }
    }
}
