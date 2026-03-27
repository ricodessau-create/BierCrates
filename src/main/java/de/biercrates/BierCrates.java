package de.biercrates;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.Particle;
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
import org.bukkit.event.inventory.InventoryCloseEvent;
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
    
    // Speichert, welche Spieler gerade im Setup-Modus sind (Zauberstab)
    private Set<UUID> selectingBlock = new HashSet<>();
    
    // Speichert, welche Spieler gerade ein Edit-Inventar offen haben
    private Map<UUID, Integer> editingStar = new HashMap<>();
    
    // Speichert aktive Roulette-Animationen
    private Set<UUID> openingCrates = new HashSet<>();

    // Wahrscheinlichkeiten (Standard)
    private double[] chances = {50.0, 25.0, 15.0, 7.0, 3.0};
    
    // Item Namen
    private String wandName = ChatColor.LIGHT_PURPLE + "Crate Zauberstab";
    private String keyName = ChatColor.GOLD + "Crate Schlüssel";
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
        getLogger().info("BierCrates geladen!");
    }

    @Override
    public void onDisable() {
        saveCrates();
    }

    // --- Dateien & Config ---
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
        // Lädt Chancen aus Config oder nimmt Standardwerte
        for (int i = 0; i < 5; i++) {
            chances[i] = cratesConfig.getDouble("chances." + (i + 1), chances[i]);
        }
    }

    // --- Commands ---
    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player)) return true;
        Player p = (Player) sender;

        // /cblock - Zauberstab erhalten
        if (cmd.getName().equalsIgnoreCase("cblock")) {
            if (!p.hasPermission("biercrates.admin")) { p.sendMessage(ChatColor.RED + "Keine Rechte."); return true; }
            
            ItemStack wand = new ItemStack(Material.BLAZE_ROD);
            ItemMeta meta = wand.getItemMeta();
            meta.setDisplayName(wandName);
            List<String> lore = new ArrayList<>();
            lore.add(ChatColor.GRAY + "Rechtsklick auf einen Block");
            lore.add(ChatColor.GRAY + "um ihn zur Crate zu machen.");
            meta.setLore(lore);
            wand.setItemMeta(meta);
            
            p.getInventory().addItem(wand);
            p.sendMessage(ChatColor.GREEN + "Du hast den Crate-Zauberstab erhalten.");
            return true;
        }

        // /crates setup | key
        if (cmd.getName().equalsIgnoreCase("crates")) {
            if (!p.hasPermission("biercrates.admin")) { p.sendMessage(ChatColor.RED + "Keine Rechte."); return true; }

            if (args.length == 1 && args[0].equalsIgnoreCase("key")) {
                ItemStack key = new ItemStack(Material.TRIPWIRE_HOOK);
                ItemMeta meta = key.getItemMeta();
                meta.setDisplayName(keyName);
                key.setItemMeta(meta);
                p.getInventory().addItem(key);
                p.sendMessage(ChatColor.GREEN + "Crate Schlüssel erhalten.");
                return true;
            }

            if (args.length == 1 && args[0].equalsIgnoreCase("setup")) {
                openMainGUI(p);
                return true;
            }

            p.sendMessage(ChatColor.RED + "Nutze: /crates setup ODER /crates key");
        }
        return true;
    }

    // --- Event: Block anklicken (Zauberstab) ---
    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        Player p = e.getPlayer();
        ItemStack item = e.getItem();

        // Zauberstab Logik
        if (item != null && item.hasItemMeta() && item.getItemMeta().getDisplayName().equals(wandName)) {
            if (e.getAction() == Action.RIGHT_CLICK_BLOCK && e.getClickedBlock() != null) {
                e.setCancelled(true);
                Location loc = e.getClickedBlock().getLocation();
                String locStr = locationToString(loc);
                
                // Prüfen ob bereits eine Crate ist -> Löschen
                if (cratesConfig.contains("locations." + locStr)) {
                    cratesConfig.set("locations." + locStr, null);
                    saveCrates();
                    p.sendMessage(ChatColor.RED + "Crate an dieser Stelle entfernt.");
                    e.getClickedBlock().getWorld().spawnParticle(Particle.SMOKE, loc.add(0.5, 1, 0.5), 20);
                } else {
                    // Neue Crate erstellen
                    cratesConfig.set("locations." + locStr, true);
                    saveCrates();
                    p.sendMessage(ChatColor.GREEN + "Crate erstellt! Rechtsklicke sie mit einem Schlüssel.");
                    e.getClickedBlock().getWorld().spawnParticle(Particle.HEART, loc.add(0.5, 1, 0.5), 10);
                }
            }
            return;
        }

        // Crate öffnen (Rechtsklick auf Block)
        if (e.getAction() == Action.RIGHT_CLICK_BLOCK && e.getClickedBlock() != null) {
            String locStr = locationToString(e.getClickedBlock().getLocation());
            if (cratesConfig.contains("locations." + locStr)) {
                e.setCancelled(true);
                
                // Prüfen ob Schlüssel in Hand
                if (item != null && item.hasItemMeta() && item.getItemMeta().getDisplayName().equals(keyName)) {
                    if (openingCrates.contains(p.getUniqueId())) return; // Schon am öffnen
                    
                    // Key entfernen
                    item.setAmount(item.getAmount() - 1);
                    
                    // Roulette starten
                    startRoulette(p);
                } else {
                    p.sendMessage(ChatColor.RED + "Du brauchst einen Crate Schlüssel, um das zu öffnen!");
                }
            }
        }
    }

    // --- GUI: Hauptmenü ---
    private void openMainGUI(Player p) {
        Inventory inv = Bukkit.createInventory(null, 27, mainTitle);

        // 5 Stern Kategorien
        for (int i = 1; i <= 5; i++) {
            ItemStack star = new ItemStack(Material.NETHER_STAR);
            ItemMeta meta = star.getItemMeta();
            meta.setDisplayName(ChatColor.YELLOW + "" + i + " Sterne Crates");
            List<String> lore = new ArrayList<>();
            lore.add(ChatColor.GRAY + "Chance: " + ChatColor.WHITE + (int)chances[i-1] + "%");
            lore.add("");
            lore.add(ChatColor.AQUA + "Klicken zum Bearbeiten");
            meta.setLore(lore);
            star.setItemMeta(meta);
            
            inv.setItem(9 + i, star);
        }
        
        p.openInventory(inv);
    }

    // --- GUI: Editieren ---
    private void openEditGUI(Player p, int star) {
        Inventory inv = Bukkit.createInventory(null, 45, editTitle + star + " Sterne");

        // Items laden
        List<?> items = cratesConfig.getList("rewards." + star);
        if (items != null) {
            for (int i = 0; i < Math.min(items.size(), 36); i++) {
                if (items.get(i) instanceof ItemStack) {
                    inv.setItem(i, (ItemStack) items.get(i));
                }
            }
        }

        // Speichern Button (Slot 40)
        ItemStack save = new ItemStack(Material.LIME_CONCRETE);
        ItemMeta meta = save.getItemMeta();
        meta.setDisplayName(ChatColor.GREEN + "Speichern");
        save.setItemMeta(meta);
        inv.setItem(40, save);

        p.openInventory(inv);
    }

    // --- Event: Inventar Klick ---
    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        Player p = (Player) e.getWhoClicked();
        String title = e.getView().getTitle();

        if (title.equals(mainTitle)) {
            e.setCancelled(true);
            int slot = e.getRawSlot();
            if (slot >= 10 && slot <= 14) {
                int star = slot - 9;
                editingStar.put(p.getUniqueId(), star);
                openEditGUI(p, star);
            }
        }
        else if (title.startsWith(editTitle)) {
            int star = getStarFromTitle(title);
            if (star == -1) return;

            // Speichern Button
            if (e.getRawSlot() == 40) {
                e.setCancelled(true);
                saveCurrentInventory(p, star);
                p.closeInventory();
                p.sendMessage(ChatColor.GREEN + "Items für " + star + " Sterne gespeichert!");
                editingStar.remove(p.getUniqueId());
                return;
            }

            // Erlaube Interaktion nur im oberen Bereich (Item reinlegen/verschieben)
            if (e.getRawSlot() < 36) {
                // Erlaubt (nicht canceln)
            } else {
                // Wenn man aus dem eigenen Inventar in das Editor-Inventar zieht
                if (e.isShiftClick()) {
                    e.setCancelled(true); // Shift-Click kann buggy sein in Custom GUIs
                }
            }
        }
        else if (title.equals(rouletteTitle)) {
            e.setCancelled(true); // Roulette darf man nicht anklicken
        }
    }

    // --- Speichern beim Schließen (Fallback) ---
    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (!(e.getPlayer() instanceof Player)) return;
        Player p = (Player) e.getPlayer();
        
        if (editingStar.containsKey(p.getUniqueId())) {
            String title = e.getView().getTitle();
            if (title.startsWith(editTitle)) {
                int star = editingStar.get(p.getUniqueId());
                // Speichern
                saveCurrentInventory(p, star);
                editingStar.remove(p.getUniqueId());
            }
        }
    }

    private void saveCurrentInventory(Player p, int star) {
        Inventory inv = p.getOpenInventory().getTopInventory();
        List<ItemStack> itemsToSave = new ArrayList<>();
        for (int i = 0; i < 36; i++) {
            ItemStack item = inv.getItem(i);
            if (item != null && item.getType() != Material.AIR) {
                itemsToSave.add(item);
            }
        }
        cratesConfig.set("rewards." + star, itemsToSave);
        saveCrates();
    }

    // --- ROULETTE LOGIK ---
    private void startRoulette(Player p) {
        openingCrates.add(p.getUniqueId());
        
        Inventory inv = Bukkit.createInventory(null, 27, rouletteTitle);
        
        // Glas-Panes als Rand
        ItemStack glass = new ItemStack(Material.BLACK_STAINED_GLASS_PANE);
        for (int i = 0; i < 27; i++) inv.setItem(i, glass);
        
        // Marker in der Mitte (Slot 13)
        ItemStack marker = new ItemStack(Material.RED_STAINED_GLASS_PANE);
        ItemMeta markerMeta = marker.getItemMeta();
        markerMeta.setDisplayName(ChatColor.RED + "⬇ GEWINN ⬇");
        marker.setItemMeta(markerMeta);
        inv.setItem(13, marker);
        
        // Leere Spalte in der Mitte (Zeile 2, Slots 11, 12, 13, 14, 15)
        // Wir nutzen Slots 11, 12, 13, 14, 15 für die Anzeige
        // Slot 13 ist der Marker oben drüber? Nein, Array Layout:
        // 0  1  2  3  4  5  6  7  8
        // 9  10 11 12 13 14 15 16 17
        // 18 19 20 21 22 23 24 25 26
        
        // Wir rollen in der mittleren Reihe (10-16). Slot 13 ist das Ziel.
        
        p.openInventory(inv);
        
        // Alle Items sammeln für die Animation
        List<ItemStack> allItems = new ArrayList<>();
        for (int s = 1; s <= 5; s++) {
            List<?> items = cratesConfig.getList("rewards." + s);
            if (items != null) {
                for (Object o : items) {
                    if (o instanceof ItemStack) allItems.add((ItemStack) o);
                }
            }
        }
        if (allItems.isEmpty()) allItems.add(new ItemStack(Material.BARRIER)); // Fallback
        
        Collections.shuffle(allItems);
        
        // Animation
        new BukkitRunnable() {
            int ticks = 0;
            int speed = 2; // Alle 2 ticks bewegen
            int totalDuration = 60 + new Random().nextInt(40); // 3 bis 5 Sekunden
            int currentSlot = 10;
            
            @Override
            public void run() {
                if (ticks >= totalDuration) {
                    // ENDE - Gewinn ermitteln
                    ItemStack winItem = inv.getItem(13);
                    
                    p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.0f);
                    p.sendMessage(ChatColor.GOLD + "Du hast gewonnen: " + ChatColor.YELLOW + (winItem != null ? winItem.getItemMeta().getDisplayName() : "Nichts"));
                    
                    // Item geben
                    if (winItem != null && winItem.getType() != Material.AIR) {
                        p.getInventory().addItem(winItem.clone());
                    }
                    
                    openingCrates.remove(p.getUniqueId());
                    p.closeInventory();
                    cancel();
                    return;
                }

                // Animation Logic
                ticks++;
                
                // Verlangsamen gegen Ende
                if (ticks > totalDuration - 20) speed = 4;
                if (ticks > totalDuration - 10) speed = 6;
                if (ticks > totalDuration - 5) speed = 8;
                
                if (ticks % speed == 0) {
                    p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 0.5f, 1.0f);
                    
                    // Items in der Mitte nach links schieben (10<-11<-12<-13<-14<-15)
                    // Visuell: Alles rutscht nach links, ganz rechts kommt neu rein
                    
                    ItemStack item1 = inv.getItem(11);
                    ItemStack item2 = inv.getItem(12);
                    ItemStack item3 = inv.getItem(13); // Das ist der Gewinn-Slot, den wir optisch nutzen
                    ItemStack item4 = inv.getItem(14);
                    
                    inv.setItem(10, item1);
                    inv.setItem(11, item2);
                    inv.setItem(12, item3);
                    inv.setItem(13, item4); // Neues Item kommt in die Mitte!
                    
                    // Neues zufälliges Item ganz rechts rein (Slot 14)
                    ItemStack nextItem = allItems.get(new Random().nextInt(allItems.size()));
                    inv.setItem(14, nextItem);
                }
            }
        }.runTaskTimer(this, 0, 1);
    }

    // --- Helper ---
    private String locationToString(Location loc) {
        return loc.getWorld().getName() + ";" + loc.getBlockX() + ";" + loc.getBlockY() + ";" + loc.getBlockZ();
    }
    
    private int getStarFromTitle(String title) {
        // "Editiere X Sterne" -> X extrahieren
        try {
            String[] split = title.split(" ");
            return Integer.parseInt(split[1]);
        } catch (Exception e) {
            return -1;
        }
    }
              }
