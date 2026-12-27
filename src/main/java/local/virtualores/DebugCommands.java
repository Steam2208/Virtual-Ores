package local.virtualores;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.joml.Vector3f;

public final class DebugCommands {
    private static final Map<UUID, Marker> MARKERS = new HashMap<>();
    private static final SimpleCommandExceptionType WRONG_WORLD = new SimpleCommandExceptionType(
            Component.literal("В этом измерении нет доступного профиля."));
    private static final SimpleCommandExceptionType DISABLED = new SimpleCommandExceptionType(
            Component.literal("Виртуальная генерация выключена в сохранённом профиле этого мира."));

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        var root = Commands.literal("vore").requires(s -> s.hasPermission(2))
                .executes(c -> help(c.getSource()))
                .then(Commands.literal("help").executes(c -> help(c.getSource())))
                .then(Commands.literal("status").executes(c -> status(c.getSource())))
                .then(Commands.literal("stop").executes(c -> {
                    MARKERS.remove(c.getSource().getPlayerOrException().getUUID());
                    tell(c.getSource(), "Маркеры выключены."); return 1;
                }))
                .then(Commands.literal("probe").executes(c -> probeLook(c.getSource()))
                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .executes(c -> probe(c.getSource(), BlockPosArgument.getBlockPos(c, "pos")))));
        for (String action : List.of("find", "show")) {
            root.then(Commands.literal(action)
                    .then(Commands.argument("ore", StringArgumentType.word())
                            .suggests((c, b) -> {
                                for (OreKind ore : runtime(c.getSource(), false).geology.ores())
                                    if (ore.id.startsWith(b.getRemaining().toLowerCase(java.util.Locale.ROOT))) b.suggest(ore.id);
                                return b.buildFuture();
                            })
                            .executes(c -> search(c, action, 96))
                            .then(Commands.argument("radius", IntegerArgumentType.integer(16, 128))
                                    .executes(c -> search(c, action, IntegerArgumentType.getInteger(c, "radius"))))));
        }
        dispatcher.register(root);
    }

    private static RuntimeWorld runtime(CommandSourceStack source, boolean requireEnabled) throws CommandSyntaxException {
        RuntimeWorld state = VirtualOres.world(source.getLevel());
        if (state == null) throw WRONG_WORLD.create();
        if (requireEnabled && !state.settings.enabled()) throw DISABLED.create();
        return state;
    }
    private static void tell(CommandSourceStack source, String text) {
        source.sendSuccess(() -> Component.literal("[Virtual Ores] " + text), false);
    }

    private static int help(CommandSourceStack source) {
        tell(source, "Версия 0.4.1: отдельные правила руд для каждого измерения. Нужны читы/права оператора.");
        tell(source, "В новых мирах режим включён по умолчанию; настройте его до создания мира на экране «Виртуальные руды…».");
        tell(source, "/vore find diamond [радиус 16–128] — найти ещё не вскрытую руду в ЗАГРУЖЕННЫХ новых чанках.");
        tell(source, "/vore show diamond [радиус] — частицы на 30 секунд; /vore stop — убрать маркеры.");
        tell(source, "/vore probe [x y z] — проверить блок (без координат: под прицелом); /vore status — состояние.");
        tell(source, "Доступные руды: подсказки после /vore find. Модовые ID пишутся целиком: mod:ore.");
        tell(source, "Для проверки создайте новый мир: spectator → /tp @s 10000 -40 10000 → find diamond. Команда включения не нужна.");
        tell(source, "Частицы НЕ видны сквозь камень. В новых чанках руда у воздуха/воды видна сразу; закрытую вскрывайте через СОСЕДНИЙ блок.");
        return 1;
    }

    private static int status(CommandSourceStack source) throws CommandSyntaxException {
        RuntimeWorld s = runtime(source, false);
        tell(source, "0.4.1 / геология v" + s.geology.version() + "; " + (s.settings.enabled() ? "ВКЛЮЧЕНО" : "ВЫКЛЮЧЕНО")
                + "; измерение: " + s.level.dimension().location() + "; активных руд: " + s.geology.ores().size()
                + "; проявлено за запуск: " + s.revealed + "; удалено при подготовке новых чанков: " + s.stripped
                + "; подготовка чанков: " + s.fresh.size() + "; очередь вскрытия: " + s.backlog() + "; пропущено при переполнении: " + s.dropped);
        if (source.getEntity() instanceof ServerPlayer player) {
            ChunkLedger data = s.ledger(s.loadedChunk(player.blockPosition()));
            tell(source, "Текущий чанк: " + (data == null ? "НЕ виртуальный (старая территория или ещё готовится)" : "виртуальный") + ".");
        }
        return 1;
    }

    private static int probeLook(CommandSourceStack source) throws CommandSyntaxException {
        HitResult hit = source.getPlayerOrException().pick(8.0, 0, false);
        if (hit.getType() != HitResult.Type.BLOCK) {
            tell(source, "Наведитесь на блок в пределах 8 блоков или укажите /vore probe x y z."); return 0;
        }
        return probe(source, ((BlockHitResult) hit).getBlockPos());
    }

    private static int probe(CommandSourceStack source, BlockPos pos) throws CommandSyntaxException {
        RuntimeWorld s = runtime(source, false);
        if (s.level.isOutsideBuildHeight(pos)) { tell(source, "За пределами высоты мира."); return 0; }
        OreKind kind = s.geology.oreAt(pos.getX(), pos.getY(), pos.getZ());
        LevelChunk chunk = s.loadedChunk(pos);
        String result;
        if (chunk == null) result = "чанк НЕ загружен, проверена только математическая карта";
        else {
            ChunkLedger ledger = s.ledger(chunk);
            BlockState block = chunk.getBlockState(pos);
            if (ledger == null) result = "НЕ виртуальный чанк — проявления здесь нет";
            else if (s.palette.ore(block)) result = "реальный рудный блок";
            else if (s.spent(ledger, pos)) result = "позиция обработана/заменена — повторного появления НЕ будет";
            else if ((kind == null ? !s.palette.anyHost(block) : !s.palette.host(kind, block))) result = "нет подходящей породы — проявления НЕ будет";
            else result = "нетронутая порода" + (kind == null ? ", руды нет" : ", руда проявится при вскрытии соседа");
        }
        tell(source, xyz(pos) + ": карта = " + (kind == null ? "пусто" : kind.label) + "; " + result
                + (s.settings.enabled() ? "" : "; МОД ВЫКЛЮЧЕН"));
        return 1;
    }

    private static int search(CommandContext<CommandSourceStack> c, String action, int radius) throws CommandSyntaxException {
        CommandSourceStack source = c.getSource();
        RuntimeWorld s = runtime(source, true);
        ServerPlayer player = source.getPlayerOrException();
        String name = StringArgumentType.getString(c, "ore");
        OreKind kind = null;
        for (OreKind ore : s.geology.ores()) if (ore.id.equals(name)) { kind = ore; break; }
        if (kind == null) { tell(source, "Неизвестная руда. Список: /vore help"); return 0; }
        boolean show = action.equals("show");
        SearchResult result = collect(s, player.blockPosition(), kind, radius, show ? 128 : 1);
        if (result.positions.isEmpty()) {
            tell(source, "Не найдена нетронутая " + kind.label + " в загруженных виртуальных чанках в радиусе " + radius
                    + " по горизонтали. Проверьте /vore status, дождитесь загрузки и переместитесь на новую территорию."
                    + (result.limited ? " Достигнут лимит проверки; попробуйте меньший радиус." : ""));
            return 0;
        }
        BlockPos pos = result.positions.getFirst();
        tell(source, kind.label + ": " + xyz(pos)
                + (result.limited ? " (лучший результат в пределах бюджета поиска)" : "")
                + ". Дистанция: " + Math.round(Math.sqrt(pos.distSqr(player.blockPosition()))) + ". Это пока КАМЕНЬ: вскройте соседний блок.");
        source.sendSuccess(() -> Component.literal("[Подставить телепорт — сначала /gamemode spectator]")
                .withStyle(style -> style.withColor(ChatFormatting.AQUA).withUnderlined(true)
                        .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND,
                                "/tp @s " + (pos.getX() + 0.5) + " " + pos.getY() + " " + (pos.getZ() + 0.5)))), false);
        if (show) {
            MARKERS.put(player.getUUID(), new Marker(player.server, s, kind,
                    result.positions, player.server.getTickCount() + 600));
            tell(source, "Показано точек: " + result.positions.size() + ", на 30 секунд. Внутри породы смотрите в spectator. /vore stop — выключить."
                    + (result.limited ? " Поиск ограничен бюджетом; показана часть точек." : ""));
        }
        return result.positions.size();
    }

    /** Bounded diagnostics: never loads chunks; no full radius-cubed scan. */
    static SearchResult collect(RuntimeWorld state, BlockPos origin, OreKind ore, int radius, int limit) {
        if(state.geology.version()==2)return collectFilaments(state,origin,ore,radius,limit);
        List<Geology.Vein> veins = state.geology.candidates(ore,
                origin.getX() - radius, ore.minY, origin.getZ() - radius,
                origin.getX() + radius, ore.maxY, origin.getZ() + radius);
        veins.sort(Comparator.comparingDouble(v -> lowerDistance(v, origin)));
        List<BlockPos> found = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        int checked = 0;
        boolean limited = false;
        double best = Double.POSITIVE_INFINITY;
        outer: for (Geology.Vein v : veins) {
            if (limit == 1 && lowerDistance(v, origin) > best) break;
            for (int x = (int) Math.floor(v.x() - v.rx()); x <= (int) Math.ceil(v.x() + v.rx()); x++)
                for (int y = Math.max(ore.minY, (int) Math.floor(v.y() - v.ry())); y <= Math.min(ore.maxY, (int) Math.ceil(v.y() + v.ry())); y++)
                    for (int z = (int) Math.floor(v.z() - v.rz()); z <= (int) Math.ceil(v.z() + v.rz()); z++) {
                        if (!v.contains(x, y, z) || Math.abs((long) x - origin.getX()) > radius
                                || Math.abs((long) z - origin.getZ()) > radius) continue;
                        if (++checked > 25000) { limited = true; break outer; }
                        BlockPos pos = new BlockPos(x, y, z);
                        if (state.level.isOutsideBuildHeight(pos) || !seen.add(pos.asLong())) continue;
                        LevelChunk chunk = state.loadedChunk(pos);
                        ChunkLedger ledger = state.ledger(chunk);
                        if (ledger == null || state.spent(ledger, pos) || !state.palette.host(ore, chunk.getBlockState(pos))) continue;
                        if (state.geology.oreAt(x, y, z, k -> state.palette.host(k, chunk.getBlockState(pos))) != ore) continue;
                        double distance = pos.distSqr(origin);
                        if (limit == 1) {
                            if (distance < best) { found.clear(); found.add(pos); best = distance; }
                        } else {
                            found.add(pos);
                            if (found.size() >= limit) { limited = true; break outer; }
                        }
                    }
        }
        found.sort(Comparator.comparingDouble(p -> p.distSqr(origin)));
        return new SearchResult(List.copyOf(found), limited);
    }

    /** Near-first bounded block scan for the sparse field; never asks for an unloaded chunk. */
    private static SearchResult collectFilaments(RuntimeWorld state,BlockPos origin,OreKind ore,int radius,int limit) {
        List<BlockPos> found=new ArrayList<>();
        int checked=0;
        int lo=Math.max(state.geology.minimumY(ore),state.level.getMinBuildHeight());
        int hi=Math.min(state.geology.maximumY(ore),state.level.getMaxBuildHeight()-1);
        int localLo=Math.max(lo,state.geology.lowerY(ore,origin.getX(),origin.getZ()));
        int localHi=Math.min(hi,state.geology.upperY(ore,origin.getX(),origin.getZ()));
        int cy=Math.max(lo,Math.min(hi,Math.max(localLo,Math.min(localHi,origin.getY()))));
        int reach=Math.max(radius,Math.max(cy-lo,hi-cy));
        boolean limited=false;
        outer: for(int r=0;r<=reach;r++) {
            for(int dx=-Math.min(r,radius);dx<=Math.min(r,radius);dx++)
                for(int dy=Math.max(-r,lo-cy);dy<=Math.min(r,hi-cy);dy++)
                    for(int dz=-Math.min(r,radius);dz<=Math.min(r,radius);dz++) {
                        if(Math.max(Math.abs(dx),Math.max(Math.abs(dy),Math.abs(dz)))!=r)continue;
                        if(++checked>250000){limited=true;break outer;}
                        BlockPos pos=new BlockPos(origin.getX()+dx,cy+dy,origin.getZ()+dz);
                        LevelChunk chunk=state.loadedChunk(pos);
                        ChunkLedger ledger=state.ledger(chunk);
                        if(ledger==null || state.spent(ledger,pos))continue;
                        BlockState host=chunk.getBlockState(pos);
                        if(!state.palette.host(ore,host))continue;
                        if(state.geology.oreAt(pos.getX(),pos.getY(),pos.getZ(),k -> state.palette.host(k,host))!=ore)continue;
                        found.add(pos);
                        if(found.size()>=limit){limited=true;break outer;}
                    }
        }
        found.sort(Comparator.comparingDouble(p -> p.distSqr(origin)));
        return new SearchResult(List.copyOf(found),limited);
    }

    private static double lowerDistance(Geology.Vein v, BlockPos p) {
        double x = Math.max(0, Math.abs(p.getX() + 0.5 - v.x()) - v.rx());
        double y = Math.max(0, Math.abs(p.getY() + 0.5 - v.y()) - v.ry());
        double z = Math.max(0, Math.abs(p.getZ() + 0.5 - v.z()) - v.rz());
        return x * x + y * y + z * z;
    }

    public static void tick(MinecraftServer server) {
        MARKERS.entrySet().removeIf(entry -> {
            Marker marker = entry.getValue();
            if (marker.server != server) return false;
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null || player.serverLevel() != marker.world.level
                    || server.getTickCount() >= marker.expires || !marker.world.settings.enabled()) return true;
            if (server.getTickCount() % 10 == 0) {
                int color = marker.ore.color;
                DustParticleOptions dust = new DustParticleOptions(new Vector3f(
                        ((color >> 16) & 255) / 255f, ((color >> 8) & 255) / 255f, (color & 255) / 255f), 1.3f);
                for (BlockPos pos : marker.positions) {
                    LevelChunk chunk = marker.world.loadedChunk(pos);
                    if (chunk != null) marker.world.level.sendParticles(player, dust, true,
                            pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 1, 0.12, 0.12, 0.12, 0);
                }
            }
            return false;
        });
    }

    public static void clear(MinecraftServer server) { MARKERS.values().removeIf(marker -> marker.server == server); }
    private static String xyz(BlockPos p) { return p.getX() + " " + p.getY() + " " + p.getZ(); }
    record SearchResult(List<BlockPos> positions, boolean limited) {}
    private record Marker(MinecraftServer server, RuntimeWorld world, OreKind ore,
                          List<BlockPos> positions, int expires) {}
}
