package com.ashbill.trainresync.meituan;

import com.ashbill.trainresync.chat.PlayerNotice;
import com.ashbill.trainresync.config.TrainResyncConfig;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.datafixers.util.Either;
import com.mojang.logging.LogUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.TicketType;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import com.ashbill.trainresync.ItemPayout;
import com.ashbill.trainresync.currency.CashPayout;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.items.ItemHandlerHelper;
import net.minecraftforge.items.wrapper.InvWrapper;
import org.slf4j.Logger;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

import static com.ashbill.trainresync.meituan.DeliveryBook.*;

@Mod.EventBusSubscriber(modid = "trainresync")
public final class MeituanService {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Map<MinecraftServer, MeituanService> SERVICES = new IdentityHashMap<>();
    public static final String OFFER_ROW = "trainresync.meituan.offer_row";
    public static final String DISH_LINK = "trainresync:meituan/dish";
    private static final String PREFIX = "【美团】";
    private static final String ERROR = "暂时无法完成操作，请稍后重试。";
    private static final String CHANGED = "选单发生变化，请重新选择。";

    private static final TicketType<UUID> DELIVERY_SITE = TicketType.create("trainresync_delivery_site", UUID::compareTo);
    private final MinecraftServer server;
    private final ServerLevel level;
    private final MeituanConfig config;
    private final DeliveryData data;
    private final DeliveryBook book;
    private RecipeManager qualityRecipes;
    private Set<Item> qualityFoods = Set.of();
    private final Random random = new Random();
    private final Map<UUID, Preview> previews = new HashMap<>();
    private Set<UUID> previousMarkerViewers = Set.of();
    private final LinkedHashMap<UUID, FillJob> jobs = new LinkedHashMap<>();
    private long lastNanos = System.nanoTime();
    private int ticks;

    private MeituanService(MinecraftServer server, MeituanConfig config) {
        this.server = server;
        this.level = server.overworld();
        this.config = config;
        data = level.getDataStorage().computeIfAbsent(DeliveryData::load, DeliveryData::new, "trainresync_meituan");
        if (data.readError != null) throw new IllegalStateException("Meituan save is unreadable; preserved without overwrite", data.readError);
        book = data.book;
        for (String id : config.foods.keySet()) {
            item(id);
            config.foodGroups.getOrDefault(id, List.of()).forEach(MeituanService::item);
        }
        if (!net.minecraftforge.fml.ModList.get().isLoaded("numismatics"))
            throw new IllegalStateException("Meituan requires Numismatics");
        for (var coin : dev.ithundxr.createnumismatics.content.backend.Coin.values())
            item("numismatics:" + coin.getName());
    }

    @SubscribeEvent public static void start(ServerStartedEvent event) {
        try {
            var directory = FMLPaths.CONFIGDIR.get();
            if (!TrainResyncConfig.load(TrainResyncConfig.file(directory, "trainresync.json")).meituan()) return;
            MeituanConfig config = MeituanConfig.load(TrainResyncConfig.file(directory, "meituan.json"));
            SERVICES.put(event.getServer(), new MeituanService(event.getServer(), config));
        } catch (Exception error) { LOGGER.error("Meituan disabled: configuration, required items or saved data unavailable", error); }
    }

    @SubscribeEvent public static void stopping(ServerStoppingEvent event) {
        MeituanService service = SERVICES.get(event.getServer());
        if (service != null) {
            service.jobs.values().forEach(FillJob::releaseTicket);
            service.jobs.clear();
            service.advanceClock();
            service.data.setDirty();
        }
    }

    @SubscribeEvent public static void stopped(ServerStoppedEvent event) { SERVICES.remove(event.getServer()); }

    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MeituanService service = SERVICES.get(event.getServer());
        if (service != null) service.tick();
    }

    @SubscribeEvent public static void commands(RegisterCommandsEvent event) {
        registerCommands(event, "meituan", "diancan", "quxiaodiancan", "jiedan", "songda", "chakandingdan");
        registerCommands(event, "美团", "点餐", "取消点餐", "接单", "送达", "查看订单");
        registerCommands(event, "niijima-delivery", "order", "cancel", "accept", "deliver", "status");
        event.getDispatcher().register(Commands.literal("niijima-debug")
                .requires(source -> source.hasPermission(2) && SERVICES.containsKey(source.getServer()))
                .then(Commands.literal("meituan")
                        .then(Commands.literal("resetCooldown")
                                .then(Commands.argument("player", EntityArgument.player())
                                        .executes(context -> resetCooldown(context.getSource(), EntityArgument.getPlayer(context, "player")))))));
    }

    private static void registerCommands(RegisterCommandsEvent event, String root, String order, String cancel,
                                         String accept, String deliver, String status) {
        event.getDispatcher().register(Commands.literal(root)
                .requires(source -> SERVICES.containsKey(source.getServer()))
                .executes(context -> run(context.getSource(), "jiedan", null))
                .then(Commands.literal(order).executes(context -> run(context.getSource(), "diancan", null)))
                .then(Commands.literal(cancel).executes(context -> run(context.getSource(), "quxiaodiancan", null)))
                .then(Commands.literal(deliver).executes(context -> run(context.getSource(), "songda", null)))
                .then(Commands.literal(status).executes(context -> run(context.getSource(), "status", null)))
                .then(Commands.literal(accept).executes(context -> run(context.getSource(), "jiedan", null))
                        .then(Commands.argument("id", StringArgumentType.greedyString())
                                .executes(context -> run(context.getSource(), "jiedan", StringArgumentType.getString(context, "id"))))));
    }

    private static int resetCooldown(CommandSourceStack source, ServerPlayer target) {
        MeituanService service = SERVICES.get(source.getServer());
        service.book.courier(target.getUUID()).resetAnimalCooldown();
        service.data.setDirty();
        PlayerNotice.reply(source, () -> Component.literal("已重置 " + target.getGameProfile().getName() + " 的动物单冷却。"), false);
        return 1;
    }

    private static int run(CommandSourceStack source, String action, String id) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        MeituanService service = SERVICES.get(source.getServer());
        if (service == null) { message(player, ERROR); return 0; }
        if (player.level() != service.level && (action.equals("diancan") || action.equals("songda"))) {
            message(player, "只能在主世界送餐！");
            return 0;
        }
        try {
            service.advanceClock();
            service.expireActive();
            switch (action) {
                case "diancan" -> service.request(player);
                case "quxiaodiancan" -> service.cancel(player);
                case "songda" -> service.deliver(player);
                case "status" -> {
                    Courier courier = service.book.couriers.get(player.getUUID());
                    activeMessage(player, courier == null ? null : courier.active, false);
                }
                default -> service.listOrAccept(player, id);
            }
            service.data.setDirty();
            return 1;
        } catch (RuntimeException error) {
            LOGGER.error("Meituan command failed: {} for {}", action, player.getUUID(), error);
            message(player, ERROR);
            return 0;
        }
    }

    private void advanceClock() {
        long now = System.nanoTime();
        long millis = (now - lastNanos) / 1_000_000L;
        if (millis > 0) { book.runningMillis += millis; lastNanos += millis * 1_000_000L; }
    }

    private void tick() {
        advanceClock();
        if (++ticks % 20 == 0) { expireActive(); data.setDirty(); }
        if (ticks % 10 == 0) markers();
        // A bounded round-robin step; chunk futures complete through Minecraft's own chunk pipeline.
        if (!jobs.isEmpty()) {
            UUID viewer = jobs.keySet().iterator().next();
            FillJob job = jobs.remove(viewer);
            ServerPlayer player = server.getPlayerList().getPlayer(viewer);
            if (player == null) {
                job.releaseTicket();
                return;
            }
            try {
                if (!job.step(player)) jobs.put(viewer, job);
                else if (book.courier(viewer).active == null) show(player);
            } catch (RuntimeException error) {
                job.releaseTicket();
                LOGGER.error("Meituan terrain search failed for {}", viewer, error);
                message(player, ERROR);
            }
        }
    }

    private void request(ServerPlayer player) {
        BlockPos chosen = findDeliverySpace(player.blockPosition());
        if (chosen == null) { message(player, "外卖箱放置空间不足！"); return; }
        Point point = new Point(chosen.getX(), chosen.getY(), chosen.getZ());
        boolean fresh = !book.requests.containsKey(player.getUUID());
        book.request(player.getUUID(), player.getGameProfile().getName(), point);
        message(player, ownerPrefix(player.getUUID()) + "已成功下单，定位 " + xyz(point) + "，等待接单。");
        String cancelCommand = "/美团 取消点餐";
        MutableComponent cancel = Component.literal(cancelCommand).withStyle(style -> style
                .withColor(ChatFormatting.YELLOW).withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, cancelCommand)));
        PlayerNotice.chat(player, cancel);
        if (fresh) broadcast(player);
    }

    private BlockPos findDeliverySpace(BlockPos origin) {
        if (available(origin)) return origin;
        for (int dy = 0; dy <= 1; dy++)
            for (int dx = -1; dx <= 1; dx++)
                for (int dz = -1; dz <= 1; dz++) {
                    if (dy == 0 && dx == 0 && dz == 0) continue;
                    BlockPos candidate = origin.offset(dx, dy, dz);
                    if (available(candidate)) return candidate;
                }
        return null;
    }

    private boolean available(BlockPos point) {
        return !level.isOutsideBuildHeight(point) && level.getWorldBorder().isWithinBounds(point)
                && level.getBlockState(point).isAir() && level.getFluidState(point).isEmpty();
    }

    private void broadcast(ServerPlayer owner) {
        long today = LocalDate.now(ZoneId.of("Asia/Shanghai")).toEpochDay();
        long start = LocalDate.ofEpochDay(today - 6).atStartOfDay(ZoneId.of("Asia/Shanghai")).toInstant().toEpochMilli();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            UUID id = player.getUUID();
            if (id.equals(owner.getUUID())) continue;
            Courier courier = book.couriers.get(id);
            boolean recentSuccess = courier != null && courier.completed.stream().anyMatch(time -> time >= start);
            if (book.lastBroadcastDay.getOrDefault(id, Long.MIN_VALUE) < today - 6 || recentSuccess) {
                message(player, "收到" + owner.getGameProfile().getName() + "的点餐订单！接单：/美团 接单。");
                book.lastBroadcastDay.put(id, today);
            }
        }
    }

    private String ownerPrefix(UUID owner) {
        long count = book.couriers.values().stream().filter(c -> c.active != null && owner.equals(c.active.order().owner())).count();
        return count > 0 ? "（" + count + " 单 送货中）" : "";
    }

    private void cancel(ServerPlayer player) {
        message(player, book.cancel(player.getUUID()) ? "已取消点餐。" : ownerPrefix(player.getUUID()) + "没有可以取消的点餐。");
    }

    private void listOrAccept(ServerPlayer player, String rawId) {
        UUID viewer = player.getUUID();
        Courier courier = book.courier(viewer);
        if (courier.active != null) { activeMessage(player, courier.active, false); return; }
        Preview previous = previews.get(viewer);
        int index = -1;
        String[] args = rawId == null ? new String[0] : rawId.trim().split(" ", 2);
        if (args.length > 0) try { index = Integer.parseInt(args[0]) - 1; } catch (NumberFormatException ignored) { }
        boolean selecting = previous != null && index >= 0 && index < previous.rows().size();
        boolean linked = args.length == 2;
        if (linked && !selecting) message(player, CHANGED);
        long now = System.currentTimeMillis();
        book.expireAnimals(viewer, now);
        if (jobs.containsKey(viewer)) return;
        if (courier.animals.size() < 5 && courier.orderTarget(now) > 0) {
            if (selecting && (previous.animals() != courier.animalRevision || previous.players() != book.playerRevision))
                message(player, CHANGED);
            previews.remove(viewer);
            Vec3 origin = orderOrigin(player);
            jobs.put(viewer, new FillJob(viewer, origin.x, origin.z));
            return;
        }
        Preview current = preview(player);
        if (!selecting) { show(player, current); return; }
        if (!DeliveryBook.sameSelection(previous, current)
                || (linked && !args[1].equals(offerKey(current.rows().get(index))))) {
            message(player, CHANGED);
            show(player, current);
            return;
        }
        Quote selected = current.rows().get(index);
        if (!book.accept(viewer, selected, config)) { message(player, CHANGED); show(player); return; }
        previews.remove(viewer);
        activeMessage(player, courier.active, true);
        if (selected.order().owner() != null)
            new PlayerNotice("美团", "美团", "订单已被" + player.getGameProfile().getName() + "接单！")
                    .send(server, selected.order().owner(), false);
    }

    private Vec3 orderOrigin(ServerPlayer player) {
        if (player.level().dimension() == Level.NETHER) return player.position().multiply(8, 1, 8);
        if (player.level().dimension() != Level.END) return player.position();
        BlockPos spawn = player.getRespawnPosition();
        return Vec3.atCenterOf(spawn != null && player.getRespawnDimension() == Level.OVERWORLD
                ? spawn : level.getSharedSpawnPos());
    }

    private Preview preview(ServerPlayer player) {
        Vec3 origin = orderOrigin(player);
        return book.preview(player.getUUID(), origin.x, origin.z, System.currentTimeMillis(), config, random);
    }

    private void show(ServerPlayer player) { show(player, preview(player)); }

    private void show(ServerPlayer player, Preview preview) {
        previews.put(player.getUUID(), preview);
        data.setDirty();
        if (preview.rows().isEmpty()) { message(player, "暂无可接订单。"); return; }
        var table = Component.empty().append(Component.translatableWithFallback(OFFER_ROW,
                "%s%s | %s | %s%s", "", "顾客", "价格", "距离", "").withStyle(ChatFormatting.GRAY));
        for (int i = 0; i < preview.rows().size(); i++) {
            Quote quote = preview.rows().get(i);
            MutableComponent price = Component.literal(quote.reward() + "元");
            if (quote.highlighted()) price.withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD);
            String command = "/美团 接单 " + (i + 1) + " " + offerKey(quote);
            var expand = Component.literal("【展开】").withStyle(style -> style.withColor(ChatFormatting.YELLOW).withUnderlined(true)
                    .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, offerDetails(quote)))
                    .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, command)));
            table.append("\n").append(Component.translatableWithFallback(OFFER_ROW, "%s%s | %s | %s | %s",
                    "【" + (i + 1) + "】", quote.order().name(), price, Math.round(quote.distance()) + "米", expand));
        }
        PlayerNotice.chat(player, table);
    }

    // A pinned chat entry may outlive its list position or price.
    private static String offerKey(Quote quote) {
        return quote.order().id() + "/" + quote.reward();
    }

    private MutableComponent offerDetails(Quote quote) {
        Order order = quote.order();
        MutableComponent details = Component.literal("顾客：" + order.name());
        for (Line line : order.menu().lines()) {
            details.append("\n").append(orderItemLine(line));
            line.bonuses().forEach((name, value) -> {
                if (value.compareTo(BigDecimal.ONE) != 0) details.append("（" + name + "×" + number(value) + "）");
            });
        }
        return details.append("\n" + offerPrice(quote, config));
    }

    private static String offerPrice(Quote quote, MeituanConfig config) {
        Order order = quote.order();
        StringBuilder factors = new StringBuilder();
        if (order.menu().hot().compareTo(BigDecimal.ONE) != 0) factors.append(" ×").append(number(order.menu().hot())).append("火爆");
        if (quote.far() && config.farMultiplier.compareTo(BigDecimal.ONE) != 0) factors.append(" ×").append(number(config.farMultiplier)).append("远单");
        if (order.owner() != null && config.playerMultiplier.compareTo(BigDecimal.ONE) != 0) factors.append(" ×").append(number(config.playerMultiplier)).append("玩家单");
        if (config.eventActive) factors.append(" ×").append(number(MeituanConfig.EVENT_MULTIPLIER)).append("活动期间");

        String reward = quote.reward() + "元";
        boolean itemBonus = quote.base().compareTo(quote.subtotal()) != 0;
        if (factors.isEmpty() && !itemBonus) return reward;
        String base = number(quote.base()) + "元";
        if (itemBonus && !factors.isEmpty()) base += " → " + number(quote.subtotal()) + "元";
        return base + factors + " → " + reward;
    }

    private static MutableComponent orderItemLine(Line line) {
        var stack = new ItemStack(item(line.item()));
        var name = stack.getHoverName().copy().withStyle(style -> style.withUnderlined(true).withInsertion(DISH_LINK)
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_ITEM, new HoverEvent.ItemStackInfo(stack))));
        if (line.prank()) name.withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD);
        String mod = new ResourceLocation(line.item()).getNamespace();
        var source = Component.translatableWithFallback("trainresync.meituan.mod." + mod, mod);
        return Component.empty().append(source.append("：").withStyle(ChatFormatting.GRAY))
                .append(name).append(" ×" + line.count());
    }

    private static void activeMessage(ServerPlayer player, Active active, boolean justAccepted) {
        if (active == null) { message(player, "当前没有订单。"); return; }
        MutableComponent details = Component.literal(PREFIX + (justAccepted ? "已接单！" : "当前订单")
                + "\n定位：" + xyz(active.order().point()) + "\n报酬：" + active.reward() + "元");
        for (Line line : active.order().menu().lines()) {
            details.append("\n").append(orderItemLine(line));
        }
        PlayerNotice.chat(player, details);
    }

    private void deliver(ServerPlayer player) {
        Courier courier = book.courier(player.getUUID());
        Active active = courier.active;
        if (active == null) { message(player, "当前没有配送中的订单。"); return; }
        Point point = active.order().point();
        if (point.squaredDistance(player.getX(), player.getY(), player.getZ()) > (double) config.deliveryRadius * config.deliveryRadius) {
            message(player, "距离送达定位过远！（送达定位：" + xyz(point) + "）"); return;
        }
        List<ItemStack> inventory = new ArrayList<>(player.getInventory().items);
        inventory.addAll(player.getInventory().offhand);
        if (level.getRecipeManager() != qualityRecipes) {
            qualityRecipes = level.getRecipeManager();
            if (ForgeRegistries.RECIPE_SERIALIZERS.containsKey(new ResourceLocation("kaleidoscope_cookery", "flex_pot")))
                qualityFoods = CuisineQuality.products(level);
        }
        List<Line> lines = active.order().menu().lines();
        var accepted = config.acceptedItems(lines);
        List<DeliveryInventory.Stock> stock = new ArrayList<>();
        for (ItemStack stack : inventory) {
            String id = ForgeRegistries.ITEMS.getKey(stack.getItem()).toString();
            int bonusHalves = -1;
            String orderedItem = accepted.get(id);
            if (!stack.isEmpty() && orderedItem != null) {
                if (ItemStack.isSameItemSameTags(stack, new ItemStack(stack.getItem()))) bonusHalves = 0;
                else if (qualityFoods.contains(stack.getItem())) bonusHalves = CuisineQuality.bonusHalves(stack);
            }
            stock.add(new DeliveryInventory.Stock(orderedItem, stack.getCount(), bonusHalves));
        }
        var plan = DeliveryInventory.plan(stock, lines);
        if (plan == null) {
            MutableComponent details = Component.literal(PREFIX + "背包中没有足够的餐品！");
            for (Line line : lines) {
                int available = stock.stream().filter(s -> s.bonusHalves() >= 0 && s.item().equals(line.item()))
                        .mapToInt(DeliveryInventory.Stock::count).sum();
                details.append("\n").append(orderItemLine(line)).append("（已有" + available + "）");
            }
            PlayerNotice.chat(player, details);
            return;
        }
        List<ItemStack> foods = new ArrayList<>();
        boolean qualityDish = false;
        int[] removal = plan.removal();
        for (int i = 0; i < removal.length; i++) {
            if (removal[i] == 0) continue;
            ItemStack stack = inventory.get(i);
            qualityDish |= qualityFoods.contains(stack.getItem());
            if (active.order().owner() != null) foods.add(stack.copyWithCount(removal[i]));
        }
        long qualityReward = active.qualityReward(plan.premium(), config);
        long total = Math.addExact(active.reward(), qualityReward);
        List<ItemStack> money = CashPayout.stacks(total);
        if (!money.isEmpty() && !ItemPayout.canDrop(player)) {
            PlayerNotice.chat(player, Component.translatable("trainresync.payout.spectator"));
            return;
        }
        for (int i = 0; i < removal.length; i++) inventory.get(i).shrink(removal[i]);
        player.getInventory().setChanged();
        player.containerMenu.broadcastChanges();
        // Commands and expiration run on the server thread. Consume the active state before side effects.
        courier.active = null;
        courier.recordCompletion(System.currentTimeMillis());
        data.setDirty();
        UUID owner = active.order().owner();
        String name = player.getGameProfile().getName();
        if (owner != null) {
            deliverFood(point, foods);
            new PlayerNotice("美团", "外卖已送达", "您的外卖已由" + name + "送达！（外卖员：" + name + "，位置：" + xyz(point) + "）")
                    .send(server, owner, true);
        } else level.sendParticles(player, ParticleTypes.HAPPY_VILLAGER, true,
                point.x() + 0.5, point.y() + 1, point.z() + 0.5, 25, 0.5, 0.5, 0.5, 0.05);
        boolean paid = ItemPayout.drop(player, money);
        LOGGER.info("Meituan delivered order={} courier={} uuid={} type={} reward={} quality={} total={} paid={}",
                active.order().id(), name, player.getUUID(), owner == null ? "animal" : "player",
                active.reward(), qualityReward, total, paid);
        if (config.broadcastDelivery) {
            Component notice = paid ? Component.translatable("trainresync.meituan.delivered_paid", name, total)
                    : Component.translatable("trainresync.meituan.delivered", name);
            for (ServerPlayer viewer : server.getPlayerList().getPlayers()) {
                UUID id = viewer.getUUID();
                if (!id.equals(player.getUUID()) && !id.equals(owner)) PlayerNotice.chat(viewer, notice);
            }
        }
        if (!paid) {
            PlayerNotice.chat(player, Component.translatable("trainresync.meituan.completed"));
            return;
        }
        message(player, "成功送达！报酬" + active.reward() + "元已发放。");
        if (plan.premium().signum() > 0) message(player, "森罗菜品「品质」额外奖励！" + qualityReward + "元。");
        else if (qualityDish) message(player, "提升森罗菜品的「品质」有机会获得额外奖励哦！");
    }

    private void deliverFood(Point point, List<ItemStack> foods) {
        BlockPos pos = new BlockPos(point.x(), point.y(), point.z());
        ChestBlockEntity chest = null;
        if (available(pos) && level.setBlock(pos, Blocks.CHEST.defaultBlockState(), 3)
                && level.getBlockEntity(pos) instanceof ChestBlockEntity created) chest = created;
        InvWrapper receiver = chest == null ? null : new InvWrapper(chest);
        for (ItemStack stack : foods) {
            ItemStack remaining = receiver == null ? stack : ItemHandlerHelper.insertItemStacked(receiver, stack, false);
            if (!remaining.isEmpty()) drop(remaining, point.x() + 0.5, point.y() + 0.2, point.z() + 0.5);
        }
        if (chest != null) chest.setChanged();
    }

    private void drop(ItemStack stack, double x, double y, double z) {
        ItemEntity entity = new ItemEntity(level, x, y, z, stack);
        entity.setDefaultPickUpDelay();
        if (!level.addFreshEntity(entity)) LOGGER.error("Meituan item entity rejected at {},{},{}: {}", x, y, z, stack);
    }

    private void expireActive() {
        for (Map.Entry<UUID, Courier> entry : book.couriers.entrySet()) {
            Active active = entry.getValue().active;
            if (active == null || active.deadline() > book.runningMillis) continue;
            entry.getValue().active = null;
            data.setDirty();
            new PlayerNotice("美团", "订单已超时", "当前订单已超时失败。").send(server, entry.getKey(), true);
            if (active.order().owner() != null) {
                String name = server.getProfileCache() == null ? entry.getKey().toString()
                        : server.getProfileCache().get(entry.getKey()).map(com.mojang.authlib.GameProfile::getName).orElse(entry.getKey().toString());
                new PlayerNotice("美团", "外卖配送失败", "您的外卖送货失败！（外卖员：" + name + "）")
                        .send(server, active.order().owner(), true);
            }
        }
    }

    private void markers() {
        Map<UUID, Set<BlockPos>> visible = new HashMap<>();
        for (Request request : book.requests.values()) marker(visible, request.owner(), request.point());
        for (Map.Entry<UUID, Courier> entry : book.couriers.entrySet()) {
            Active active = entry.getValue().active;
            if (active == null) continue;
            marker(visible, entry.getKey(), active.order().point());
            if (active.order().owner() != null) marker(visible, active.order().owner(), active.order().point());
        }
        visible.forEach((viewer, points) -> DeliveryMarkers.send(server.getPlayerList().getPlayer(viewer), points));
        for (UUID viewer : previousMarkerViewers) {
            if (!visible.containsKey(viewer)) DeliveryMarkers.send(server.getPlayerList().getPlayer(viewer), Set.of());
        }
        previousMarkerViewers = Set.copyOf(visible.keySet());
    }

    private void marker(Map<UUID, Set<BlockPos>> visible, UUID viewer, Point point) {
        ServerPlayer player = server.getPlayerList().getPlayer(viewer);
        if (player == null || player.level() != level || point.squaredDistance(player.getX(), player.getY(), player.getZ()) > 128 * 128) return;
        if (!visible.computeIfAbsent(viewer, ignored -> new HashSet<>()).add(new BlockPos(point.x(), point.y(), point.z()))) return;
        level.sendParticles(player, ParticleTypes.END_ROD, true, point.x() + 0.5, point.y() + 1.2, point.z() + 0.5,
                3, 0.15, 0.25, 0.15, 0.005);
    }

    private static void message(ServerPlayer player, String text) { PlayerNotice.chat(player, Component.literal(PREFIX + text)); }
    private static String xyz(Point point) { return point.x() + " " + point.y() + " " + point.z(); }
    private static String number(BigDecimal value) { return value.stripTrailingZeros().toPlainString(); }
    private static Item item(String id) {
        ResourceLocation key = new ResourceLocation(id);
        if (!ForgeRegistries.ITEMS.containsKey(key)) throw new IllegalArgumentException("Unknown Meituan item: " + id);
        Item item = ForgeRegistries.ITEMS.getValue(key);
        if (item == null || item == net.minecraft.world.item.Items.AIR) throw new IllegalArgumentException("Invalid Meituan item: " + id);
        return item;
    }

    private final class FillJob {
        final UUID viewer;
        final double centerX, centerZ;
        Search search;
        boolean loadingShown;
        void releaseTicket() { if (search != null) search.releaseTicket(); }
        FillJob(UUID viewer, double x, double z) { this.viewer = viewer; centerX = x; centerZ = z; }
        boolean step(ServerPlayer player) {
            if (search == null) search = new Search(this, random.nextDouble() < config.farProbability);
            Point point = search.step(player);
            if (point == null) return false;
            long expires = System.currentTimeMillis() + 1000L * (config.animalMinSeconds + random.nextInt(config.animalMaxSeconds - config.animalMinSeconds + 1));
            String name = config.animals.get(random.nextInt(config.animals.size())) + "-" + String.format(Locale.ROOT, "%03d", random.nextInt(1000));
            book.addAnimal(viewer, new Order(UUID.randomUUID(), null, name, point, menu(config, random), expires));
            data.setDirty();
            search = null;
            return book.courier(viewer).animals.size() >= 5;
        }
    }

    private final class Search {
        final FillJob job;
        final boolean far;
        int attempts, failedLoads, x, z;
        int ticketStartTick;
        ChunkPos ticketPos;
        CompletableFuture<Either<ChunkAccess, ChunkHolder.ChunkLoadingFailure>> pending;
        Search(FillJob job, boolean far) { this.job = job; this.far = far; }

        void releaseTicket() {
            if (ticketPos != null) {
                level.getChunkSource().removeRegionTicket(DELIVERY_SITE, ticketPos, 0, job.viewer);
                ticketPos = null;
            }
            pending = null;
        }

        private void requestChunk(ChunkStatus status) {
            ChunkPos pos = ticketPos;
            var source = level.getChunkSource();
            // The off-thread entry schedules on the server thread without managedBlock in our tick.
            pending = CompletableFuture.supplyAsync(() -> source.getChunkFuture(pos.x, pos.z, status, true))
                    .thenCompose(future -> future);
        }

        Point step(ServerPlayer player) {
            if (pending == null) {
                attempts++;
                double min = far ? config.farStart : 0, max = far ? config.farEnd : config.nearRadius;
                double radius = Math.sqrt(min * min + random.nextDouble() * (max * max - min * min));
                double angle = random.nextDouble() * Math.PI * 2;
                x = (int) Math.floor(Math.max(level.getWorldBorder().getMinX() + 1,
                        Math.min(level.getWorldBorder().getMaxX() - 1, job.centerX + Math.cos(angle) * radius)));
                z = (int) Math.floor(Math.max(level.getWorldBorder().getMinZ() + 1,
                        Math.min(level.getWorldBorder().getMaxZ() - 1, job.centerZ + Math.sin(angle) * radius)));
                var source = level.getChunkSource();
                ChunkPos pos = new ChunkPos(x >> 4, z >> 4);
                ChunkAccess loaded = source.getChunkNow(pos.x, pos.z);
                if (loaded != null) return landingPoint(loaded);

                ticketPos = pos;
                ticketStartTick = ticks;
                source.addRegionTicket(DELIVERY_SITE, pos, 0, job.viewer);
                // EMPTY reads the saved chunk (including its actual generation status).
                requestChunk(ChunkStatus.EMPTY);
                return null;
            }
            if (!pending.isDone()) {
                if (ticks - ticketStartTick >= 20 * 60) return retryLoad(new IllegalStateException("Timed out waiting for delivery terrain"));
                return null;
            }
            Either<ChunkAccess, ChunkHolder.ChunkLoadingFailure> result;
            try {
                result = pending.join();
            } catch (CompletionException error) {
                return retryLoad(error);
            }
            if (result.right().isPresent()) return retryLoad(new IllegalStateException(result.right().get().toString()));
            ChunkAccess chunk = result.left().orElseThrow();
            if (!chunk.getStatus().isOrAfter(ChunkStatus.FULL)) {
                if (!job.loadingShown) {
                    PlayerNotice.actionBar(player, Component.literal(PREFIX + "正在加载订单列表......"));
                    job.loadingShown = true;
                }
                requestChunk(ChunkStatus.FULL);
                return null;
            }
            try {
                return landingPoint(chunk);
            } finally {
                releaseTicket();
            }
        }

        private Point retryLoad(RuntimeException cause) {
            ChunkPos failed = ticketPos;
            releaseTicket();
            if (++failedLoads >= 3) throw new IllegalStateException("Three delivery site requests failed; last chunk " + failed, cause);
            LOGGER.warn("Meituan delivery site unavailable at {} for {}", failed, job.viewer, cause);
            return null;
        }

        private Point landingPoint(ChunkAccess chunk) {
            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(x, level.getMaxBuildHeight() - 1, z);
            for (int y = level.getMaxBuildHeight() - 1; y >= level.getMinBuildHeight(); y--) {
                pos.setY(y);
                BlockState state = chunk.getBlockState(pos);
                if (state.isAir() && state.getFluidState().isEmpty()) continue;
                boolean allowed = attempts <= 32
                        ? state.isRedstoneConductor(level, pos)
                        : attempts > 64 || !state.getCollisionShape(level, pos).isEmpty();
                return allowed ? new Point(x, Math.min(y + 1, level.getMaxBuildHeight() - 1), z) : null;
            }
            return new Point(x, level.getMinBuildHeight(), z);
        }
    }
}
