package com.example.mjolnir.entity;

import com.example.mjolnir.MjolnirMod;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityTypeBuilder;
import net.minecraft.entity.EntityDimensions;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.util.Identifier;

public final class ModEntities {
    public static final EntityType<MjolnirThrownEntity> MJOLNIR_THROWN = Registry.register(
        Registries.ENTITY_TYPE,
        Identifier.of(MjolnirMod.MOD_ID, "mjolnir_thrown"),
        FabricEntityTypeBuilder.<MjolnirThrownEntity>create(SpawnGroup.MISC, MjolnirThrownEntity::new)
            .dimensions(EntityDimensions.fixed(0.5f, 0.5f))
            .trackRangeBlocks(64)
            .trackedUpdateRate(10)
            .build()
    );

    private ModEntities() {
    }

    public static void register() {
    }
}
