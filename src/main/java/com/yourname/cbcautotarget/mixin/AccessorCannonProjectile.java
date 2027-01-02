package com.yourname.cbcautotarget.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;
import rbasamoyai.createbigcannons.munitions.config.components.BallisticPropertiesComponent;

@Mixin(value = AbstractCannonProjectile.class, remap = false)
public interface AccessorCannonProjectile {

    @Invoker(value = "getBallisticProperties", remap = false)
    BallisticPropertiesComponent cbcAutotarget$getBallisticProperties();
}
