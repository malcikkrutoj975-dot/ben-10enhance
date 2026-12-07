package com.ben10mod;

import com.ben10mod.morph.MorphManager;
import com.ben10mod.morph.OmnitrixData;
import com.ben10mod.network.ModNetworking;
import com.ben10mod.registry.ModEntities;
import com.ben10mod.registry.ModItems;
import net.fabricmc.api.ModInitializer;
import net.minecraft.util.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class Ben10Mod implements ModInitializer {
    public static final String MOD_ID = "ben10";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public static Identifier id(String path) {
        return Identifier.of(MOD_ID, path);
    }

    @Override
    public void onInitialize() {
        ModItems.register();
        ModEntities.register();
        ModNetworking.register();
        OmnitrixData.registerEvents();
        MorphManager.init();
        LOGGER.info("Ben 10: Omnitrix loaded. It's hero time!");
    }
}
