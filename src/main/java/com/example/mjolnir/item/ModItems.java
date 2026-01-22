package com.example.mjolnir.item;

import com.example.mjolnir.MjolnirMod;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.util.Rarity;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.util.Identifier;

public final class ModItems {
    public static final Item MJOLNIR = new MjolnirItem(
        new Item.Settings().rarity(Rarity.RARE).fireproof().maxDamage(6200)
    );

    private ModItems() {
    }

    public static void register() {
        Registry.register(Registries.ITEM, Identifier.of(MjolnirMod.MOD_ID, "mjolnir"), MJOLNIR);
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.COMBAT).register(entries -> entries.add(MJOLNIR));
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.TOOLS).register(entries -> entries.add(MJOLNIR));
    }
}
