package com.example.mjolnir.entity;

import com.example.mjolnir.item.MjolnirItem;
import com.example.mjolnir.item.ModItems;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LightningEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.thrown.ThrownItemEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

public class MjolnirThrownEntity extends ThrownItemEntity {
    private static final double RETURN_SPEED = 1.6;
    private static final double RETURN_PICKUP_RANGE = 1.5;

    private boolean returning;

    public MjolnirThrownEntity(EntityType<? extends MjolnirThrownEntity> type, World world) {
        super(type, world);
    }

    public MjolnirThrownEntity(World world, LivingEntity owner, ItemStack stack) {
        super(ModEntities.MJOLNIR_THROWN, owner, world);
        setItem(stack);
    }

    public MjolnirThrownEntity(World world, double x, double y, double z, ItemStack stack) {
        super(ModEntities.MJOLNIR_THROWN, x, y, z, world);
        setItem(stack);
    }

    @Override
    protected Item getDefaultItem() {
        return ModItems.MJOLNIR;
    }

    @Override
    protected void onEntityHit(EntityHitResult hitResult) {
        super.onEntityHit(hitResult);
        Entity target = hitResult.getEntity();
        if (!getWorld().isClient && target instanceof LivingEntity living) {
            DamageSource source = getWorld().getDamageSources().thrown(this, getOwner());
            living.damage(source, MjolnirItem.THROWN_ATTACK_DAMAGE);
            LightningEntity lightning = EntityType.LIGHTNING_BOLT.create(getWorld());
            if (lightning != null) {
                lightning.refreshPositionAfterTeleport(target.getX(), target.getY(), target.getZ());
                getWorld().spawnEntity(lightning);
            }
        }
        startReturn();
    }

    @Override
    protected void onBlockHit(BlockHitResult hitResult) {
        super.onBlockHit(hitResult);
        startReturn();
    }

    @Override
    public void tick() {
        if (returning) {
            this.noClip = true;
            this.setNoGravity(true);
        }
        super.tick();
        if (getWorld().isClient || !returning) {
            return;
        }
        Entity owner = getOwner();
        if (!(owner instanceof LivingEntity living) || !owner.isAlive()) {
            dropAndDiscard();
            return;
        }
        Vec3d toOwner = living.getEyePos().subtract(getPos());
        if (toOwner.lengthSquared() <= RETURN_PICKUP_RANGE * RETURN_PICKUP_RANGE) {
            giveToOwner(living);
            return;
        }
        Vec3d velocity = toOwner.normalize().multiply(RETURN_SPEED);
        setVelocity(velocity);
    }

    @Override
    protected boolean canHit(Entity entity) {
        if (returning) {
            return false;
        }
        return super.canHit(entity);
    }

    @Override
    public void writeCustomDataToNbt(NbtCompound nbt) {
        super.writeCustomDataToNbt(nbt);
        nbt.putBoolean("Returning", returning);
    }

    @Override
    public void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        returning = nbt.getBoolean("Returning");
    }

    private void startReturn() {
        returning = true;
    }

    private void giveToOwner(LivingEntity owner) {
        ItemStack stack = getStack().copy();
        if (owner instanceof PlayerEntity player) {
            if (!player.getInventory().insertStack(stack)) {
                player.dropStack(stack);
            }
        } else {
            owner.dropStack(stack);
        }
        discard();
    }

    private void dropAndDiscard() {
        dropStack(getStack().copy());
        discard();
    }
}
