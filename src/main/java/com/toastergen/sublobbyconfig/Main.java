package com.toastergen.sublobbyconfig;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.weather.WeatherChangeEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.ArrayList;
import java.util.List;

public class Main extends JavaPlugin implements Listener {
    private String lobbyWorldName;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        getServer().getPluginManager().registerEvents(this, this);

        setupWorld();
        startVoidCheckTask();

        getLogger().info("SubLobbyConfig is enabled!");
    }

    private void setupWorld() {
        lobbyWorldName = getConfig().getString("lobby-settings.world");
        World world = Bukkit.getWorld(lobbyWorldName);

        if (world != null) {
            long time = getConfig().getLong("lobby-settings.world-settings.time");
            world.setTime(time);

            String weather = getConfig().getString("lobby-settings.world-settings.weather");
            if ("CLEAR".equalsIgnoreCase(weather)) {
                world.setStorm(false);
                world.setThundering(false);
            }

            world.setGameRuleValue("doDaylightCycle", "false");
            world.setGameRuleValue("doWeatherCycle", "false");
        } else {
            getLogger().warning("World '" + lobbyWorldName + "' not found! Please check config.yml");
        }
    }

    private void startVoidCheckTask() {
        int teleportY = getConfig().getInt("lobby-settings.teleport-y");

        new BukkitRunnable() {
            @Override
            public void run() {
                World world = Bukkit.getWorld(lobbyWorldName);
                if (world == null) return;

                for (Player player : world.getPlayers()) {
                    if (player.getLocation().getY() < teleportY) {
                        teleportToSpawn(player);
                    }
                }
            }
        }.runTaskTimer(this, 0L, 20L);
    }

    private Location getSpawnLocation() {
        ConfigurationSection section = getConfig().getConfigurationSection("lobby-settings.spawn-location");
        World world = Bukkit.getWorld(getConfig().getString("lobby-settings.world"));
        double x = section.getDouble("x");
        double y = section.getDouble("y");
        double z = section.getDouble("z");
        float yaw = (float) section.getDouble("yaw");
        float pitch = (float) section.getDouble("pitch");
        return new Location(world, x, y, z, yaw, pitch);
    }

    private void teleportToSpawn(Player player) {
        player.teleport(getSpawnLocation());
    }

    private void giveLobbyItems(Player player) {
        player.getInventory().clear();
        ConfigurationSection itemsSection = getConfig().getConfigurationSection("items");
        if (itemsSection == null) return;

        for (String key : itemsSection.getKeys(false)) {
            ConfigurationSection itemData = itemsSection.getConfigurationSection(key);

            try {
                Material material = Material.valueOf(itemData.getString("material"));
                int slot = itemData.getInt("slot");
                String name = ChatColor.translateAlternateColorCodes('&', itemData.getString("name"));

                ItemStack stack = new ItemStack(material);
                ItemMeta meta = stack.getItemMeta();
                meta.setDisplayName(name);

                stack.setItemMeta(meta);

                player.getInventory().setItem(slot, stack);
            } catch (Exception e) {
                getLogger().warning("Error loading item: " + key);
            }
        }
        player.updateInventory();
    }

    // --- Events ---

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        event.setJoinMessage(null);
        Player player = event.getPlayer();
        player.setGameMode(GameMode.ADVENTURE);
        player.setHealth(20);
        player.setFoodLevel(20);

        teleportToSpawn(player);
        giveLobbyItems(player);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        event.setQuitMessage(null);
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent event) {
        if (!getConfig().getBoolean("lobby-settings.item-drop")) {
            if (event.getPlayer().getWorld().getName().equals(lobbyWorldName)) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        Player player = (Player) event.getWhoClicked();
        if (!player.getWorld().getName().equals(lobbyWorldName)) return;

        // Prevent moving items in player inventory
        if (!getConfig().getBoolean("lobby-settings.item-move")) {
            // Allow interaction with the custom GUI, but not moving lobby items
            if (event.getClickedInventory() == player.getInventory()) {
                if (!player.getGameMode().equals(GameMode.CREATIVE)) {
                    event.setCancelled(true);
                }
            }
        }

        String title = event.getView().getTitle();
        ConfigurationSection guis = getConfig().getConfigurationSection("guis");

        if (guis != null) {
            for (String guiKey : guis.getKeys(false)) {
                String configTitle = ChatColor.translateAlternateColorCodes('&', guis.getString(guiKey + ".gui-title"));
                if (title.equals(configTitle)) {
                    event.setCancelled(true); // Don't allow taking items from GUI

                    if (event.getCurrentItem() == null || event.getCurrentItem().getType() == Material.AIR) return;

                    // Check which item was clicked
                    ConfigurationSection guiItems = guis.getConfigurationSection(guiKey);
                    for (String itemKey : guiItems.getKeys(false)) {
                        if (itemKey.equals("gui-title") || itemKey.equals("gui-rows")) continue;

                        // Simple check: compare slots
                        int slot = guiItems.getInt(itemKey + ".item-slot");
                        if (event.getSlot() == slot) {
                            // Teleport Logic
                            ConfigurationSection locSec = guiItems.getConfigurationSection(itemKey + ".location");
                            if (locSec != null) {
                                double x = locSec.getDouble("x");
                                double y = locSec.getDouble("y");
                                double z = locSec.getDouble("z");
                                float yaw = (float) locSec.getDouble("yaw");
                                float pitch = (float) locSec.getDouble("pitch");
                                Location loc = new Location(player.getWorld(), x, y, z, yaw, pitch);
                                player.teleport(loc);
                                player.sendMessage(ChatColor.GREEN + "Teleported to " + itemKey);
                            }
                        }
                    }
                }
            }
        }
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() == Action.RIGHT_CLICK_AIR || event.getAction() == Action.RIGHT_CLICK_BLOCK) {
            Player player = event.getPlayer();
            if (!player.getWorld().getName().equals(lobbyWorldName)) return;

            ItemStack item = event.getItem();
            if (item == null || item.getType() == Material.AIR) return;

            ConfigurationSection itemsSection = getConfig().getConfigurationSection("items");
            if (itemsSection == null) return;

            // Find matching item from config
            for (String key : itemsSection.getKeys(false)) {
                ConfigurationSection itemData = itemsSection.getConfigurationSection(key);
                int slot = itemData.getInt("slot");
                Material mat = Material.valueOf(itemData.getString("material"));

                // Validate item match (Checking slot and material)
                if (player.getInventory().getHeldItemSlot() == slot && item.getType() == mat) {
                    event.setCancelled(true); // Prevent placing block/using item

                    String type = itemData.getString("type");

                    switch (type) {
                        case "CMD":
                            String cmd = itemData.getString("execute");
                            player.performCommand(cmd);
                            break;

                        case "TELEPORT":
                            ConfigurationSection locSec = itemData.getConfigurationSection("teleport-loc");
                            double x = locSec.getDouble("x");
                            double y = locSec.getDouble("y");
                            double z = locSec.getDouble("z");
                            float yaw = (float) locSec.getDouble("yaw");
                            float pitch = (float) locSec.getDouble("pitch");
                            Location loc = new Location(player.getWorld(), x, y, z, yaw, pitch);
                            player.teleport(loc);
                            break;

                        case "GUI":
                            String guiName = itemData.getString("gui-name");
                            openGui(player, guiName);
                            break;
                    }
                    return;
                }
            }
        }
    }

    private void openGui(Player player, String guiKey) {
        ConfigurationSection guiConfig = getConfig().getConfigurationSection("guis." + guiKey);
        if (guiConfig == null) return;

        String title = ChatColor.translateAlternateColorCodes('&', guiConfig.getString("gui-title"));
        int rows = guiConfig.getInt("gui-rows");
        Inventory inv = Bukkit.createInventory(null, rows * 9, title);

        for (String itemKey : guiConfig.getKeys(false)) {
            if (itemKey.equals("gui-title") || itemKey.equals("gui-rows")) continue;

            ConfigurationSection itemSec = guiConfig.getConfigurationSection(itemKey);
            Material mat = Material.valueOf(itemSec.getString("item-material"));
            int slot = itemSec.getInt("item-slot");
            String name = ChatColor.translateAlternateColorCodes('&', itemSec.getString("item-name"));
            List<String> lore = new ArrayList<>();
            for (String l : itemSec.getStringList("item-lore")) {
                lore.add(ChatColor.translateAlternateColorCodes('&', l));
            }

            ItemStack stack = new ItemStack(mat);
            ItemMeta meta = stack.getItemMeta();
            meta.setDisplayName(name);
            meta.setLore(lore);
            stack.setItemMeta(meta);

            inv.setItem(slot, stack);
        }

        player.openInventory(inv);
    }

    @EventHandler
    public void onDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player) {
            Player player = (Player) event.getEntity();
            if (player.getWorld().getName().equals(lobbyWorldName)) {
                boolean canDamage = getConfig().getBoolean("lobby-settings.can-damage");

                if (!canDamage) {
                    if (event.getCause() == EntityDamageEvent.DamageCause.VOID) {
                        event.setCancelled(true);
                        teleportToSpawn(player);
                    } else {
                        event.setCancelled(true);
                    }
                }
            }
        }
    }

    @EventHandler
    public void onPvp(EntityDamageByEntityEvent event) {
        if (event.getEntity().getWorld().getName().equals(lobbyWorldName)) {
            if (!getConfig().getBoolean("lobby-settings.can-damage")) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler
    public void onBreak(BlockBreakEvent event) {
        if (event.getPlayer().getWorld().getName().equals(lobbyWorldName)) {
            if (!getConfig().getBoolean("lobby-settings.break-block")) {
                List<String> exempt = getConfig().getStringList("lobby-settings.break-block-exempt");
                if (!exempt.contains(event.getPlayer().getName())) {
                    event.setCancelled(true);
                }
            }
        }
    }

    @EventHandler
    public void onWeather(WeatherChangeEvent event) {
        if (event.getWorld().getName().equals(lobbyWorldName)) {
            if (event.toWeatherState()) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler
    public void onHunger(FoodLevelChangeEvent event) {
        if (event.getEntity().getWorld().getName().equals(lobbyWorldName)) {
            event.setCancelled(true);
            ((Player)event.getEntity()).setFoodLevel(20);
        }
    }
}