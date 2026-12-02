package com.example.skyliner;

import java.util.Set;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;

public class SkylinerMod implements ModInitializer {
    public static final String MOD_ID = "skyliner";

    public static Block CONTROLLER;
    public static BlockEntityType<AircraftBlockEntity> CONTROLLER_BE;
    public static Item PLANE_ITEM;

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }

    @Override
    public void onInitialize() {
        ResourceKey<Block> bk = ResourceKey.create(Registries.BLOCK, id("aircraft_controller"));
        CONTROLLER = Registry.register(BuiltInRegistries.BLOCK, bk,
                new AircraftBlock(BlockBehaviour.Properties.of().setId(bk).strength(3.0f).lightLevel(s -> 8)));

        CONTROLLER_BE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("aircraft_controller"),
                new BlockEntityType<>(AircraftBlockEntity::new, Set.of(CONTROLLER)));

        ResourceKey<Item> ik = ResourceKey.create(Registries.ITEM, id("plane_spawner"));
        PLANE_ITEM = Registry.register(BuiltInRegistries.ITEM, ik,
                new PlaneItem(new Item.Properties().setId(ik).stacksTo(1)));

        ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.TOOLS_AND_UTILITIES)
                .register(e -> e.accept(PLANE_ITEM));

        ServerLifecycleEvents.SERVER_STOPPED.register(s -> AircraftBlockEntity.ALL.clear());

        // Заправка: ведро воды в руке + Shift + ПКМ по любому блоку самолёта
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (!(level instanceof ServerLevel sl)) return InteractionResult.PASS;
            var held = player.getItemInHand(hand);
            if (!held.is(Items.WATER_BUCKET) || !player.isShiftKeyDown()) return InteractionResult.PASS;
            AircraftBlockEntity plane = AircraftBlockEntity.findPlaneAt(sl, hit.getBlockPos());
            if (plane == null) return InteractionResult.PASS;
            if (plane.addBucket()) {
                if (!player.getAbilities().instabuild) player.setItemInHand(hand, new net.minecraft.world.item.ItemStack(Items.BUCKET));
                sl.playSound(null, hit.getBlockPos(), net.minecraft.sounds.SoundEvents.BUCKET_EMPTY,
                        net.minecraft.sounds.SoundSource.BLOCKS, 1f, 1f);
                player.displayClientMessage(net.minecraft.network.chat.Component.literal(
                        "⛽ Заправлено! Топливо: " + plane.fuelText()), true);
            } else {
                player.displayClientMessage(net.minecraft.network.chat.Component.literal("⛽ Бак полон"), true);
            }
            return InteractionResult.SUCCESS;
        });
    }
}
