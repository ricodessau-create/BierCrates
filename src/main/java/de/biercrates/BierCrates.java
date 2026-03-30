package de.biercrates;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;

import java.io.File;
import java.io.IOException;
import java.util.*;

public class BierCrates extends JavaPlugin implements Listener, CommandExecutor {

    private File cratesFile;
    private FileConfiguration cratesConfig;
    
    private Set<UUID> selectingBlock = new HashSet<>();
    private Map<UUID, Integer> editingStar = new HashMap<>();
    private Set<UUID> openingCrates = new HashSet<>();

    // Wahrscheinlichkeiten für die Sternen-Kategorien (Index 0 = 1 Stern)
    private double[] starChances = {50.0, 25.0, 15.0, 7.0, 3.0};
    
    private String wandName = ChatColor.LIGHT_PURPLE + "Crate Zauberstab";
    private String mainTitle = ChatColor.DARK_AQUA + "BierCrates Setup";
    private String editTitle = ChatColor.DARK_AQUA + "Editiere ";
    private String rouletteTitle = ChatColor.RED + "Roulette";

    @Override
    public void onEnable() {
        setupFiles();
        loadChances();
        getServer().getPluginManager().registerEvents(this, this);
        getCommand("crates").setExecutor(this);
        getCommand("cblock").setExecutor(this);
        getLogger().info("BierCrates v1.3 geladen! (Global Weighted Roulette)");
    }

    @Override
    public void onDisable() {
        saveCrates();
    }

    private void setupFiles() {
        cratesFile = new File(getDataFolder(), "crates.yml");
        if (!cratesFile.exists()) {
            cratesFile.getParentFile().mkdirs();
            try { cratesFile.createNewFile(); } catch (IOException e) {}
        }
        cratesConfig = YamlConfiguration.loadConfiguration(cratesFile);
    }

    private void saveCrates() {
        try { cratesConfig.save(cratesFile); } catch (IOException e) { e.printStackTrace(); }
    }
    
    private void loadChances() {
        for (int i = 0; i < 5; i++) {
            starChances[i] = cratesConfig.getDouble("chances." + (i + 1), starChances[i]);
        }
    }

    // --- COMMANDS ---
    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (cmd.getName().equalsIgnoreCase("cblock")) {
            if (!(sender instanceof Player)) return true;
            Player p = (Player) sender;
            if (!p.hasPermission("biercrates.admin")) { p.sendMessage(ChatColor.RED + "Keine Rechte."); return true; }
            
            ItemStack wand = new ItemStack(Material.BLAZE_ROD);
            ItemMeta meta = wand.getItemMeta();
            meta.setDisplayName(wandName);
            List<String> lore = new ArrayList<>();
            lore.add(ChatColor.GRAY + "Rechtsklick auf einen Block");
            meta.setLore(lore);
            wand.setItemMeta(meta);
            
            p.getInventory().addItem(wand);
            p.sendMessage(ChatColor.GREEN + "Du hast den Crate-Zauberstab erhalten.");
            return true;
        }

        if (cmd.getName().equalsIgnoreCase("crates")) {
            if (!sender.hasPermission("biercrates.admin")) {
                sender.sendMessage(ChatColor.RED + "Keine Rechte.");
                return true;
            }

            if (args.length == 3 && args[0].equalsIgnoreCase("givekey")) {
                Player target = Bukkit.getPlayer(args[1]);
                if (target == null) {
                    sender.sendMessage(ChatColor.RED + "Spieler nicht gefunden.");
                    return true;
                }
                try {
                    int amount = Integer.parseInt(args[2]);
                    addKeys(target.getUniqueId(), amount);
                    sender.sendMessage(ChatColor.GREEN + "Du hast " + target.getName() + " " + amount + " Keys gegeben.");
                    target.sendMessage(ChatColor.GOLD + "Du hast " + amount + " Crate-Keys erhalten!");
                } catch (NumberFormatException e) {
                    sender.sendMessage(ChatColor.RED + "Ungültige Anzahl.");
                }
                return true;
            }

            if (args.length == 1 && args[0].equalsIgnoreCase("setup")) {
                if (!(sender instanceof Player)) return true;
                Player p = (Player) sender;
                openMainGUI(p);
                return true;
            }

            sender.sendMessage(ChatColor.RED + "Nutze: /crates setup | /crates givekey <spieler> <anzahl>");
        }
        return true;
    }

    // --- EVENTS ---
    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        Player p = e.getPlayer();
        ItemStack item = e.getItem();

        if (item != null && item.hasItemMeta() && item.getItemMeta().getDisplayName().equals(wandName)) {
            if (e.getAction() == Action.RIGHT_CLICK_BLOCK && e.getClickedBlock() != null) {
                e.setCancelled(true);
                Location loc = e.getClickedBlock().getLocation();
                String locStr = locationToString(loc);
                
                if (cratesConfig.contains("locations." + locStr)) {
                    cratesConfig.set("locations." + locStr, null);
                    saveCrates();
                    p.sendMessage(ChatColor.RED + "Crate an dieser Stelle entfernt.");
                    e.getClickedBlock().getWorld().spawnParticle(Particle.SMOKE, loc.add(0.5, 1, 0.5), 20);
                } else {
                    cratesConfig.set("locations." + locStr, true);
                    saveCrates();
                    p.sendMessage(ChatColor.GREEN + "Crate erstellt! Rechtsklicke sie zum Öffnen.");
                    e.getClickedBlock().getWorld().spawnParticle(Particle.HEART, loc.add(0.5, 1, 0.5), 10);
                }
            }
            return;
        }

        if (e.getAction() == Action.RIGHT_CLICK_BLOCK && e.getClickedBlock() != null) {
            String locStr = locationToString(e.getClickedBlock().getLocation());
            if (cratesConfig.contains("locations." + locStr)) {
                e.setCancelled(true);
                
                if (openingCrates.contains(p.getUniqueId())) return;
                
                if (getKeys(p.getUniqueId()) <= 0) {
                    p.sendMessage(ChatColor.RED + "Du hast keine Crate-Keys! Kaufe sie im /shop.");
                    p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
                    return;
                }

                addKeys(p.getUniqueId(), -1);
                p.sendMessage(ChatColor.GREEN + "Ein Key wurde verbraucht. Viel Glück!");
                startRoulette(p);
            }
        }
    }

    // --- GUI LOGIK ---
    private void openMainGUI(Player p) {
        Inventory inv = Bukkit.createInventory(null, 27, mainTitle);
        for (int i = 1; i <= 5; i++) {
            ItemStack star = new ItemStack(Material.NETHER_STAR);
            ItemMeta meta = star.getItemMeta();
            meta.setDisplayName(ChatColor.YELLOW + "" + i + " Sterne Crates");
            List<String> lore = new ArrayList<>();
            lore.add(ChatColor.GRAY + "Chance: " + ChatColor.WHITE + (int)starChances[i-1] + "%");
            lore.add("");
            lore.add(ChatColor.AQUA + "Klicken zum Bearbeiten");
            meta.setLore(lore);
            star.setItemMeta(meta);
            inv.setItem(9 + i, star);
        }
        p.openInventory(inv);
    }

    private void openEditGUI(Player p, int star) {
        Inventory inv = Bukkit.createInventory(null, 45, editTitle + star + " Sterne");
        List<?> items = cratesConfig.getList("rewards." + star);
        if (items != null) {
            for (int i = 0; i < Math.min(items.size(), 36); i++) {
                if (items.get(i) instanceof ItemStack) inv.setItem(i, (ItemStack) items.get(i));
            }
        }
        ItemStack save = new ItemStack(Material.LIME_CONCRETE);
        ItemMeta m = save.getItemMeta(); m.setDisplayName(ChatColor.GREEN + "Speichern"); save.setItemMeta(m);
        inv.setItem(40, save);
        p.openInventory(inv);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        Player p = (Player) e.getWhoClicked();
        String title = e.getView().getTitle();

        if (title.equals(mainTitle)) {
            e.setCancelled(true);
            if (e.getRawSlot() >= 10 && e.getRawSlot() <= 14) {
                int star = e.getRawSlot() - 9;
                editingStar.put(p.getUniqueId(), star);
                openEditGUI(p, star);
            }
        }
        else if (title.startsWith(editTitle)) {
            if (e.getRawSlot() == 40) {
                e.setCancelled(true);
                int star = getStarFromTitle(title);
                saveCurrentInventory(p, star);
                p.closeInventory();
                editingStar.remove(p.getUniqueId());
                return;
            }
            if (e.getRawSlot() < 36) return; 
            e.setCancelled(true);
        }
        else if (title.equals(rouletteTitle)) {
            e.setCancelled(true);
        }
    }

    private void saveCurrentInventory(Player p, int star) {
        Inventory inv = p.getOpenInventory().getTopInventory();
        List<ItemStack> itemsToSave = new ArrayList<>();
        for (int i = 0; i < 36; i++) {
            ItemStack item = inv.getItem(i);
            if (item != null && item.getType() != Material.AIR) itemsToSave.add(item);
        }
        cratesConfig.set("rewards." + star, itemsToSave);
        saveCrates();
        p.sendMessage(ChatColor.GREEN + "Items für " + star + " Sterne gespeichert!");
    }

    // --- ROULETTE LOGIK (ALLE ITEMS, GEWICHTET) ---
    private void startRoulette(Player p) {
        openingCrates.add(p.getUniqueId());
        Inventory inv = Bukkit.createInventory(null, 27, rouletteTitle);
        
        // GUI Setup
        ItemStack glass = new ItemStack(Material.BLACK_STAINED_GLASS_PANE);
        ItemMeta meta = glass.getItemMeta(); meta.setDisplayName(" "); glass.setItemMeta(meta);
        for (int i = 0; i < 27; i++) inv.setItem(i, glass);
        
        ItemStack marker = new ItemStack(Material.RED_STAINED_GLASS_PANE);
        ItemMeta markerMeta = marker.getItemMeta();
        markerMeta.setDisplayName(ChatColor.RED + "⬇ GEWINN ⬇");
        marker.setItemMeta(markerMeta);
        inv.setItem(4, marker);
        
        p.openInventory(inv);
        
        // 1. Pool aller Items erstellen & Gewichtetes Item auswählen
        List<ItemStack> allItems = new ArrayList<>();
        List<ItemStack> weightedPool = new ArrayList<>(); // Pool für die Auswahl
        
        for (int s = 1; s <= 5; s++) {
            List<?> items = cratesConfig.getList("rewards." + s);
            if (items == null) continue;
            
            double chance = starChances[s-1]; // Chance der Kategorie
            
            for (Object o : items) {
                if (o instanceof ItemStack) {
                    ItemStack item = (ItemStack) o;
                    allItems.add(item); // Für visuelle Anzeige
                    
                    // Gewicht berechnen: Chance / Anzahl Items im Stern
                    // Wir multiplizieren mit 100 um schöne Zahlen zu haben (z.B. 50 / 5 = 10)
                    // Wir fügen das Item so oft zum Pool hinzu, wie das Gewicht es sagt (gerundet)
                    int weight = (int) Math.max(1, (chance * 100) / items.size());
                    for (int w = 0; w < weight; w++) {
                        weightedPool.add(item);
                    }
                }
            }
        }

        if (allItems.isEmpty()) allItems.add(new ItemStack(Material.BARRIER));
        if (weightedPool.isEmpty()) weightedPool.add(new ItemStack(Material.BARRIER));

        Collections.shuffle(allItems); // Visuelle Mischung
        Collections.shuffle(weightedPool); // Auswahl Mischung
        
        // Das Item, das GEWINNEN wird (basierend auf Wahrscheinlichkeit)
        ItemStack winningItem = weightedPool.get(new Random().nextInt(weightedPool.size()));
        
        // 2. Animation starten
        new BukkitRunnable() {
            int ticks = 0;
            int speed = 2; // Wie schnell gemoved wird
            int totalDuration = 60 + new Random().nextInt(40);
            boolean hasSlidInWinner = false;
            
            @Override
            public void run() {
                // Beenden
                if (ticks >= totalDuration + 10) { // Etwas länger anzeigen
                    p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.0f);
                    String name = winningItem.hasItemMeta() && winningItem.getItemMeta().hasDisplayName() ? 
                                  winningItem.getItemMeta().getDisplayName() : 
                                  winningItem.getType().name();
                    p.sendMessage(ChatColor.GOLD + "Du hast gewonnen: " + ChatColor.YELLOW + name);
                    p.getInventory().addItem(winningItem.clone());
                    openingCrates.remove(p.getUniqueId());
                    
                    // Inv schließen nach 2 sek
                    Bukkit.getScheduler().runTaskLater(BierCrates.this, () -> {
                        if (p.getOpenInventory().getTitle().equals(rouletteTitle)) p.closeInventory();
                    }, 40L);
                    
                    cancel();
                    return;
                }

                ticks++;
                
                // Verlangsamung
                if (ticks > totalDuration - 20) speed = 4;
                if (ticks > totalDuration - 10) speed = 6;
                if (ticks > totalDuration - 5) speed = 8;
                
                if (ticks % speed == 0) {
                    p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 0.5f, 1.0f);
                    
                    // Verschieben
                    ItemStack i1 = inv.getItem(11); ItemStack i2 = inv.getItem(12); 
                    ItemStack i3 = inv.getItem(13); ItemStack i4 = inv.getItem(14); 
                    ItemStack i5 = inv.getItem(15);
                    
                    inv.setItem(10, i1); inv.setItem(11, i2); inv.setItem(12, i3);
                    inv.setItem(13, i4); // Gewinn Slot
                    inv.setItem(14, i5);
                    
                    ItemStack nextItem;
                    
                    // Logik: Kurz vor Ende das Winning-Item "einschleusen"
                    // Wenn wir kurz vor dem Ende sind, wollen wir, dass das winningItem in den Slot 15 rutscht,
                    // damit es im nächsten Schritt in 14 und dann in 13 (Gewinn) landet.
                    // Slot 15 -> 14 -> 13.
                    // Wir müssen es setzen, wenn ticks == totalDuration - 2 Schritte.
                    
                    if (ticks == totalDuration - (speed * 2)) {
                        nextItem = winningItem; 
                    } else if (ticks > totalDuration) {
                        nextItem = winningItem; // Stay on winner
                    } else {
                        // Zufälliges Item für die Show
                        nextItem = allItems.get(new Random().nextInt(allItems.size()));
                    }
                    
                    inv.setItem(15, nextItem);
                }
            }
        }.runTaskTimer(this, 0, 1);
    }

    // --- KEY SPEICHERUNG ---
    private int getKeys(UUID uuid) {
        return cratesConfig.getInt("keys." + uuid.toString(), 0);
    }

    private void addKeys(UUID uuid, int amount) {
        int current = getKeys(uuid);
        cratesConfig.set("keys." + uuid.toString(), current + amount);
        saveCrates();
    }

    private String locationToString(Location loc) {
        return loc.getWorld().getName() + ";" + loc.getBlockX() + ";" + loc.getBlockY() + ";" + loc.getBlockZ();
    }
    
    private int getStarFromTitle(String title) {
        try { return Integer.parseInt(title.split(" ")[1]); } catch (Exception e) { return -1; }
    }
}
