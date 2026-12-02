package com.example.skyliner;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Управляет самолётом: двигает ВСЕ блоки самолёта и игроков на борту.
 * Режимы: 0 стоянка, 1 ручной (жжёт топливо), 2 автопилот (вечный), 3 падение.
 */
public class AircraftBlockEntity extends BlockEntity {
    public static final Set<AircraftBlockEntity> ALL = new HashSet<>();

    static final int STEP = 2;                       // двигаем самолёт на 1 блок каждые STEP тиков (10 блоков/с). Если лагает — поставь 3 или 4
    static final int TICKS_PER_BUCKET = 1200;        // 1 ведро = 1 минута, значит 2 ведра = 2 минуты
    static final int MAX_FUEL = 20 * TICKS_PER_BUCKET;
    static final int AUTO_LOOP = 40;                 // автопилот поворачивает направо каждые 40 блоков (летает «квадратом»)
    static final int PARKED = 0, MANUAL = 1, AUTO = 2, FALLING = 3;
    static final int[][] FWD = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};

    public BlockPos pivot;
    public int rot, fuel, mode, age, loop, turnCd, fallStep;
    private boolean unloaded;

    public AircraftBlockEntity(BlockPos pos, BlockState state) {
        super(SkylinerMod.CONTROLLER_BE, pos, state);
        this.pivot = pos.subtract(PlaneTemplate.CONTROLLER_OFF);
    }

    // ---------- сохранение ----------
    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.putInt("px", pivot.getX()); out.putInt("py", pivot.getY()); out.putInt("pz", pivot.getZ());
        out.putInt("rot", rot); out.putInt("fuel", fuel); out.putInt("mode", mode); out.putInt("loop", loop);
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        pivot = new BlockPos(in.getIntOr("px", 0), in.getIntOr("py", 0), in.getIntOr("pz", 0));
        rot = in.getIntOr("rot", 0); fuel = in.getIntOr("fuel", 0);
        mode = in.getIntOr("mode", 0); loop = in.getIntOr("loop", 0);
    }

    @Override
    public void setRemoved() {
        ALL.remove(this);
        super.setRemoved();
    }

    // ---------- вспомогательное ----------
    public boolean addBucket() {
        if (fuel + TICKS_PER_BUCKET > MAX_FUEL) return false;
        fuel += TICKS_PER_BUCKET;
        setChanged();
        return true;
    }

    public String fuelText() {
        int s = fuel / 20;
        return String.format("%d:%02d (%.1f вед.)", s / 60, s % 60, fuel / (double) TICKS_PER_BUCKET);
    }

    private BlockPos cellPos(PlaneTemplate.Cell c) { return pivot.offset(PlaneTemplate.rotate(c.off(), rot)); }

    public boolean isCell(BlockPos pos) {
        for (PlaneTemplate.Cell c : PlaneTemplate.cells()) if (cellPos(c).equals(pos)) return true;
        return false;
    }

    public static AircraftBlockEntity findPlaneAt(ServerLevel level, BlockPos pos) {
        for (AircraftBlockEntity be : ALL) {
            if (be.getLevel() != level || be.isRemoved()) continue;
            if (Math.abs(be.pivot.getX() - pos.getX()) > 22 || Math.abs(be.pivot.getZ() - pos.getZ()) > 22
                    || Math.abs(be.pivot.getY() - pos.getY()) > 22) continue;
            if (be.isCell(pos)) return be;
        }
        return null;
    }

    private boolean onGround(ServerLevel level) {
        for (PlaneTemplate.Cell c : PlaneTemplate.cells())
            if (c.off().getY() == PlaneTemplate.GEAR_Y && !level.getBlockState(cellPos(c).below()).isAir()) return true;
        return false;
    }

    private static float yawOf(int rot) { return (180 + 90 * rot) % 360; }

    private void say(ServerLevel level, String msg, boolean bar) {
        for (ServerPlayer p : level.players())
            if (p.distanceToSqr(pivot.getX(), pivot.getY(), pivot.getZ()) < 40 * 40)
                p.displayClientMessage(Component.literal(msg), bar);
    }

    private String modeName() {
        return switch (mode) { case MANUAL -> "Ручной"; case AUTO -> "Автопилот ∞"; case FALLING -> "ПАДЕНИЕ!"; default -> "Стоянка"; };
    }

    // ---------- взаимодействие со штурвалом ----------
    public void onUse(ServerLevel level, Player p) {
        if (p.isShiftKeyDown()) {
            if (mode == PARKED) { p.displayClientMessage(Component.literal("Двигатель выключен. Топливо: " + fuelText()), true); return; }
            if (mode != FALLING && onGround(level)) { mode = PARKED; setChanged(); say(level, "Двигатель выключен", true); }
            else p.displayClientMessage(Component.literal("В воздухе двигатель не выключить — включи автопилот или сядь"), true);
            return;
        }
        switch (mode) {
            case PARKED -> {
                mode = fuel > 0 ? MANUAL : AUTO;
                loop = 0;
            }
            case MANUAL -> mode = AUTO;
            case AUTO -> {
                if (fuel > 0) mode = MANUAL;
                else { p.displayClientMessage(Component.literal("Нет топлива — ручной режим недоступен"), true); return; }
            }
            default -> { p.displayClientMessage(Component.literal("Поздно... 😬"), true); return; }
        }
        setChanged();
        say(level, "✈ Режим: " + modeName() + "  ⛽ " + fuelText()
                + (mode == MANUAL ? "  |  Управление: Shift у штурвала + взгляд (вверх/вниз/в сторону)" : ""), true);
    }

    // ---------- главный тик ----------
    public void serverTick(ServerLevel level) {
        ALL.add(this);
        age++;
        if (mode != PARKED && age % 10 == 0) {
            for (ServerPlayer p : level.players())
                if (p.distanceToSqr(pivot.getX(), pivot.getY(), pivot.getZ()) < 24 * 24)
                    p.displayClientMessage(Component.literal("✈ " + modeName() + "   ⛽ " + (mode == AUTO ? "∞" : fuelText())), true);
        }
        if (mode == PARKED) return;
        if (mode == MANUAL && --fuel <= 0) {
            fuel = 0; mode = FALLING; setChanged();
            say(level, "⛽ ТОПЛИВО КОНЧИЛОСЬ! Самолёт падает!", false);
        }
        if (turnCd > 0) turnCd--;
        if (age % STEP != 0) return;

        int[] f = FWD[rot];
        switch (mode) {
            case MANUAL -> {
                boolean ground = onGround(level);
                int dy = 0, turn = 0;
                Player pilot = pilot(level);
                if (pilot != null) {
                    float pitch = pilot.getXRot();
                    if (pitch < -25) dy = 1; else if (pitch > 25) dy = -1;
                    float diff = Mth.wrapDegrees(pilot.getYRot() - yawOf(rot));
                    if (turnCd == 0 && Math.abs(diff) > 60) turn = diff > 0 ? 1 : -1;
                }
                if (turn != 0) { turnCd = 25; if (move(level, 0, 0, 0, turn)) return; }
                if (dy < 0 && ground) { mode = PARKED; setChanged(); say(level, "🛬 Посадка! Двигатель выключен", true); return; }
                if (move(level, f[0], dy, f[1], 0)) return;
                if (dy != 0 && move(level, f[0], 0, f[1], 0)) return;
                if (!ground && !unloaded) crash(level);
            }
            case AUTO -> {
                if (++loop >= AUTO_LOOP) { loop = 0; if (move(level, 0, 0, 0, 1)) return; }
                int dy = onGround(level) ? 1 : 0;
                if (move(level, f[0], dy, f[1], 0)) return;
                move(level, 0, 1, 0, 0); // препятствие впереди — набираем высоту
            }
            case FALLING -> {
                fallStep++;
                boolean fw = fallStep % 2 == 0;
                if (move(level, fw ? f[0] : 0, -1, fw ? f[1] : 0, 0)) return;
                if (move(level, 0, -1, 0, 0)) return;
                if (!unloaded) crash(level);
            }
            default -> {}
        }
    }

    private Player pilot(ServerLevel level) {
        BlockPos c = worldController();
        Player best = null;
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || !p.isShiftKeyDown()) continue;
            if (p.distanceToSqr(c.getX() + 0.5, c.getY(), c.getZ() + 0.5) <= 16) best = p;
        }
        return best;
    }

    private BlockPos worldController() { return pivot.offset(PlaneTemplate.rotate(PlaneTemplate.CONTROLLER_OFF, rot)); }

    // ---------- движение всей конструкции ----------
    /** @return true — самолёт сдвинут (этот BlockEntity после этого уже «мёртв», сразу делай return). */
    private boolean move(ServerLevel level, int dx, int dy, int dz, int dRot) {
        unloaded = false;
        int nr = (rot + dRot) & 3;
        BlockPos np = pivot.offset(dx, dy, dz);
        List<PlaneTemplate.Cell> cells = PlaneTemplate.cells();
        int n = cells.size();
        BlockPos[] oldP = new BlockPos[n], newP = new BlockPos[n];
        Set<Long> oldSet = new HashSet<>(n * 2), newSet = new HashSet<>(n * 2);
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (int i = 0; i < n; i++) {
            BlockPos off = cells.get(i).off();
            oldP[i] = pivot.offset(PlaneTemplate.rotate(off, rot));
            newP[i] = np.offset(PlaneTemplate.rotate(off, nr));
            oldSet.add(oldP[i].asLong()); newSet.add(newP[i].asLong());
            minX = Math.min(minX, oldP[i].getX()); maxX = Math.max(maxX, oldP[i].getX());
            minY = Math.min(minY, oldP[i].getY()); maxY = Math.max(maxY, oldP[i].getY());
            minZ = Math.min(minZ, oldP[i].getZ()); maxZ = Math.max(maxZ, oldP[i].getZ());
        }
        // проверка пути
        for (int i = 0; i < n; i++) {
            BlockPos p = newP[i];
            if (!level.hasChunkAt(p)) { unloaded = true; return false; }
            if (level.isOutsideBuildHeight(p)) return false;
            if (!oldSet.contains(p.asLong())) {
                BlockState s = level.getBlockState(p);
                if (!s.isAir() && !s.canBeReplaced()) return false;
            }
        }
        BlockState[] st = new BlockState[n];
        for (int i = 0; i < n; i++) st[i] = PlaneTemplate.rotState(level.getBlockState(oldP[i]), dRot);

        // кого везём (стоят на самолёте / внутри него)
        List<Entity> carried = new ArrayList<>();
        AABB box = new AABB(minX - 1, minY - 1, minZ - 1, maxX + 2, maxY + 6, maxZ + 2);
        for (Entity e : level.getEntities((Entity) null, box, x -> true)) {
            if (e.isPassenger() || (e instanceof Player pl && pl.isSpectator())) continue;
            int ex = Mth.floor(e.getX()), ey = Mth.floor(e.getY()), ez = Mth.floor(e.getZ());
            for (int k = 0; k <= 4; k++)
                if (oldSet.contains(BlockPos.asLong(ex, ey - k, ez))) { carried.add(e); break; }
        }

        // переставляем блоки
        int ctrlFuel = fuel, ctrlMode = mode, ctrlAge = age, ctrlLoop = loop, ctrlTurn = turnCd, ctrlFall = fallStep;
        BlockPos oldPivot = pivot;
        for (int i = 0; i < n; i++)
            if (!newSet.contains(oldP[i].asLong())) level.setBlock(oldP[i], Blocks.AIR.defaultBlockState(), 18);
        for (int i = 0; i < n; i++) level.setBlock(newP[i], st[i], 18);

        BlockPos newCtrl = np.offset(PlaneTemplate.rotate(PlaneTemplate.CONTROLLER_OFF, nr));
        if (level.getBlockEntity(newCtrl) instanceof AircraftBlockEntity nb) {
            nb.pivot = np; nb.rot = nr; nb.fuel = ctrlFuel; nb.mode = ctrlMode; nb.age = ctrlAge;
            nb.loop = ctrlLoop; nb.turnCd = ctrlTurn; nb.fallStep = ctrlFall;
            nb.setChanged();
        }

        // двигаем пассажиров
        double cx = oldPivot.getX() + 0.5, cz = oldPivot.getZ() + 0.5;
        for (Entity e : carried) {
            Vec3 o = e.position(), nw;
            if (dRot == 0) nw = o.add(dx, dy, dz);
            else {
                double rx = o.x - cx, rz = o.z - cz;
                nw = dRot > 0 ? new Vec3(cx - rz, o.y, cz + rx) : new Vec3(cx + rz, o.y, cz - rx);
            }
            if (e instanceof ServerPlayer sp) {
                sp.connection.teleport(
                        new PositionMoveRotation(nw.subtract(o), Vec3.ZERO, dRot * 90f, 0f),
                        EnumSet.of(Relative.X, Relative.Y, Relative.Z, Relative.X_ROT, Relative.Y_ROT,
                                Relative.DELTA_X, Relative.DELTA_Y, Relative.DELTA_Z));
            } else {
                e.setPos(nw);
                if (dRot != 0) e.setYRot(e.getYRot() + dRot * 90f);
            }
        }
        return true;
    }

    // ---------- крушение ----------
    private void crash(ServerLevel level) {
        Vec3 c = Vec3.atCenterOf(pivot);
        BlockPos ctrl = worldController();
        List<PlaneTemplate.Cell> cells = PlaneTemplate.cells();
        List<BlockPos> ps = new ArrayList<>();
        for (PlaneTemplate.Cell cell : cells) ps.add(cellPos(cell));
        mode = PARKED;
        ALL.remove(this);
        say(level, "💥 САМОЛЁТ РАЗБИЛСЯ!", false);
        level.explode(null, c.x, c.y, c.z, 6f, Level.ExplosionInteraction.NONE); // урон по игрокам, блоки не ломает

        RandomSource r = level.random;
        List<BlockPos> fire = new ArrayList<>();
        for (BlockPos p : ps) {
            BlockState cur = level.getBlockState(p);
            double v = r.nextDouble();
            BlockState ns;
            if (p.equals(ctrl) || v < 0.30) ns = Blocks.AIR.defaultBlockState();
            else if (v < 0.50) ns = cur;
            else if (v < 0.65) ns = Blocks.COAL_BLOCK.defaultBlockState();
            else if (v < 0.78) ns = Blocks.BLACK_CONCRETE_POWDER.defaultBlockState();
            else if (v < 0.88) ns = Blocks.IRON_BARS.defaultBlockState();
            else ns = Blocks.GRAY_CONCRETE.defaultBlockState();
            level.setBlock(p, ns, 3);
            if (!ns.isAir() && r.nextFloat() < 0.15f) fire.add(p.above());
        }
        // обломки, висящие в воздухе, падают вниз
        for (BlockPos p : ps) {
            BlockState s = level.getBlockState(p);
            if (!s.isAir() && level.getBlockState(p.below()).isAir() && r.nextFloat() < 0.6f) {
                FallingBlockEntity fb = FallingBlockEntity.fall(level, p, s);
                fb.disableDrop();
            }
        }
        for (BlockPos p : fire) if (level.getBlockState(p).isAir()) level.setBlock(p, Blocks.FIRE.defaultBlockState(), 3);
    }
}
