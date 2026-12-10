package com.gokturk.gokturkhilevekont;

import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.RayTraceResult;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class GokturkHileVeKontPlugin extends JavaPlugin implements Listener, TabCompleter {

    private static final LegacyComponentSerializer SERIALIZER = LegacyComponentSerializer.legacySection();
    private static final String KONT_INV_TITLE = "§c§lKont'a alındın";

    private final Set<UUID> konttaOlanlar = new HashSet<>();
    private final Map<UUID, String> kontSebepleri = new HashMap<>();
    private final Map<UUID, Long> reachUyariCooldown = new HashMap<>();

    private boolean kontSohbetAcik = true;
    private double maxReachMesafe = 4.25;

    @Override
    public void onEnable() {
        setupDefaultConfig();
        loadConfigData();

        Bukkit.getPluginManager().registerEvents(this, this);
        if (getCommand("kont") != null) {
            getCommand("kont").setTabCompleter(this);
        }
        if (getCommand("kontsohbet") != null) {
            getCommand("kontsohbet").setTabCompleter(this);
        }

        Bukkit.getScheduler().runTaskTimer(this, () -> {
            for (UUID uuid : konttaOlanlar) {
                Player p = Bukkit.getPlayer(uuid);
                if (p != null && p.isOnline()) {
                    p.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 60, 1, false, false, false));
                }
            }
        }, 20L, 20L);
    }

    @Override
    public void onDisable() {
        saveConfig();
    }

    private void setupDefaultConfig() {
        FileConfiguration cfg = getConfig();
        cfg.addDefault("ayarlar.maksimum-reach", 4.25);
        cfg.options().copyDefaults(true);
        saveConfig();
    }

    private void loadConfigData() {
        maxReachMesafe = getConfig().getDouble("ayarlar.maksimum-reach", 4.25);
    }

    private void startKont(Player staff, Player target, String reason) {
        UUID uuid = target.getUniqueId();
        konttaOlanlar.add(uuid);
        kontSebepleri.put(uuid, reason);
        kontSohbetAcik = true;

        Location targetLoc = target.getLocation().clone();
        targetLoc.add(0, 15.0, 0);
        target.teleport(targetLoc);
        target.setAllowFlight(true);
        target.setFlying(true);

        target.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 20 * 60 * 5, 1, false, false, false));

        Title title = Title.title(
                SERIALIZER.deserialize("§c§lMerhaba hile"),
                SERIALIZER.deserialize("§7Sebep: §e" + reason + " §8| §f/kontsohbet"),
                Title.Times.times(Duration.ofMillis(500), Duration.ofSeconds(4), Duration.ofMillis(750))
        );
        target.showTitle(title);

        target.sendMessage("§8§m----------------------------------------");
        target.sendMessage("§c§l" + KONT_INV_TITLE + " §8» §7Sebep: §e" + reason);
        target.sendMessage("§7Mesaj yazmak icin §e/kontsohbet <mesaj> §7kullanabilirsin.");
        target.sendMessage("§8§m----------------------------------------");
        target.playSound(target.getLocation(), Sound.ENTITY_WITHER_SPAWN, 0.7f, 1.1f);

        Inventory kontGui = Bukkit.createInventory(target, 9, SERIALIZER.deserialize(KONT_INV_TITLE));
        ItemStack infoItem = new ItemStack(Material.BARRIER);
        ItemMeta meta = infoItem.getItemMeta();
        if (meta != null) {
            meta.displayName(SERIALIZER.deserialize("§c§l" + KONT_INV_TITLE));
            meta.lore(Arrays.asList(
                    SERIALIZER.deserialize("§7Sebep: §e" + reason),
                    SERIALIZER.deserialize("§7Yetkili: §f" + staff.getName())
            ));
            infoItem.setItemMeta(meta);
        }
        kontGui.setItem(4, infoItem);
        target.openInventory(kontGui);

        staff.sendMessage("§a" + target.getName() + " §eadli oyuncu §c" + reason + " §esebebinden konta alindi (15 blok yukari cikarildi).");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onReachCheck(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player)) return;
        Player attacker = (Player) event.getDamager();
        if (attacker.isOp()) return;

        Entity victim = event.getEntity();
        Location eyeLoc = attacker.getEyeLocation();
        Location victimLoc = victim.getLocation().add(0, victim.getHeight() * 0.5, 0);
        double distance = eyeLoc.distance(victimLoc);

        if (distance > maxReachMesafe) {
            long now = System.currentTimeMillis();
            Long lastAlert = reachUyariCooldown.get(attacker.getUniqueId());
            if (lastAlert != null && (now - lastAlert) < 3000L) {
                return;
            }
            reachUyariCooldown.put(attacker.getUniqueId(), now);

            RayTraceResult blockTrace = attacker.getWorld().rayTraceBlocks(
                    eyeLoc,
                    eyeLoc.getDirection(),
                    distance + 1.0
            );
            String hitBlockName;
            if (blockTrace != null && blockTrace.getHitBlock() != null) {
                Block b = blockTrace.getHitBlock();
                hitBlockName = b.getType().name() + " (" + b.getX() + ", " + b.getY() + ", " + b.getZ() + ")";
            } else {
                Block feetBlock = attacker.getLocation().subtract(0, 1, 0).getBlock();
                hitBlockName = feetBlock.getType().name() + " (" + feetBlock.getX() + ", " + feetBlock.getY() + ", " + feetBlock.getZ() + ")";
            }

            String alert = "§4§l[HILE KORUMA] §e" + attacker.getName()
                    + " §c" + String.format(Locale.US, "%.2f", distance) + " §fblok reach ile §e" + victim.getName()
                    + " §fvurdu! §7(Blok: §b" + hitBlockName + "§7)";

            for (Player online : Bukkit.getOnlinePlayers()) {
                if (online.isOp()) {
                    online.sendMessage(alert);
                    online.playSound(online.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.9f, 1.8f);
                }
            }
            Bukkit.getConsoleSender().sendMessage(alert);
        }
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        String title = SERIALIZER.serialize(event.getView().title());
        if (KONT_INV_TITLE.equals(title)) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onChat(AsyncPlayerChatEvent event) {
        Player player = event.getPlayer();
        if (konttaOlanlar.contains(player.getUniqueId())) {
            event.setCancelled(true);
            if (!kontSohbetAcik) {
                player.sendMessage("§cKontrol sohbeti su an kapali.");
                return;
            }
            String formatted = "§c§l[KONT SOHBET] §e" + player.getName() + " §8» §f" + event.getMessage();
            for (Player online : Bukkit.getOnlinePlayers()) {
                if (online.getUniqueId().equals(player.getUniqueId()) || online.isOp() || online.hasPermission("gokturk.kont.yetkili")) {
                    online.sendMessage(formatted);
                }
            }
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String cmd = command.getName().toLowerCase(Locale.ROOT);

        if (cmd.equals("kont")) {
            if (!sender.isOp() && !sender.hasPermission("gokturk.kont.yetkili")) {
                sender.sendMessage("§cBu komutu sadece yetkililer kullanabilir.");
                return true;
            }
            if (args.length < 2) {
                sender.sendMessage("§cKullanim: §e/kont <oyuncu ismi> <sebep>");
                return true;
            }
            Player target = Bukkit.getPlayerExact(args[0]);
            if (target == null) {
                sender.sendMessage("§cOyuncu bulunamadi veya cevrimdisi.");
                return true;
            }
            if (!(sender instanceof Player)) {
                sender.sendMessage("§cBu komutu oyundan kullanmalisin.");
                return true;
            }
            String reason = String.join(" ", Arrays.copyOfRange(args, 1, args.length));
            startKont((Player) sender, target, reason);
            return true;
        }

        if (cmd.equals("kontsohbet")) {
            if (args.length < 1) {
                sender.sendMessage("§cKullanim: §e/kontsohbet <ac|kapat|mesaj>");
                return true;
            }
            if (args[0].equalsIgnoreCase("ac")) {
                if (!sender.isOp() && !sender.hasPermission("gokturk.kont.yetkili")) {
                    sender.sendMessage("§cKontrol sohbetini sadece yetkililer acabilir.");
                    return true;
                }
                kontSohbetAcik = true;
                Bukkit.broadcastMessage("§a§l[KONT SOHBET] §fKontrol sohbeti §aaçıldı§f.");
                return true;
            }
            if (args[0].equalsIgnoreCase("kapat")) {
                if (!sender.isOp() && !sender.hasPermission("gokturk.kont.yetkili")) {
                    sender.sendMessage("§cKontrol sohbetini sadece yetkililer kapatabilir.");
                    return true;
                }
                kontSohbetAcik = false;
                Bukkit.broadcastMessage("§c§l[KONT SOHBET] §fKontrol sohbeti §ckapatıldı§f.");
                return true;
            }
            if (!kontSohbetAcik) {
                sender.sendMessage("§cKontrol sohbeti su an kapali.");
                return true;
            }
            String msg = String.join(" ", args);
            String formatted = "§c§l[KONT SOHBET] §e" + sender.getName() + " §8» §f" + msg;
            for (Player online : Bukkit.getOnlinePlayers()) {
                if (konttaOlanlar.contains(online.getUniqueId()) || online.isOp() || online.hasPermission("gokturk.kont.yetkili")) {
                    online.sendMessage(formatted);
                }
            }
            return true;
        }

        if (cmd.equals("yetkilisohbet")) {
            if (!sender.isOp() && !sender.hasPermission("gokturk.yetkilisohbet")) {
                sender.sendMessage("§cBu komutu sadece yetkililer kullanabilir.");
                return true;
            }
            if (args.length < 1) {
                sender.sendMessage("§cKullanim: §e/yetkilisohbet <mesaj>");
                return true;
            }
            String msg = String.join(" ", args);
            String formatted = "§6§l[YETKILI SOHBET] §e" + sender.getName() + " §8» §f" + msg;
            for (Player online : Bukkit.getOnlinePlayers()) {
                if (online.isOp() || online.hasPermission("gokturk.yetkilisohbet")) {
                    online.sendMessage(formatted);
                }
            }
            Bukkit.getConsoleSender().sendMessage(formatted);
            return true;
        }

        return false;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        String cmd = command.getName().toLowerCase(Locale.ROOT);
        if (cmd.equals("kont")) {
            if (args.length == 1) {
                List<String> names = new ArrayList<>();
                for (Player p : Bukkit.getOnlinePlayers()) {
                    if (p.getName().toLowerCase(Locale.ROOT).startsWith(args[0].toLowerCase(Locale.ROOT))) {
                        names.add(p.getName());
                    }
                }
                return names;
            }
            if (args.length == 2) {
                List<String> reasons = Arrays.asList("Hile", "Bug", "Makro", "Reklam", "Diger");
                List<String> out = new ArrayList<>();
                for (String r : reasons) {
                    if (r.toLowerCase(Locale.ROOT).startsWith(args[1].toLowerCase(Locale.ROOT))) {
                        out.add(r);
                    }
                }
                return out;
            }
        }
        if (cmd.equals("kontsohbet") && args.length == 1) {
            return Arrays.asList("ac", "kapat");
        }
        return Collections.emptyList();
    }
      }
                                                                                  
