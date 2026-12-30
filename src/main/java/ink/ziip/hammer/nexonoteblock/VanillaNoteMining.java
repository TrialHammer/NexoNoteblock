package ink.ziip.hammer.nexonoteblock;

import com.nexomc.nexo.api.NexoBlocks;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.Tool;
import io.papermc.paper.registry.keys.BlockTypeKeys;
import io.papermc.paper.registry.keys.tags.BlockTypeTagKeys;
import io.papermc.paper.registry.tag.Tag;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDamageAbortEvent;
import org.bukkit.event.block.BlockDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerGameModeChangeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Restore the axe rule only while damaging an isolated vanilla note block. */
final class VanillaNoteMining implements Listener, AutoCloseable {
    private final Plugin host;
    private final NamespacedKey key;
    private final Map<Player, Dig> active = new ConcurrentHashMap<>();

    VanillaNoteMining(Plugin host) {
        this.host = host;
        this.key = new NamespacedKey(host, "vanilla_breaking_speed");
    }

    // Only replace the vanilla 1.0 fallback. Explicit note block rules (even speed 1)
    // and custom default speeds retain their original behaviour.
    static float missingAxeSpeed(@Nullable Tool tool) {
        if (tool == null || tool.defaultMiningSpeed() != 1.0f) return 0;
        float speed = 0;
        for (Tool.Rule rule : tool.rules()) {
            Float value = rule.speed();
            if (value == null) continue;
            if (rule.blocks().contains(BlockTypeKeys.NOTE_BLOCK)) return 0;
            if (rule.blocks() instanceof Tag<?> tag && tag.tagKey().equals(BlockTypeTagKeys.MINEABLE_AXE)
                    && speed == 0) {
                speed = value;
            }
        }
        return speed > 1 && Float.isFinite(speed) ? speed : 0;
    }

    // Paper computes the first tick (including instant breaks) immediately after
    // PlayerInteractEvent, before BlockDamageEvent. Observe the final protection decisions.
    @EventHandler(priority = EventPriority.MONITOR)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.LEFT_CLICK_BLOCK) return;
        Player player = event.getPlayer();
        stop(player);
        Block block = event.getClickedBlock();
        if (event.getHand() != EquipmentSlot.HAND || event.useInteractedBlock() == Event.Result.DENY
                || event.useItemInHand() == Event.Result.DENY || block == null
                || block.getType() != Material.NOTE_BLOCK || player.getGameMode() == GameMode.CREATIVE
                || player.getGameMode() == GameMode.SPECTATOR || NexoBlocks.isNexoNoteBlock(block)) return;

        ItemStack item = player.getInventory().getItemInMainHand();
        if (!org.bukkit.Tag.ITEMS_AXES.isTagged(item.getType())) return;
        float base = missingAxeSpeed(item.getData(DataComponentTypes.TOOL));
        if (base == 0 || block.getDestroySpeed(item, false) != 1.0f) return;

        AttributeInstance speed = player.getAttribute(Attribute.BLOCK_BREAK_SPEED);
        AttributeInstance efficiency = player.getAttribute(Attribute.MINING_EFFICIENCY);
        if (speed == null || speed.getModifier(key) != null) return;
        start(player, block, item.clone(), speed, base, efficiency == null ? 0 : efficiency.getValue());
    }

    void start(Player player, Block block, ItemStack tool, AttributeInstance speed, float base, double efficiency) {
        // Vanilla adds mining efficiency before haste, fatigue, water and airborne penalties.
        // Those factors and any other plugins' modifiers are still applied by the game.
        var modifier = new AttributeModifier(key, base + (float) efficiency - 1.0,
                AttributeModifier.Operation.MULTIPLY_SCALAR_1);
        Dig dig = new Dig(block, tool, speed);
        // Some rejected STARTs never reach BlockDamageEvent. Also cover changes made
        // without a packet (e.g. another player broke the block or a plugin replaced the axe).
        var task = player.getScheduler().runAtFixedRate(host, tick -> {
            if (active.get(player) != dig) {
                tick.cancel();
            } else if (!dig.valid(player)) {
                stop(player);
                tick.cancel();
            }
        }, () -> active.remove(player, dig), 1L, 1L);
        if (task == null) return;
        speed.addTransientModifier(modifier);
        active.put(player, dig);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDamage(BlockDamageEvent event) {
        Dig dig = active.get(event.getPlayer());
        if (dig == null) return;
        if (event.isCancelled() || event.getInstaBreak() || !dig.block.equals(event.getBlock())) {
            // For an instant break Paper already holds the computed progress.
            stop(event.getPlayer());
        } else {
            dig.confirmed = true;
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onBreak(BlockBreakEvent event) {
        Dig dig = active.get(event.getPlayer());
        if (dig != null && dig.block.equals(event.getBlock())) stop(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onAbort(BlockDamageAbortEvent event) {
        stop(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHeld(PlayerItemHeldEvent event) {
        stop(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSwap(PlayerSwapHandItemsEvent event) {
        stop(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        stop(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onModeChange(PlayerGameModeChangeEvent event) {
        stop(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent event) {
        stop(event.getEntity());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        stop(event.getPlayer());
    }

    private void stop(Player player) {
        Dig dig = active.remove(player);
        if (dig != null) dig.speed.removeModifier(key);
    }

    @Override
    public void close() {
        for (Player player : active.keySet()) {
            if (host.isEnabled() && !Bukkit.isOwnedByCurrentRegion(player)) {
                player.getScheduler().execute(host, () -> stop(player), () -> active.remove(player), 1L);
            } else {
                stop(player);
            }
        }
    }

    private static final class Dig {
        final Block block;
        final ItemStack tool;
        final AttributeInstance speed;
        boolean confirmed;
        int ticks;

        Dig(Block block, ItemStack tool, AttributeInstance speed) {
            this.block = block;
            this.tool = tool;
            this.speed = speed;
        }

        boolean valid(Player player) {
            if (!confirmed || player.getWorld() != block.getWorld()
                    || !tool.isSimilar(player.getInventory().getItemInMainHand())
                    || !Bukkit.isOwnedByCurrentRegion(block)
                    || !block.getWorld().isChunkLoaded(block.getX() >> 4, block.getZ() >> 4)
                    || block.getType() != Material.NOTE_BLOCK || NexoBlocks.isNexoNoteBlock(block)) return false;

            // A missing STOP/ABORT must not leave an idle player boosted indefinitely.
            // Allow at least five seconds and twice the current break time under fatigue.
            if (++ticks < 100 || ticks % 20 != 0) return true;
            float progress = block.getBreakSpeed(player);
            return progress > 0 && ticks * progress < 2.0f;
        }
    }
}
