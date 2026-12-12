package me.dim4ik.bloodac.suspectMenu;

import me.dim4ik.bloodac.checks.PredictionStore;
import me.dim4ik.bloodac.utils.ColorUtil;
import me.dim4ik.bloodac.utils.SuspectRules;
import me.dim4ik.bloodac.utils.lang.Lang;
import me.dim4ik.bloodac.utils.math.MathUtil;
import me.dim4ik.bloodac.utils.packet.listeners.HitMissTracker;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class SuspectMenu {
    public static String titleMain() {
        return Lang.get("menu.title_main");
    }

    public static String titleDetail() {
        return Lang.get("menu.title_detail");
    }

    public static String titlePredicts() {
        return Lang.get("menu.title_predicts");
    }

    private static final int PAGE_SIZE = 45;
    public static final int SLOT_PREV = 48;
    private static final int SLOT_INFO = 49;
    public static final int SLOT_NEXT = 50;

    public static final int PREDICTS_PAGE_SIZE = 45;
    public static final int PREDICTS_SLOT_PREV = 48;
    public static final int PREDICTS_SLOT_BACK = 49;
    public static final int PREDICTS_SLOT_NEXT = 50;

    public static final int DETAIL_PREDICTS_SLOT = 13;
    public static final int DETAIL_BACK_SLOT = 17;

    public static final Map<UUID, Map<Integer, UUID>> slotUuidMap = new ConcurrentHashMap<>();

    public static final Map<UUID, Integer> openMainViewers = new ConcurrentHashMap<>();
    public static final Map<UUID, UUID> openDetailViewers = new ConcurrentHashMap<>();

    public static final Map<UUID, PredictsViewState> openPredictsViewers = new ConcurrentHashMap<>();

    public static class PredictsViewState {
        public final UUID target;
        public int page;

        public PredictsViewState(UUID target, int page) {
            this.target = target;
            this.page = page;
        }
    }

    public static void openMain(Player viewer, int page) {
        List<UUID> suspects = getSuspects();
        int totalPages = totalPages(suspects.size(), PAGE_SIZE);
        page = clampPage(page, totalPages);

        openMainViewers.put(viewer.getUniqueId(), page);
        openDetailViewers.remove(viewer.getUniqueId());
        openPredictsViewers.remove(viewer.getUniqueId());

        Inventory inv = Bukkit.createInventory(null, 54, titleMain());
        populateSuspectPage(inv, viewer, suspects, page, totalPages);

        viewer.openInventory(inv);
    }

    public static void openMain(Player viewer) {
        openMain(viewer, 0);
    }

    public static void refreshMain(Player viewer, int page) {
        if (!viewer.getOpenInventory().getTitle().equals(titleMain())) return;

        Inventory inv = viewer.getOpenInventory().getTopInventory();
        List<UUID> suspects = getSuspects();
        int totalPages = totalPages(suspects.size(), PAGE_SIZE);
        page = clampPage(page, totalPages);

        clearSlots(inv);
        populateSuspectPage(inv, viewer, suspects, page, totalPages);
    }

    private static void populateSuspectPage(Inventory inv, Player viewer, List<UUID> suspects, int page, int totalPages) {
        openMainViewers.put(viewer.getUniqueId(), page);

        Map<Integer, UUID> slotMap = new HashMap<>();
        int from = page * PAGE_SIZE;
        int to = Math.min(from + PAGE_SIZE, suspects.size());
        for (int i = from; i < to; i++) {
            int slot = i - from;
            inv.setItem(slot, buildSuspectHead(suspects.get(i)));
            slotMap.put(slot, suspects.get(i));
        }
        slotUuidMap.put(viewer.getUniqueId(), slotMap);

        fillGlass(inv, 45);
        buildPageNav(inv, SLOT_PREV, SLOT_NEXT, page, totalPages);
        inv.setItem(SLOT_INFO, buildPageInfo(suspects.size(), page + 1, totalPages));
    }

    private static List<UUID> getSuspects() {
        List<UUID> suspects = new ArrayList<>();
        for (UUID uuid : PredictionStore.players()) {
            OfflinePlayer op = Bukkit.getOfflinePlayer(uuid);
            String name = op.getName() != null ? op.getName() : "";
            if (!isOnline(uuid, name)) continue;
            if (SuspectRules.isSuspect(uuid)) {
                suspects.add(uuid);
            }
        }
        suspects.sort(Comparator.comparingDouble(SuspectMenu::averageScore).reversed());
        return suspects;
    }

    public static void openDetail(Player viewer, UUID target) {
        openDetailViewers.put(viewer.getUniqueId(), target);
        openPredictsViewers.remove(viewer.getUniqueId());

        Inventory inv = Bukkit.createInventory(null, 18, titleDetail() + nameOf(target));
        populateDetail(inv, viewer, target);

        viewer.openInventory(inv);
    }

    public static void refreshDetail(Player viewer, UUID target) {
        if (!viewer.getOpenInventory().getTitle().startsWith(titleDetail())) return;

        Inventory inv = viewer.getOpenInventory().getTopInventory();
        populateDetail(inv, viewer, target);
    }

    private static void populateDetail(Inventory inv, Player viewer, UUID target) {
        inv.setItem(4, buildSuspectHead(target));

        inv.setItem(DETAIL_PREDICTS_SLOT, buildModelButton(target));

        inv.setItem(DETAIL_BACK_SLOT, buildBack(Lang.get("menu.back_to_list")));
    }

    private static ItemStack buildModelButton(UUID uuid) {
        float last10 = PredictionStore.averageLast(uuid, 10);
        float allTime = PredictionStore.average(uuid);

        List<String> lore = new ArrayList<>();
        lore.add("");
        lore.add(Lang.get("menu.last10", "value", formatScore(last10)));
        lore.add(Lang.get("menu.last1000", "value", formatScore(allTime)));
        lore.add("");
        lore.add(Lang.get("menu.open_predicts"));

        return buildItem(Material.PAPER, ChatColor.RED, Lang.get("menu.predictions"), lore);
    }

    public static void openPredicts(Player viewer, UUID target, int page) {
        List<Float> values = getPredictValues(target);
        Collections.reverse(values);
        int totalPages = totalPages(values.size(), PREDICTS_PAGE_SIZE);
        page = clampPage(page, totalPages);

        openPredictsViewers.put(viewer.getUniqueId(), new PredictsViewState(target, page));

        Inventory inv = Bukkit.createInventory(null, 54, titlePredicts() + nameOf(target));
        populatePredictsPage(inv, values, page, totalPages);

        viewer.openInventory(inv);
    }

    public static void refreshPredicts(Player viewer, PredictsViewState state) {
        if (!viewer.getOpenInventory().getTitle().startsWith(titlePredicts())) return;

        Inventory inv = viewer.getOpenInventory().getTopInventory();

        List<Float> values = getPredictValues(state.target);
        Collections.reverse(values);
        int totalPages = totalPages(values.size(), PREDICTS_PAGE_SIZE);
        state.page = clampPage(state.page, totalPages);

        populatePredictsPage(inv, values, state.page, totalPages);
    }

    private static void populatePredictsPage(Inventory inv, List<Float> values, int page, int totalPages) {
        fillGlass(inv, 45);

        int from = page * PREDICTS_PAGE_SIZE;
        int to = Math.min(from + PREDICTS_PAGE_SIZE, values.size());
        for (int i = from; i < to; i++) {
            inv.setItem(i - from, buildPredPane(values.get(i)));
        }

        buildPageNav(inv, PREDICTS_SLOT_PREV, PREDICTS_SLOT_NEXT, page, totalPages);
        inv.setItem(PREDICTS_SLOT_BACK, buildBack(Lang.get("menu.back_to_player")));
    }

    private static List<Float> getPredictValues(UUID target) {
        return PredictionStore.recentList(target);
    }

    public static void refresh(UUID uuid) {
        refreshDetailViewersOf(uuid);
        refreshMainViewers();
        refreshPredictsViewersOf(uuid);
    }

    public static void refreshPredictions(UUID uuid) {
        refreshMainViewers();
        refreshDetailViewersOf(uuid);
        refreshPredictsViewersOf(uuid);
    }

    public static void refreshHitMiss(UUID uuid) {
        refreshMainViewers();
        refreshDetailViewersOf(uuid);
    }

    private static void refreshDetailViewersOf(UUID target) {
        for (Map.Entry<UUID, UUID> entry : openDetailViewers.entrySet()) {
            if (entry.getValue().equals(target)) {
                Player viewer = Bukkit.getPlayer(entry.getKey());
                if (viewer != null) refreshDetail(viewer, target);
            }
        }
    }

    private static void refreshMainViewers() {
        for (Map.Entry<UUID, Integer> entry : openMainViewers.entrySet()) {
            Player viewer = Bukkit.getPlayer(entry.getKey());
            if (viewer != null) refreshMain(viewer, entry.getValue());
        }
    }

    private static void refreshPredictsViewersOf(UUID target) {
        for (Map.Entry<UUID, PredictsViewState> entry : openPredictsViewers.entrySet()) {
            PredictsViewState state = entry.getValue();
            if (!state.target.equals(target)) continue;

            Player viewer = Bukkit.getPlayer(entry.getKey());
            if (viewer != null) refreshPredicts(viewer, state);
        }
    }

    private static ItemStack buildSuspectHead(UUID uuid) {
        String name = nameOf(uuid);

        ItemStack skull = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta meta = (SkullMeta) skull.getItemMeta();
        if (meta == null) return skull;

        String color = ColorUtil.colorForPrediction(PredictionStore.averageLast(uuid, 10));

        meta.setDisplayName(color + name);
        List<String> lore = new ArrayList<>();
        lore.add("");

        lore.add(Lang.get("menu.value",
                "value", formatScore(PredictionStore.averageLast(uuid, 10))));

        lore.add("");

        float missAll = HitMissTracker.getHitRateAll(uuid);
        int hits = HitMissTracker.totalHits.getOrDefault(uuid, 0);
        int misses = HitMissTracker.totalMisses.getOrDefault(uuid, 0);
        lore.add(Lang.get("menu.hit_rate", "color", ColorUtil.missColor(missAll), "rate", MathUtil.num(MathUtil.globalRound(missAll)), "hits", hits, "misses", misses));

        if (PredictionStore.has(uuid)) {
            lore.add("");
            lore.add(Lang.get("menu.recent_checks"));
            lore.add(formatLastChecks(PredictionStore.last(uuid, 10)));
        }

        lore.add("");
        lore.add(Lang.get("menu.click_right"));
        lore.add(Lang.get("menu.click_left"));

        meta.setLore(lore);
        skull.setItemMeta(meta);
        return skull;
    }

    private static String formatLastChecks(List<Float> values) {
        List<Float> last = new ArrayList<>(values);
        Collections.reverse(last);

        StringBuilder line = new StringBuilder();
        for (int i = 0; i < last.size(); i++) {
            float val = last.get(i);
            line.append(ColorUtil.riskColor(val)).append(MathUtil.num(MathUtil.globalRound(val))).append("%");
            if (i != last.size() - 1) {
                line.append(" ");
            }
        }
        return line.toString();
    }

    private static ItemStack buildPredPane(float val) {
        ChatColor col;
        if (val > 90f) col = ChatColor.RED;
        else if (val > 75f) col = ChatColor.GOLD;
        else if (val > 25f) col = ChatColor.YELLOW;
        else if (val > 10f) col = ChatColor.DARK_GREEN;
        else col = ChatColor.GREEN;

        return buildItem(glassPaneMaterial(col), col, MathUtil.num(MathUtil.globalRound(val)) + "%", null);
    }

    private static ItemStack buildPageBtn(String label, String subtitle) {
        return buildItem(Material.ARROW, ChatColor.GREEN, label, Collections.singletonList(ChatColor.GRAY + subtitle));
    }

    private static ItemStack buildPageInfo(int total, int current, int totalPages) {
        return buildItem(Material.BOOK, ChatColor.WHITE, Lang.get("menu.page_info", "page", current, "total", totalPages), Collections.singletonList(Lang.get("menu.total_suspects", "total", total)));
    }

    private static ItemStack buildBack(String subtitle) {
        return buildItem(Material.ARROW, ChatColor.RED, Lang.get("menu.back"), Collections.singletonList(ChatColor.GRAY + subtitle));
    }

    private static ItemStack buildGlass() {
        return buildItem(glassPaneMaterial(ChatColor.GRAY), ChatColor.RESET, "", null);
    }

    private static ItemStack buildItem(Material mat, ChatColor color, String name, List<String> lore) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(color + name);
            if (lore != null) meta.setLore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    private static void fillGlass(Inventory inv, int from) {
        ItemStack glass = buildGlass();
        for (int i = from; i < inv.getSize(); i++) {
            inv.setItem(i, glass);
        }
    }

    private static void clearSlots(Inventory inv) {
        for (int i = 0; i < inv.getSize(); i++) {
            inv.setItem(i, null);
        }
    }

    private static void buildPageNav(Inventory inv, int prevSlot, int nextSlot, int page, int totalPages) {
        if (page > 0) {
            inv.setItem(prevSlot, buildPageBtn(Lang.get("menu.prev"), Lang.get("menu.page_sub", "page", page, "total", totalPages)));
        }
        if (page < totalPages - 1) {
            inv.setItem(nextSlot, buildPageBtn(Lang.get("menu.next"), Lang.get("menu.page_sub", "page", page + 2, "total", totalPages)));
        }
    }

    private static int totalPages(int itemCount, int pageSize) {
        return Math.max(1, (int) Math.ceil(itemCount / (double) pageSize));
    }

    private static int clampPage(int page, int totalPages) {
        if (page < 0) return 0;
        if (page >= totalPages) return totalPages - 1;
        return page;
    }

    private static Material glassPaneMaterial(ChatColor color) {
        if (color == ChatColor.YELLOW) return Material.YELLOW_STAINED_GLASS_PANE;
        if (color == ChatColor.RED) return Material.RED_STAINED_GLASS_PANE;
        if (color == ChatColor.GOLD) return Material.ORANGE_STAINED_GLASS_PANE;
        if (color == ChatColor.DARK_GREEN) return Material.GREEN_STAINED_GLASS_PANE;
        if (color == ChatColor.GREEN) return Material.LIME_STAINED_GLASS_PANE;
        if (color == ChatColor.GRAY) return Material.GRAY_STAINED_GLASS_PANE;
        return null;
    }

    private static boolean isOnline(UUID uuid, String nameHint) {
        if (Bukkit.getPlayer(uuid) != null) return true;

        String name = nameHint;
        if (name == null || name.isEmpty()) {
            name = Bukkit.getOfflinePlayer(uuid).getName();
        }
        if (name == null || name.isEmpty()) return false;

        return Bukkit.getPlayerExact(name) != null;
    }

    private static String nameOf(UUID uuid) {
        String name = Bukkit.getOfflinePlayer(uuid).getName();
        return name != null ? name : Lang.get("menu.unknown_player");
    }

    private static float averageScore(UUID uuid) {
        return MathUtil.clamp(PredictionStore.averageLast(uuid, 7), 0, 100);
    }

    private static String formatScore(float val) {
        return ColorUtil.riskColor(val) + MathUtil.num(MathUtil.globalRound(val)) + "%";
    }
}
