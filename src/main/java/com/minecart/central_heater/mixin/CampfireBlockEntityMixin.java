package com.minecart.central_heater.mixin;

import com.minecart.central_heater.block.misc.BurnableCampfireBlock;
import com.minecart.central_heater.block_entity.AllBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.CampfireBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(CampfireBlockEntity.class)
public class CampfireBlockEntityMixin {
    @Redirect(method = "<init>", at = @At(value = "FIELD", target = "Lnet/minecraft/world/level/block/entity/BlockEntityType;CAMPFIRE:Lnet/minecraft/world/level/block/entity/BlockEntityType;"))
    private static BlockEntityType<?> campfireType(BlockPos pos, BlockState state) {
        // Vanilla campfires still require the vanilla ticker and renderer.
        return state.getBlock() instanceof BurnableCampfireBlock
                ? AllBlockEntity.BURNABLE_CAMPFIRE.get()
                : BlockEntityType.CAMPFIRE;
    }
}
