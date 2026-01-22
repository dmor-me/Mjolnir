package com.example.mjolnir.item;

import com.example.mjolnir.MjolnirEvents;
import com.example.mjolnir.entity.MjolnirThrownEntity;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LightningEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.item.ItemStack;
import net.minecraft.item.MiningToolItem;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.util.UseAction;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.World;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

public class MjolnirItem extends MiningToolItem {
    public static final float BASE_ATTACK_DAMAGE = 6.0f;
    public static final float THROWN_ATTACK_DAMAGE = 11.0f;
    private static final float ATTACK_SPEED = -3.2f;

    private static final int MAX_CHARGE_TICKS = 40;
    private static final int MAX_USE_TICKS = 72000;
    private static final int MIN_CHARGE_TICKS = 6;
    private static final double MIN_DASH_STRENGTH = 0.6;
    private static final double MAX_DASH_STRENGTH = 2.6;
    private static final int DASH_COOLDOWN_TICKS = 20;

    private static final float EXTRA_LIGHTNING_DAMAGE = 6.0f;
    private static final double MIN_THROW_SPEED = 1.4;
    private static final double MAX_THROW_SPEED = 2.8;

    public static final String SLOW_FALL_TAG = "mjolnir_slow_fall";
    private static final int SLOW_FALL_TICKS = 200;

    private static final int VEIN_LIMIT = 48;

    private static final int RANDOM_SPHERE_RADIUS = 2;
    private static final int RANDOM_SPHERE_MAX_BLOCKS = 18;
    private static final float RANDOM_SPHERE_CHANCE = 0.35f;
    private static final int RANDOM_SPHERE_PARTICLES = 8;

    private static final int BEDROCK_RADIUS = 3;
    private static final int BEDROCK_MAX_BLOCKS = 64;
    private static final int BEDROCK_COOLDOWN_TICKS = 10;

    private static final ThreadLocal<Boolean> AOE_BREAKING = ThreadLocal.withInitial(() -> false);

    public MjolnirItem(Settings settings) {
        super(
            MjolnirToolMaterial.INSTANCE,
            BlockTags.PICKAXE_MINEABLE,
            settings.attributeModifiers(
                MiningToolItem.createAttributeModifiers(MjolnirToolMaterial.INSTANCE, BASE_ATTACK_DAMAGE, ATTACK_SPEED)
            )
        );
    }

    @Override
    public UseAction getUseAction(ItemStack stack) {
        return UseAction.BOW;
    }

    @Override
    public int getMaxUseTime(ItemStack stack, LivingEntity user) {
        return MAX_USE_TICKS;
    }

    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
        ItemStack stack = user.getStackInHand(hand);
        if (user.getItemCooldownManager().isCoolingDown(this)) {
            return TypedActionResult.fail(stack);
        }
        user.setCurrentHand(hand);
        return TypedActionResult.consume(stack);
    }

    @Override
    public void onStoppedUsing(ItemStack stack, World world, LivingEntity user, int remainingUseTicks) {
        if (world.isClient() || !(user instanceof PlayerEntity player)) {
            return;
        }
        int chargeTicks = MathHelper.clamp(getMaxUseTime(stack, user) - remainingUseTicks, 0, MAX_CHARGE_TICKS);
        if (chargeTicks < MIN_CHARGE_TICKS) {
            return;
        }
        if (player.isSneaking()) {
            throwMjolnir(stack, (ServerWorld) world, (ServerPlayerEntity) player, chargeTicks);
            return;
        }
        float ratio = chargeTicks / (float) MAX_CHARGE_TICKS;
        double strength = MathHelper.lerp(ratio, MIN_DASH_STRENGTH, MAX_DASH_STRENGTH);

        Vec3d direction = player.getRotationVec(1.0f);
        if (direction.lengthSquared() < 1.0E-4) {
            return;
        }
        direction = direction.normalize();

        player.addVelocity(direction.x * strength, direction.y * strength, direction.z * strength);
        player.velocityModified = true;

        applyDashEffects(player);
        if (player instanceof ServerPlayerEntity serverPlayer) {
            MjolnirEvents.startDashBash(serverPlayer, direction);
        }

        player.getItemCooldownManager().set(this, DASH_COOLDOWN_TICKS);
        world.playSound(null, player.getBlockPos(), SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP, SoundCategory.PLAYERS, 0.7f, 1.2f);
    }

    @Override
    public boolean postHit(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        if (!attacker.getWorld().isClient()) {
            LightningEntity lightning = EntityType.LIGHTNING_BOLT.create(attacker.getWorld());
            if (lightning != null) {
                lightning.refreshPositionAfterTeleport(target.getX(), target.getY(), target.getZ());
                attacker.getWorld().spawnEntity(lightning);
            }
            target.damage(attacker.getWorld().getDamageSources().lightningBolt(), EXTRA_LIGHTNING_DAMAGE);
        }
        return super.postHit(stack, target, attacker);
    }

    @Override
    public boolean postMine(ItemStack stack, World world, BlockState state, BlockPos pos, LivingEntity miner) {
        boolean result = super.postMine(stack, world, state, pos, miner);
        if (world.isClient() || !(miner instanceof ServerPlayerEntity player)) {
            return result;
        }
        if (AOE_BREAKING.get()) {
            return result;
        }

        if (isOre(state)) {
            breakOreVein((ServerWorld) world, pos, state.getBlock(), player);
        }
        breakRandomSphere((ServerWorld) world, pos, player);
        return result;
    }

    public void triggerBedrockPulse(ServerWorld world, BlockPos bedrockPos, ServerPlayerEntity player, ItemStack stack) {
        if (player.getItemCooldownManager().isCoolingDown(this)) {
            return;
        }
        player.getItemCooldownManager().set(this, BEDROCK_COOLDOWN_TICKS);
        breakBedrockSphere(world, bedrockPos, player);
        world.spawnParticles(
            ParticleTypes.EXPLOSION_EMITTER,
            bedrockPos.getX() + 0.5,
            bedrockPos.getY() + 0.5,
            bedrockPos.getZ() + 0.5,
            1,
            0.0,
            0.0,
            0.0,
            0.0
        );
        world.playSound(null, bedrockPos, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), SoundCategory.PLAYERS, 0.7f, 1.0f);
    }

    private void applyDashEffects(PlayerEntity player) {
        player.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOW_FALLING, SLOW_FALL_TICKS, 0, false, false));
        player.addCommandTag(SLOW_FALL_TAG);
    }

    private void throwMjolnir(ItemStack stack, ServerWorld world, ServerPlayerEntity player, int chargeTicks) {
        Hand hand = player.getActiveHand();
        EquipmentSlot slot = hand == Hand.MAIN_HAND ? EquipmentSlot.MAINHAND : EquipmentSlot.OFFHAND;
        stack.damage(1, player, slot);
        if (stack.isEmpty()) {
            return;
        }
        ItemStack thrownStack = stack.copy();
        thrownStack.setCount(1);

        float ratio = chargeTicks / (float) MAX_CHARGE_TICKS;
        float speed = (float) MathHelper.lerp(ratio, MIN_THROW_SPEED, MAX_THROW_SPEED);
        MjolnirThrownEntity entity = new MjolnirThrownEntity(world, player, thrownStack);
        entity.setVelocity(player, player.getPitch(), player.getYaw(), 0.0f, speed, 1.0f);
        world.spawnEntity(entity);

        world.playSound(
            null,
            player.getBlockPos(),
            SoundEvents.ITEM_TRIDENT_THROW.value(),
            SoundCategory.PLAYERS,
            0.8f,
            1.0f
        );
        if (!player.getAbilities().creativeMode) {
            player.getInventory().removeOne(stack);
        }
        player.getItemCooldownManager().set(this, DASH_COOLDOWN_TICKS);
    }

    private void breakRandomSphere(ServerWorld world, BlockPos center, ServerPlayerEntity player) {
        if (!beginAoEBreak()) {
            return;
        }
        try {
            Random random = world.random;
            int radiusSq = RANDOM_SPHERE_RADIUS * RANDOM_SPHERE_RADIUS;
            int broken = 0;

            for (int dx = -RANDOM_SPHERE_RADIUS; dx <= RANDOM_SPHERE_RADIUS; dx++) {
                for (int dy = -RANDOM_SPHERE_RADIUS; dy <= RANDOM_SPHERE_RADIUS; dy++) {
                    for (int dz = -RANDOM_SPHERE_RADIUS; dz <= RANDOM_SPHERE_RADIUS; dz++) {
                        if (dx * dx + dy * dy + dz * dz > radiusSq) {
                            continue;
                        }
                        if (random.nextFloat() > RANDOM_SPHERE_CHANCE) {
                            continue;
                        }
                        BlockPos target = center.add(dx, dy, dz);
                        BlockState state = world.getBlockState(target);
                        if (!canBreak(state, world, target)) {
                            continue;
                        }
                        if (player.interactionManager.tryBreakBlock(target)) {
                            world.spawnParticles(
                                ParticleTypes.ELECTRIC_SPARK,
                                target.getX() + 0.5,
                                target.getY() + 0.5,
                                target.getZ() + 0.5,
                                RANDOM_SPHERE_PARTICLES,
                                0.2,
                                0.2,
                                0.2,
                                0.01
                            );
                            broken++;
                            if (broken >= RANDOM_SPHERE_MAX_BLOCKS) {
                                return;
                            }
                        }
                    }
                }
            }
        } finally {
            endAoEBreak();
        }
    }

    private void breakOreVein(ServerWorld world, BlockPos origin, Block oreBlock, ServerPlayerEntity player) {
        if (!beginAoEBreak()) {
            return;
        }
        try {
            ArrayDeque<BlockPos> queue = new ArrayDeque<>();
            Set<BlockPos> visited = new HashSet<>();
            for (Direction dir : Direction.values()) {
                queue.add(origin.offset(dir));
            }
            int broken = 0;

            while (!queue.isEmpty() && broken < VEIN_LIMIT) {
                BlockPos next = queue.removeFirst();
                if (!visited.add(next)) {
                    continue;
                }
                BlockState state = world.getBlockState(next);
                if (!state.isOf(oreBlock)) {
                    continue;
                }
                if (!canBreak(state, world, next)) {
                    continue;
                }
                if (player.interactionManager.tryBreakBlock(next)) {
                    broken++;
                }
                for (Direction dir : Direction.values()) {
                    queue.add(next.offset(dir));
                }
            }
            if (broken > 0) {
                world.playSound(null, origin, SoundEvents.ENTITY_LIGHTNING_BOLT_IMPACT, SoundCategory.PLAYERS, 0.5f, 1.3f);
            }
        } finally {
            endAoEBreak();
        }
    }

    private void breakBedrockSphere(ServerWorld world, BlockPos center, ServerPlayerEntity player) {
        if (!beginAoEBreak()) {
            return;
        }
        try {
            int radiusSq = BEDROCK_RADIUS * BEDROCK_RADIUS;
            int broken = 0;

            for (int dx = -BEDROCK_RADIUS; dx <= BEDROCK_RADIUS; dx++) {
                for (int dy = -BEDROCK_RADIUS; dy <= BEDROCK_RADIUS; dy++) {
                    for (int dz = -BEDROCK_RADIUS; dz <= BEDROCK_RADIUS; dz++) {
                        if (dx * dx + dy * dy + dz * dz > radiusSq) {
                            continue;
                        }
                        BlockPos target = center.add(dx, dy, dz);
                        BlockState state = world.getBlockState(target);
                        if (!canBreak(state, world, target)) {
                            continue;
                        }
                        if (player.interactionManager.tryBreakBlock(target)) {
                            broken++;
                            if (broken >= BEDROCK_MAX_BLOCKS) {
                                return;
                            }
                        }
                    }
                }
            }
        } finally {
            endAoEBreak();
        }
    }

    private boolean canBreak(BlockState state, ServerWorld world, BlockPos pos) {
        if (state.isAir() || state.isOf(Blocks.BEDROCK)) {
            return false;
        }
        return state.getHardness(world, pos) >= 0.0f;
    }

    private boolean isOre(BlockState state) {
        return state.isIn(BlockTags.COAL_ORES)
            || state.isIn(BlockTags.COPPER_ORES)
            || state.isIn(BlockTags.IRON_ORES)
            || state.isIn(BlockTags.GOLD_ORES)
            || state.isIn(BlockTags.REDSTONE_ORES)
            || state.isIn(BlockTags.LAPIS_ORES)
            || state.isIn(BlockTags.DIAMOND_ORES)
            || state.isIn(BlockTags.EMERALD_ORES)
            || state.isOf(Blocks.ANCIENT_DEBRIS);
    }

    private boolean beginAoEBreak() {
        if (AOE_BREAKING.get()) {
            return false;
        }
        AOE_BREAKING.set(true);
        return true;
    }

    private void endAoEBreak() {
        AOE_BREAKING.set(false);
    }
}
