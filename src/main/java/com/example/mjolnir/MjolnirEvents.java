package com.example.mjolnir;

import com.example.mjolnir.item.MjolnirItem;
import com.example.mjolnir.item.ModItems;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BeaconBlockEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LightningEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.tag.DamageTypeTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.world.World;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class MjolnirEvents {
    private static final int DASH_BASH_TICKS = 8;
    private static final double DASH_BASH_STRENGTH = 1.0;
    private static final double DASH_BASH_MIN_SPEED_SQ = 0.04;
    private static final double DASH_BASH_BOX_EXPAND = 0.2;
    private static final double DASH_BASH_MIN_UPWARD = 0.1;

    private static final Map<UUID, DashState> DASHING_PLAYERS = new HashMap<>();

    private MjolnirEvents() {
    }

    public static void startDashBash(ServerPlayerEntity player, Vec3d direction) {
        if (direction.lengthSquared() < 1.0E-4) {
            return;
        }
        DASHING_PLAYERS.put(player.getUuid(), new DashState(direction.normalize(), DASH_BASH_TICKS));
    }

    public static void register() {
        AttackBlockCallback.EVENT.register((player, world, hand, pos, direction) -> {
            if (hand != Hand.MAIN_HAND) {
                return ActionResult.PASS;
            }
            ActionResult ritualResult = tryBeaconRitual(player, world, hand, pos);
            if (ritualResult != ActionResult.PASS) {
                return ritualResult;
            }
            if (world.isClient()) {
                return ActionResult.PASS;
            }
            ItemStack stack = player.getStackInHand(hand);
            BlockState state = world.getBlockState(pos);
            if (!(stack.getItem() instanceof MjolnirItem mjolnir)) {
                return ActionResult.PASS;
            }
            if (!state.isOf(Blocks.BEDROCK)) {
                return ActionResult.PASS;
            }
            mjolnir.triggerBedrockPulse((ServerWorld) world, pos, (ServerPlayerEntity) player, stack);
            return ActionResult.PASS;
        });

        PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, blockEntity) -> {
            if (player == null) {
                return true;
            }
            ActionResult ritualResult = tryBeaconRitual(player, world, Hand.MAIN_HAND, pos);
            return ritualResult == ActionResult.PASS;
        });

        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
            if (!(entity instanceof PlayerEntity player)) {
                return true;
            }
            ItemStack stack = player.getMainHandStack();
            if (!(stack.getItem() instanceof MjolnirItem)) {
                return true;
            }
            return !source.isIn(DamageTypeTags.IS_LIGHTNING);
        });

        ServerTickEvents.END_SERVER_TICK.register(server -> {
            DASHING_PLAYERS.keySet().removeIf(uuid -> server.getPlayerManager().getPlayer(uuid) == null);
            for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
                if (player.getCommandTags().contains(MjolnirItem.SLOW_FALL_TAG) && player.isOnGround()) {
                    player.removeStatusEffect(StatusEffects.SLOW_FALLING);
                    player.removeCommandTag(MjolnirItem.SLOW_FALL_TAG);
                }

                DashState dashState = DASHING_PLAYERS.get(player.getUuid());
                if (dashState == null) {
                    continue;
                }
                if (dashState.ticksLeft <= 0) {
                    DASHING_PLAYERS.remove(player.getUuid());
                    continue;
                }
                if (!(player.getMainHandStack().getItem() instanceof MjolnirItem)) {
                    dashState.ticksLeft--;
                    continue;
                }
                if (player.getVelocity().lengthSquared() >= DASH_BASH_MIN_SPEED_SQ) {
                    Box hitBox = player.getBoundingBox().expand(DASH_BASH_BOX_EXPAND);
                    for (LivingEntity target : player.getWorld().getEntitiesByClass(
                        LivingEntity.class,
                        hitBox,
                        entity -> entity != player && entity.isAlive()
                    )) {
                        if (!target.getBoundingBox().intersects(player.getBoundingBox())) {
                            continue;
                        }
                        Vec3d knock = dashState.direction.multiply(DASH_BASH_STRENGTH);
                        double y = Math.max(DASH_BASH_MIN_UPWARD, knock.y);
                        target.addVelocity(knock.x, y, knock.z);
                        target.velocityModified = true;
                    }
                }
                dashState.ticksLeft--;
                if (dashState.ticksLeft <= 0) {
                    DASHING_PLAYERS.remove(player.getUuid());
                }
            }
        });
    }

    private static final class DashState {
        private final Vec3d direction;
        private int ticksLeft;

        private DashState(Vec3d direction, int ticksLeft) {
            this.direction = direction;
            this.ticksLeft = ticksLeft;
        }
    }

    private static ActionResult tryBeaconRitual(PlayerEntity player, World world, Hand hand, BlockPos pos) {
        if (hand != Hand.MAIN_HAND) {
            return ActionResult.PASS;
        }
        ItemStack stack = player.getMainHandStack();
        if (!stack.isOf(Items.MACE)) {
            return ActionResult.PASS;
        }
        BlockState state = world.getBlockState(pos);
        if (!state.isOf(Blocks.BEACON)) {
            return ActionResult.PASS;
        }
        if (world.isClient()) {
            return ActionResult.PASS;
        }
        if (!isValidNetheriteBeacon((ServerWorld) world, pos)) {
            return ActionResult.PASS;
        }
        ServerWorld serverWorld = (ServerWorld) world;
        LightningEntity lightning = EntityType.LIGHTNING_BOLT.create(serverWorld);
        if (lightning != null) {
            lightning.refreshPositionAfterTeleport(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
            serverWorld.spawnEntity(lightning);
        }
        serverWorld.setWeather(0, 6000, true, false);
        player.setStackInHand(hand, new ItemStack(ModItems.MJOLNIR));
        serverWorld.playSound(null, pos, SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, SoundCategory.PLAYERS, 0.7f, 1.0f);
        return ActionResult.SUCCESS;
    }

    private static boolean isValidNetheriteBeacon(ServerWorld world, BlockPos pos) {
        BlockPos base = pos.down();
        if (!isNetheriteGoldLayer(world, base)) {
            return false;
        }
        if (getBeaconBaseLevel(world, pos) != 1) {
            return false;
        }
        BeaconBlockEntity beacon = world.getBlockEntity(pos) instanceof BeaconBlockEntity blockEntity ? blockEntity : null;
        if (beacon == null) {
            return false;
        }
        return !beacon.getBeamSegments().isEmpty();
    }

    private static boolean isNetheriteGoldLayer(ServerWorld world, BlockPos baseCenter) {
        int y = baseCenter.getY();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                BlockPos checkPos = new BlockPos(baseCenter.getX() + dx, y, baseCenter.getZ() + dz);
                if (dx == 0 && dz == 0) {
                    if (!world.getBlockState(checkPos).isOf(Blocks.NETHERITE_BLOCK)) {
                        return false;
                    }
                    continue;
                }
                if (!world.getBlockState(checkPos).isOf(Blocks.GOLD_BLOCK)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static int getBeaconBaseLevel(ServerWorld world, BlockPos beaconPos) {
        int level = 0;
        for (int layer = 1; layer <= 4; layer++) {
            int y = beaconPos.getY() - layer;
            if (y < world.getBottomY()) {
                break;
            }
            boolean complete = true;
            for (int dx = -layer; dx <= layer && complete; dx++) {
                for (int dz = -layer; dz <= layer; dz++) {
                    BlockPos checkPos = new BlockPos(beaconPos.getX() + dx, y, beaconPos.getZ() + dz);
                    if (!world.getBlockState(checkPos).isIn(BlockTags.BEACON_BASE_BLOCKS)) {
                        complete = false;
                        break;
                    }
                }
            }
            if (!complete) {
                break;
            }
            level = layer;
        }
        return level;
    }
}
