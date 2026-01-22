package com.example.mjolnir.item;

import net.minecraft.block.Block;
import net.minecraft.item.ToolMaterial;
import net.minecraft.item.ToolMaterials;
import net.minecraft.recipe.Ingredient;
import net.minecraft.registry.tag.TagKey;

public enum MjolnirToolMaterial implements ToolMaterial {
    INSTANCE;

    @Override
    public int getDurability() {
        return 6200;
    }

    @Override
    public float getMiningSpeedMultiplier() {
        return ToolMaterials.NETHERITE.getMiningSpeedMultiplier();
    }

    @Override
    public float getAttackDamage() {
        return ToolMaterials.NETHERITE.getAttackDamage();
    }

    @Override
    public TagKey<Block> getInverseTag() {
        return ToolMaterials.NETHERITE.getInverseTag();
    }

    @Override
    public int getEnchantability() {
        return ToolMaterials.NETHERITE.getEnchantability();
    }

    @Override
    public Ingredient getRepairIngredient() {
        return ToolMaterials.NETHERITE.getRepairIngredient();
    }
}
