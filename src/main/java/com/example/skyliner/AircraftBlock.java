package com.example.skyliner;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/** Штурвал — «мозг» самолёта. Стоит в кабине. */
public class AircraftBlock extends Block implements EntityBlock {
    public AircraftBlock(Properties p) { super(p); }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new AircraftBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (!(level instanceof ServerLevel) || (BlockEntityType<?>) type != SkylinerMod.CONTROLLER_BE) return null;
        return (lvl, pos, st, be) -> {
            if (be instanceof AircraftBlockEntity a && lvl instanceof ServerLevel sl) a.serverTick(sl);
        };
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level instanceof ServerLevel sl && sl.getBlockEntity(pos) instanceof AircraftBlockEntity be) {
            be.onUse(sl, player);
        }
        return InteractionResult.SUCCESS;
    }
}
