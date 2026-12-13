package me.lobby;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class LobbyPlugin extends JavaPlugin implements Listener {

    private NamespacedKey starKey;

    private static final class Menu implements InventoryHolder {
        private Inventory inventory;
        private final Map<Integer, String> slots = new HashMap<>();

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    @Override
    public void onEnable() {
        saveDefaultConfig();
        starKey = new NamespacedKey(this, "server_star");
        getServer().getPluginManager().registerEvents(this, this);

        String world = lobbyWorld();
        if (Bukkit.getWorld(world) == null && new File(Bukkit.getWorldContainer(), world).isDirectory()) {
            Bukkit.createWorld(new WorldCreator(world));
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equalsIgnoreCase("lobbyreload")) {
            reloadConfig();
            sender.sendMessage(text("&aتم تحديث الكونفج"));
            return true;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage(text("&cالأمر من داخل اللعبة فقط"));
            return true;
        }
        Location loc = player.getLocation();
        getConfig().set("lobby-world", loc.getWorld().getName());
        getConfig().set("spawn.x", loc.getX());
        getConfig().set("spawn.y", loc.getY());
        getConfig().set("spawn.z", loc.getZ());
        getConfig().set("spawn.yaw", loc.getYaw());
        getConfig().set("spawn.pitch", loc.getPitch());
        saveConfig();
        player.sendMessage(text("&aتم تحديد اللوبي"));
        update(player);
        return true;
    }

    private String lobbyWorld() {
        return getConfig().getString("lobby-world", "lobby");
    }

    private Location lobbySpawn() {
        World world = Bukkit.getWorld(lobbyWorld());
        if (world == null || !getConfig().contains("spawn.x")) return null;
        return new Location(world,
                getConfig().getDouble("spawn.x"),
                getConfig().getDouble("spawn.y"),
                getConfig().getDouble("spawn.z"),
                (float) getConfig().getDouble("spawn.yaw"),
                (float) getConfig().getDouble("spawn.pitch"));
    }

    private Component text(String s) {
        return LegacyComponentSerializer.legacyAmpersand().deserialize(s)
                .decoration(TextDecoration.ITALIC, false);
    }

    private ItemStack item(Material material, String name, List<String> lore) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(text(name));
        List<Component> lines = new ArrayList<>();
        for (String line : lore) lines.add(text(line));
        meta.lore(lines);
        stack.setItemMeta(meta);
        return stack;
    }

    private boolean isStar(ItemStack stack) {
        return stack != null && stack.hasItemMeta()
                && stack.getItemMeta().getPersistentDataContainer().has(starKey, PersistentDataType.BYTE);
    }

    /** يعطي النجمة في عالم اللوبي ويشيلها خارجه */
    private void update(Player player) {
        PlayerInventory inv = player.getInventory();
        boolean inLobby = player.getWorld().getName().equals(lobbyWorld());
        ItemStack first = inv.getItem(0);

        for (int i = 0; i < inv.getSize(); i++) {
            if (isStar(inv.getItem(i))) inv.setItem(i, null);
        }
        if (!inLobby) return;

        // لا نحذف غرض اللاعب اللي في الخانة الأولى، ننقله
        if (first != null && !first.getType().isAir() && !isStar(first)) {
            int empty = inv.firstEmpty();
            if (empty == -1) {
                player.sendMessage(text("&cفضّي خانة في الانفنتوري عشان تاخذ النجمة"));
                return;
            }
            inv.setItem(empty, first);
        }

        ItemStack star = item(Material.NETHER_STAR, "&e&lالسيرفرات", List.of("&7اضغط لفتح القائمة"));
        ItemMeta meta = star.getItemMeta();
        meta.getPersistentDataContainer().set(starKey, PersistentDataType.BYTE, (byte) 1);
        star.setItemMeta(meta);
        inv.setItem(0, star);
    }

    private void openMenu(Player player) {
        int rows = Math.max(1, Math.min(6, getConfig().getInt("menu.rows", 3)));
        Menu menu = new Menu();
        menu.inventory = Bukkit.createInventory(menu, rows * 9,
                text(getConfig().getString("menu.title", "Servers")));

        ConfigurationSection servers = getConfig().getConfigurationSection("servers");
        if (servers != null) {
            for (String id : servers.getKeys(false)) {
                int slot = servers.getInt(id + ".slot");
                if (slot < 0 || slot >= rows * 9) continue;
                Material material = Material.matchMaterial(servers.getString(id + ".material", "COMPASS"));
                if (material == null || material.isAir() || !material.isItem()) material = Material.COMPASS;
                menu.inventory.setItem(slot, item(material,
                        servers.getString(id + ".name", id),
                        servers.getStringList(id + ".lore")));
                menu.slots.put(slot, id);
            }
        }
        player.openInventory(menu.inventory);
    }

    private void connect(Player player, String id) {
        String host = getConfig().getString("servers." + id + ".host", "");
        int port = getConfig().getInt("servers." + id + ".port", 25565);
        if (host.isBlank()) {
            player.sendMessage(text("&cهذا السيرفر ما انحط له آي بي"));
            return;
        }
        player.transfer(host, port);
    }

    private void later(Runnable task) {
        Bukkit.getScheduler().runTask(this, task);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player player = e.getPlayer();
        later(() -> {
            Location spawn = lobbySpawn();
            if (spawn != null) player.teleport(spawn);
            update(player);
        });
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent e) {
        later(() -> update(e.getPlayer()));
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent e) {
        later(() -> update(e.getPlayer()));
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || e.getAction() == Action.PHYSICAL) return;
        if (!isStar(e.getItem())) return;
        e.setCancelled(true);
        openMenu(e.getPlayer());
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player player)) return;

        if (e.getView().getTopInventory().getHolder() instanceof Menu menu) {
            e.setCancelled(true);
            if (e.getClickedInventory() != e.getView().getTopInventory()) return;
            String id = menu.slots.get(e.getSlot());
            if (id != null) {
                later(() -> {
                    player.closeInventory();
                    connect(player, id);
                });
            }
            return;
        }

        int hotbar = e.getHotbarButton();
        if (isStar(e.getCurrentItem()) || isStar(e.getCursor())
                || (hotbar >= 0 && isStar(player.getInventory().getItem(hotbar)))
                || (e.getClick() == ClickType.SWAP_OFFHAND && isStar(player.getInventory().getItemInOffHand()))) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Menu || isStar(e.getOldCursor())) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent e) {
        if (isStar(e.getItemDrop().getItemStack())) e.setCancelled(true);
    }

    @EventHandler
    public void onSwap(PlayerSwapHandItemsEvent e) {
        if (isStar(e.getMainHandItem()) || isStar(e.getOffHandItem())) e.setCancelled(true);
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        e.getDrops().removeIf(this::isStar);
    }
}
