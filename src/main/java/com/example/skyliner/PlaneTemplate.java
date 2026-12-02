package com.example.skyliner;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

/**
 * Модель самолёта (нос смотрит на СЕВЕР, -Z). Начало координат (0,0,0) — центр кабины на уровне пола.
 * Длина ~35, размах крыльев ~31, высота с хвостом ~18.
 */
public final class PlaneTemplate {
    public record Cell(BlockPos off, BlockState state) {}

    public static final BlockPos CONTROLLER_OFF = new BlockPos(0, 1, -13);
    public static final int GEAR_Y = -3;
    private static final Rotation[] ROTS = {Rotation.NONE, Rotation.CLOCKWISE_90, Rotation.CLOCKWISE_180, Rotation.COUNTERCLOCKWISE_90};
    private static List<Cell> cache;

    public static List<Cell> cells() {
        if (cache == null) cache = build();
        return cache;
    }

    public static BlockPos rotate(BlockPos o, int rot) {
        int x = o.getX(), z = o.getZ();
        for (int i = 0; i < (rot & 3); i++) { int nx = -z; z = x; x = nx; }
        return new BlockPos(x, o.getY(), z);
    }

    public static BlockState rotState(BlockState s, int rot) { return s.rotate(ROTS[rot & 3]); }

    private static BlockState b(Block x) { return x.defaultBlockState(); }
    private static void put(Map<BlockPos, BlockState> m, int x, int y, int z, BlockState s) { m.put(new BlockPos(x, y, z), s); }
    private static void add(Map<BlockPos, BlockState> m, int x, int y, int z, BlockState s) { m.putIfAbsent(new BlockPos(x, y, z), s); }

    private static List<Cell> build() {
        Map<BlockPos, BlockState> m = new LinkedHashMap<>();
        BlockState white = b(Blocks.WHITE_CONCRETE), gray = b(Blocks.LIGHT_GRAY_CONCRETE), blue = b(Blocks.BLUE_CONCRETE);
        BlockState black = b(Blocks.BLACK_CONCRETE), glass = b(Blocks.LIGHT_BLUE_STAINED_GLASS), cockpit = b(Blocks.TINTED_GLASS);
        BlockState bars = b(Blocks.IRON_BARS);
        BlockState seat = b(Blocks.QUARTZ_STAIRS).setValue(StairBlock.FACING, Direction.SOUTH);

        // ---------- Фюзеляж ----------
        for (int z = -17; z <= 17; z++) {
            double s = 1, cy = 2;
            if (z < -8) { double t = (-8 - z) / 10.0; s = Math.sqrt(Math.max(0, 1 - t * t)); }
            else if (z > 8) { double t = (z - 8) / 10.0; s = 1 - 0.6 * t; cy = 2 + 2.4 * t * t; }
            double rx = 3.6 * s, ry = 3.4 * s;
            if (rx < 0.8) continue;
            for (int x = -4; x <= 4; x++) {
                for (int y = -3; y <= 9; y++) {
                    double ex = x / rx, ey = (y - cy) / ry;
                    if (ex * ex + ey * ey > 1) continue;
                    if (y >= 1 && rx > 1.5 && ry > 1.5) {            // салон — пустой
                        double ix = x / (rx - 1), iy = (y - cy) / (ry - 1);
                        if (ix * ix + iy * iy <= 1) continue;
                    }
                    BlockState st;
                    if (y <= 0 || z <= -16 || z >= 15) st = gray;
                    else if (z <= -9 && z >= -14 && (y == 2 || y == 3)) st = cockpit;
                    else if (y == 2 && Math.abs(x) >= 2 && z >= -7 && z <= 12 && (z & 1) == 0) st = glass;
                    else if (y == 1 && Math.abs(x) >= 2 && z >= -9 && z <= 14) st = blue;
                    else st = white;
                    put(m, x, y, z, st);
                }
            }
        }
        // потолочные лампы
        for (int z : new int[]{-8, -4, 0, 4, 8}) {
            for (int y = 9; y >= 1; y--) {
                if (m.containsKey(new BlockPos(0, y, z))) { put(m, 0, y - 1, z, b(Blocks.SEA_LANTERN)); break; }
            }
        }
        // ковровая дорожка и кресла
        for (int z = -12; z <= 12; z++) if (m.containsKey(new BlockPos(0, 0, z))) put(m, 0, 0, z, blue); // синяя дорожка в проходе
        for (int z = -4; z <= 8; z += 2) for (int x : new int[]{-2, -1, 1, 2}) add(m, x, 1, z, seat);
        add(m, -1, 1, -12, seat); add(m, 1, 1, -12, seat);
        // приборная панель + штурвал
        for (int x = -1; x <= 1; x++) put(m, x, 1, -14, black);
        put(m, CONTROLLER_OFF.getX(), CONTROLLER_OFF.getY(), CONTROLLER_OFF.getZ(), SkylinerMod.CONTROLLER.defaultBlockState());

        // ---------- Двери и трапы (двери открываются ПКМ даже в полёте) ----------
        for (int sd = -1; sd <= 1; sd += 2) {
            Direction dir = sd > 0 ? Direction.EAST : Direction.WEST;
            BlockState d = b(Blocks.BIRCH_DOOR).setValue(DoorBlock.FACING, dir);
            put(m, 3 * sd, 1, -6, d.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
            put(m, 3 * sd, 2, -6, d.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
            for (int y = GEAR_Y; y <= 1; y++) put(m, 4 * sd, y, -6, b(Blocks.LADDER).setValue(LadderBlock.FACING, dir));
        }

        // ---------- Крылья ----------
        for (int sd = -1; sd <= 1; sd += 2) {
            for (int k = 0; k <= 12; k++) {
                int x = 3 + k, y = k / 5;
                int zl = (int) Math.ceil(-2 + k * 0.85), zt = (int) Math.floor(7 + k * 0.35);
                for (int z = zl; z <= zt; z++) {
                    BlockState st = z == zl ? gray : (k >= 11 ? blue : white);
                    add(m, sd * x, y, z, st);
                    if (k % 5 == 0 && k > 0) add(m, sd * x, y - 1, z, st);
                }
            }
            for (int y = 3; y <= 6; y++) for (int z = 10; z <= 11; z++) put(m, sd * 15, y, z, blue); // винглеты
        }
        // ---------- Двигатели ----------
        for (int sd = -1; sd <= 1; sd += 2) {
            int cx = sd * 7;
            for (int z = -3; z <= 3; z++)
                for (int dx = -1; dx <= 1; dx++)
                    for (int dy = -1; dy <= 1; dy++) {
                        if (Math.abs(dx) == 1 && Math.abs(dy) == 1) continue;
                        boolean end = z == -3 || z == 3;
                        BlockState st = (end && dx == 0 && dy == 0) ? black : end ? gray : white;
                        put(m, cx + dx, -1 + dy, z, st);
                    }
        }
        // ---------- Хвост ----------
        for (int y = 4; y <= 13; y++) {
            int zl = (int) Math.ceil(8 + (y - 4) * 0.85);
            for (int z = zl; z <= 17; z++) add(m, 0, y, z, y >= 9 ? blue : (z == zl ? gray : white));
        }
        for (int sd = -1; sd <= 1; sd += 2)
            for (int x = 2; x <= 7; x++) {
                int zl = (int) Math.ceil(12 + (x - 2) * 0.9), zt = (int) Math.floor(16 + (x - 2) * 0.3);
                for (int z = zl; z <= zt; z++) add(m, sd * x, 3, z, x >= 6 ? blue : white);
            }
        // ---------- Шасси ----------
        put(m, 0, -2, -11, bars); put(m, 0, GEAR_Y, -11, black);
        for (int sd = -1; sd <= 1; sd += 2) {
            put(m, 2 * sd, -1, 3, bars); put(m, 2 * sd, -2, 3, bars);
            for (int z = 3; z <= 4; z++) { put(m, 2 * sd, GEAR_Y, z, black); put(m, 3 * sd, GEAR_Y, z, black); }
        }

        List<Cell> out = new ArrayList<>();
        m.forEach((k, v) -> out.add(new Cell(k, v)));
        return out;
    }
}
