package com.ben10mod.client.render;

import com.ben10mod.Ben10Mod;
import com.ben10mod.entity.AlienEntity;
import net.minecraft.util.Identifier;
import software.bernie.geckolib.model.GeoModel;

/**
 * One model class for all aliens: files are picked by the alien id.
 *   assets/ben10/geo/<id>.geo.json
 *   assets/ben10/textures/entity/<id>.png
 *   assets/ben10/animations/alien.animation.json  (shared by every alien)
 */
public class AlienModel extends GeoModel<AlienEntity> {
    private static final Identifier ANIMATIONS = Ben10Mod.id("animations/alien.animation.json");

    @Override
    public Identifier getModelResource(AlienEntity animatable) {
        return Ben10Mod.id("geo/" + animatable.getAlien().id() + ".geo.json");
    }

    @Override
    public Identifier getTextureResource(AlienEntity animatable) {
        return Ben10Mod.id("textures/entity/" + animatable.getAlien().id() + ".png");
    }

    @Override
    public Identifier getAnimationResource(AlienEntity animatable) {
        return ANIMATIONS;
    }
}
