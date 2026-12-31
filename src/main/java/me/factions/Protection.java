package me.factions;

import java.util.UUID;
import org.bukkit.ChatColor;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.ItemFrame;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.InventoryHolder;

public class Protection implements Listener {
    private final SimpleFactions plugin;

    Protection(SimpleFactions plugin) {
        this.plugin = plugin;
    }

    private Faction at(Block b) {
        return plugin.claims.get(SimpleFactions.key(b.getChunk()));
    }

    private boolean blocked(Player p, Block b) {
        return blocked(p, b, false);
    }

    private boolean blocked(Player p, Block b, boolean container) {
        Faction f = at(b);
        if (f == null || p.isOp()) return false;
        String k = SimpleFactions.key(b.getChunk());
        Rank rank = f.rank(p.getUniqueId());
        if (rank != null) {
            if (rank.atLeast(Rank.COOWNER)) return false;
            UUID plot = f.plotOwners.get(k);
            if (plot != null) {
                if (plot.equals(p.getUniqueId())) return false;
            } else if (container ? rank.atLeast(plugin.chestRank(f, k))
                    : rank.atLeast(Rank.VETERAN) || f.open.contains(k)) return false;
        }
        p.sendMessage(ChatColor.RED + "You don't have access to this " + f.name + " claim.");
        return true;
    }

    // stops liquids and pistons from crossing into someone else's claim
    private boolean crosses(Block from, Block to) {
        Faction f = at(to);
        return f != null && f != at(from);
    }

    @EventHandler(ignoreCancelled = true)
    public void onFlow(BlockFromToEvent e) {
        if (crosses(e.getBlock(), e.getToBlock())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onExtend(BlockPistonExtendEvent e) {
        BlockFace d = e.getDirection();
        if (crosses(e.getBlock(), e.getBlock().getRelative(d))) e.setCancelled(true);
        for (Block b : e.getBlocks())
            if (crosses(e.getBlock(), b) || crosses(e.getBlock(), b.getRelative(d))) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onRetract(BlockPistonRetractEvent e) {
        for (Block b : e.getBlocks())
            if (crosses(e.getBlock(), b)) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onHangingBreak(HangingBreakByEntityEvent e) {
        if (e.getRemover() instanceof Player
                && blocked((Player) e.getRemover(), e.getEntity().getLocation().getBlock()))
            e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        if (e.getDamager() instanceof Player
                && (e.getEntity() instanceof ItemFrame || e.getEntity() instanceof ArmorStand)
                && blocked((Player) e.getDamager(), e.getEntity().getLocation().getBlock()))
            e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onUseFrame(PlayerInteractEntityEvent e) {
        if ((e.getRightClicked() instanceof ItemFrame || e.getRightClicked() instanceof InventoryHolder
                && !(e.getRightClicked() instanceof Player))
                && blocked(e.getPlayer(), e.getRightClicked().getLocation().getBlock(), true))
            e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onUseStand(PlayerArmorStandManipulateEvent e) {
        if (blocked(e.getPlayer(), e.getRightClicked().getLocation().getBlock(), true)) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        if (e.getFrom().getChunk().equals(e.getTo().getChunk())) return;
        Faction from = at(e.getFrom().getBlock()), to = at(e.getTo().getBlock());
        if (from != to) e.getPlayer().sendMessage(ChatColor.GOLD
                + (to == null ? "Entering wilderness" : "Entering " + to.name + "'s land"));
    }

    @EventHandler(ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (blocked(e.getPlayer(), e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (blocked(e.getPlayer(), e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onEmpty(PlayerBucketEmptyEvent e) {
        if (blocked(e.getPlayer(), e.getBlockClicked().getRelative(e.getBlockFace()))) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onFill(PlayerBucketFillEvent e) {
        if (blocked(e.getPlayer(), e.getBlockClicked())) e.setCancelled(true);
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        Block b = e.getClickedBlock();
        if (b == null) return;
        String type = b.getType().name();
        String item = e.getItem() == null ? "" : e.getItem().getType().name();
        boolean trample = e.getAction() == Action.PHYSICAL && b.getType() == Material.SOIL;
        boolean right = e.getAction() == Action.RIGHT_CLICK_BLOCK;
        boolean container = right && (b.getState() instanceof InventoryHolder || type.contains("DOOR")
                || type.contains("GATE") || type.contains("BUTTON") || type.equals("LEVER")
                || type.startsWith("DIODE") || type.startsWith("REDSTONE_COMPARATOR") || type.equals("ANVIL"));
        boolean tool = right && (item.equals("FLINT_AND_STEEL") || item.equals("FIREBALL")
                || item.equals("MONSTER_EGG") || item.contains("MINECART") || item.equals("ARMOR_STAND") || item.equals("INK_SACK") || item.endsWith("_HOE"));
        // members may always use doors, buttons and levers on their own faction's shared land
        Faction f = at(b);
        if (container && !tool && !(b.getState() instanceof InventoryHolder) && f != null
                && f.rank(e.getPlayer().getUniqueId()) != null
                && !f.plotOwners.containsKey(SimpleFactions.key(b.getChunk()))) return;
        if ((trample || container || tool)
                && blocked(e.getPlayer(), b, container && b.getState() instanceof InventoryHolder)) {
            e.setUseInteractedBlock(Event.Result.DENY);
            e.setUseItemInHand(Event.Result.DENY);
            if (trample) e.setCancelled(true);
        }
    }
}
