package com.ben10mod.registry;

import com.ben10mod.Ben10Mod;
import com.ben10mod.entity.AlienEntity;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;

public final class ModEntities {
    /** Invisible-to-logic "visual shell" that carries the GeckoLib 3D model of the active alien. */
    public static final EntityType<AlienEntity> ALIEN = Registry.register(
            Registries.ENTITY_TYPE,
            Ben10Mod.id("alien"),
            EntityType.Builder.create(AlienEntity::new, SpawnGroup.MISC)
                    .dimensions(0.6f, 1.8f)
                    .maxTrackingRange(8)
                    .trackingTickInterval(1)
                    .disableSaving()
                    .disableSummon()
                    .build("alien"));

    private ModEntities() {
    }

    public static void register() {
        FabricDefaultAttributeRegistry.register(ALIEN, AlienEntity.createAlienAttributes());
    }
}
