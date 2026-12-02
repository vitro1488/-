package com.example.skyliner;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public class PlaneItem extends Item {
    public PlaneItem(Properties p) { super(p); }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        if (!(ctx.getLevel() instanceof ServerLevel level)) return InteractionResult.SUCCESS;
        Player player = ctx.getPlayer();
        int rot = (ctx.getHorizontalDirection().get2DDataValue() + 2) & 3; // 0=север,1=восток,2=юг,3=запад
        BlockPos pivot = ctx.getClickedPos().relative(ctx.getClickedFace()).above(3);
        List<PlaneTemplate.Cell> cells = PlaneTemplate.cells();

        for (PlaneTemplate.Cell c : cells) {
            BlockPos p = pivot.offset(PlaneTemplate.rotate(c.off(), rot));
            BlockState s = level.getBlockState(p);
            if (!s.isAir() && !s.canBeReplaced()) {
                if (player != null) player.displayClientMessage(Component.literal(
                        "Не хватает места: нужна ровная свободная площадка примерно 35×30 блоков"), true);
                return InteractionResult.FAIL;
            }
        }
        for (PlaneTemplate.Cell c : cells) {
            BlockPos p = pivot.offset(PlaneTemplate.rotate(c.off(), rot));
            level.setBlock(p, PlaneTemplate.rotState(c.state(), rot), 18);
        }
        BlockPos ctrl = pivot.offset(PlaneTemplate.rotate(PlaneTemplate.CONTROLLER_OFF, rot));
        BlockEntity be = level.getBlockEntity(ctrl);
        if (be instanceof AircraftBlockEntity a) {
            a.pivot = pivot;
            a.rot = rot;
            a.setChanged();
        }
        if (player != null) {
            player.displayClientMessage(Component.literal(
                    "✈ Самолёт готов! Заправка: ведро воды + Shift + ПКМ. Штурвал — в кабине (нос)."), false);
            if (!player.getAbilities().instabuild) ctx.getItemInHand().shrink(1);
        }
        return InteractionResult.SUCCESS;
    }
}
