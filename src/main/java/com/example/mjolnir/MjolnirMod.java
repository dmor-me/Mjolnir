package com.example.mjolnir;

import com.example.mjolnir.item.ModItems;
import com.example.mjolnir.entity.ModEntities;
import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class MjolnirMod implements ModInitializer {
    public static final String MOD_ID = "mjolnir";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        ModItems.register();
        ModEntities.register();
        MjolnirEvents.register();
    }
}
