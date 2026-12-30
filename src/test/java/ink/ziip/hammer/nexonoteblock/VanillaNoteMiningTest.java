package ink.ziip.hammer.nexonoteblock;

import com.nexomc.nexo.api.NexoBlocks;
import io.papermc.paper.datacomponent.item.Tool;
import io.papermc.paper.registry.keys.BlockTypeKeys;
import io.papermc.paper.registry.keys.tags.BlockTypeTagKeys;
import io.papermc.paper.registry.tag.Tag;
import io.papermc.paper.threadedregions.scheduler.EntityScheduler;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockType;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDamageAbortEvent;
import org.bukkit.event.block.BlockDamageEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import java.util.Arrays;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class VanillaNoteMiningTest {
    @SuppressWarnings("unchecked")
    private static Tool.Rule rule(Float speed, boolean axe, boolean includesNote) {
        Tool.Rule rule = mock(Tool.Rule.class);
        Tag<BlockType> blocks = mock(Tag.class);
        when(blocks.tagKey()).thenReturn(axe ? BlockTypeTagKeys.MINEABLE_AXE : BlockTypeTagKeys.MINEABLE_PICKAXE);
        when(blocks.contains(BlockTypeKeys.NOTE_BLOCK)).thenReturn(includesNote);
        when(rule.blocks()).thenReturn(blocks);
        when(rule.speed()).thenReturn(speed);
        return rule;
    }

    private static Tool tool(Tool.Rule... rules) {
        Tool tool = mock(Tool.class);
        when(tool.defaultMiningSpeed()).thenReturn(1f);
        when(tool.rules()).thenReturn(Arrays.asList(rules));
        return tool;
    }

    @Test
    void respectsEffectiveToolRulesIncludingExplicitOverridesAndRestoredTags() {
        Tool.Rule axe = rule(6f, true, false);
        Tool.Rule override = rule(1f, false, true);
        assertEquals(0, VanillaNoteMining.missingAxeSpeed(null));
        assertEquals(0, VanillaNoteMining.missingAxeSpeed(tool()));
        assertEquals(0, VanillaNoteMining.missingAxeSpeed(tool(rule(6f, false, false))));
        assertEquals(0, VanillaNoteMining.missingAxeSpeed(tool(rule(6f, true, true))));
        assertEquals(0, VanillaNoteMining.missingAxeSpeed(tool(override, axe)));
        assertEquals(0, VanillaNoteMining.missingAxeSpeed(tool(axe, override)));
        assertEquals(6, VanillaNoteMining.missingAxeSpeed(tool(rule(null, false, true), axe, rule(9f, true, false))));
        Tool custom = tool(axe);
        when(custom.defaultMiningSpeed()).thenReturn(3f);
        assertEquals(0, VanillaNoteMining.missingAxeSpeed(custom));
    }

    private static final class Fixture {
        final Plugin host = mock(Plugin.class);
        final Player player = mock(Player.class);
        final EntityScheduler scheduler = mock(EntityScheduler.class);
        final Block note = mock(Block.class);
        final ItemStack item = mock(ItemStack.class);
        final AttributeInstance speed = mock(AttributeInstance.class);
        final NamespacedKey key = new NamespacedKey("nexonoteblock", "vanilla_breaking_speed");
        final VanillaNoteMining mining;
        final ScheduledTask task = mock(ScheduledTask.class);
        Consumer<ScheduledTask> guard;

        Fixture() {
            when(host.namespace()).thenReturn("nexonoteblock");
            mining = new VanillaNoteMining(host);
            when(player.getScheduler()).thenReturn(scheduler);
            when(scheduler.runAtFixedRate(eq(host), any(), any(), eq(1L), eq(1L))).thenAnswer(call -> {
                guard = call.getArgument(1);
                return task;
            });
        }

        void start() {
            mining.start(player, note, item, speed, 6f, 0);
        }

        BlockDamageEvent damage(boolean instant) {
            return new BlockDamageEvent(player, note, BlockFace.UP, item, instant);
        }
    }

    @Test
    void changingTargetToNexoRemovesPreviousBonusWithoutReadingCustomBlockTool() {
        Fixture f = new Fixture();
        f.start();
        Block custom = mock(Block.class);
        when(custom.getType()).thenReturn(Material.NOTE_BLOCK);
        when(f.player.getGameMode()).thenReturn(GameMode.SURVIVAL);
        try (var nexo = mockStatic(NexoBlocks.class)) {
            nexo.when(() -> NexoBlocks.isNexoNoteBlock(custom)).thenReturn(true);
            var event = new PlayerInteractEvent(f.player, Action.LEFT_CLICK_BLOCK, f.item, custom, BlockFace.UP);
            f.mining.onInteract(event);
            nexo.verify(() -> NexoBlocks.isNexoNoteBlock(custom));
            verify(f.speed).removeModifier(f.key);
            verify(f.player, never()).getInventory();
            assertNotEquals(Event.Result.DENY, event.useInteractedBlock());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"creative", "spectator", "denyBlock", "denyItem", "rightClick"})
    void skipsProtectedAndNonMiningInteractions(String reason) {
        Fixture f = new Fixture();
        when(f.note.getType()).thenReturn(Material.NOTE_BLOCK);
        var action = reason.equals("rightClick") ? Action.RIGHT_CLICK_BLOCK : Action.LEFT_CLICK_BLOCK;
        var event = new PlayerInteractEvent(f.player, action, f.item, f.note, BlockFace.UP);
        switch (reason) {
            case "creative" -> when(f.player.getGameMode()).thenReturn(GameMode.CREATIVE);
            case "spectator" -> when(f.player.getGameMode()).thenReturn(GameMode.SPECTATOR);
            case "denyBlock" -> event.setUseInteractedBlock(Event.Result.DENY);
            case "denyItem" -> event.setUseItemInHand(Event.Result.DENY);
        }
        f.mining.onInteract(event);
        verify(f.player, never()).getInventory();
        verifyNoInteractions(f.speed, f.scheduler);
    }

    @Test
    void guardAllowsSlowMiningAndExpiresAnAbandonedDig() {
        Fixture f = new Fixture();
        World world = mock(World.class);
        PlayerInventory inventory = mock(PlayerInventory.class);
        when(f.player.getInventory()).thenReturn(inventory);
        when(inventory.getItemInMainHand()).thenReturn(f.item);
        when(f.item.isSimilar(f.item)).thenReturn(true);
        when(f.player.getWorld()).thenReturn(world);
        when(f.note.getWorld()).thenReturn(world);
        when(world.isChunkLoaded(0, 0)).thenReturn(true);
        when(f.note.getType()).thenReturn(Material.NOTE_BLOCK);
        when(f.note.getBreakSpeed(f.player)).thenReturn(0.001f, 0.25f);
        try (var bukkit = mockStatic(Bukkit.class); var nexo = mockStatic(NexoBlocks.class)) {
            bukkit.when(() -> Bukkit.isOwnedByCurrentRegion(f.note)).thenReturn(true);
            f.start();
            f.mining.onDamage(f.damage(false));
            for (int i = 0; i < 119; i++) f.guard.accept(f.task);
            verify(f.speed, never()).removeModifier(f.key);
            f.guard.accept(f.task);
            verify(f.speed).removeModifier(f.key);
            verify(f.task).cancel();
        }
    }

    @Test
    void retiredPlayerNeverReceivesAnUnsupervisedModifier() {
        Fixture f = new Fixture();
        doReturn(null).when(f.scheduler).runAtFixedRate(any(), any(), any(), anyLong(), anyLong());
        f.start();
        verifyNoInteractions(f.speed);
    }

    @ParameterizedTest
    @CsvSource({"2,0,12", "4,0,6", "5,0,5", "6,0,4", "8,0,3", "9,0,3", "12,0,2", "6,26,1"})
    void usesActualAxeSpeedAndPlayerEfficiency(float base, double efficiency, int ticks) {
        Fixture f = new Fixture();
        float missing = VanillaNoteMining.missingAxeSpeed(tool(rule(base, true, false)));
        f.mining.start(f.player, f.note, f.item, f.speed, missing, efficiency);
        var captor = ArgumentCaptor.forClass(AttributeModifier.class);
        verify(f.speed).addTransientModifier(captor.capture());
        AttributeModifier modifier = captor.getValue();
        assertEquals(f.key, modifier.getKey());
        assertEquals(AttributeModifier.Operation.MULTIPLY_SCALAR_1, modifier.getOperation());
        assertEquals(base + efficiency, 1 + modifier.getAmount());
        assertEquals(ticks, Math.ceil(24.0 / (1 + modifier.getAmount())));
    }

    @ParameterizedTest
    @ValueSource(strings = {"instant", "cancel", "abort", "break", "slot", "swap", "quit", "reload",
            "other", "denied", "unconfirmed"})
    void removesOnlyOwnModifierAndStaleGuardCannotAffectNextDig(String reason) {
        Fixture f = new Fixture();
        f.start();
        Consumer<ScheduledTask> previous = f.guard;
        BlockDamageEvent damage = f.damage(reason.equals("instant"));
        damage.setCancelled(reason.equals("cancel"));
        if (!reason.equals("unconfirmed")) f.mining.onDamage(damage);
        switch (reason) {
            case "instant", "cancel" -> assertEquals(reason.equals("cancel"), damage.isCancelled());
            case "abort" -> f.mining.onAbort(new BlockDamageAbortEvent(f.player, f.note, f.item));
            case "break" -> {
                BlockBreakEvent event = new BlockBreakEvent(f.note, f.player);
                event.setCancelled(true);
                f.mining.onBreak(event);
                assertTrue(event.isCancelled());
            }
            case "slot" -> f.mining.onHeld(new PlayerItemHeldEvent(f.player, 1, 2));
            case "swap" -> f.mining.onSwap(new PlayerSwapHandItemsEvent(f.player, f.item, null));
            case "quit" -> {
                PlayerQuitEvent event = mock(PlayerQuitEvent.class);
                when(event.getPlayer()).thenReturn(f.player);
                f.mining.onQuit(event);
            }
            case "reload" -> f.mining.close();
            case "other", "denied" -> {
                Block other = mock(Block.class);
                when(other.getType()).thenReturn(Material.STONE);
                PlayerInteractEvent event = new PlayerInteractEvent(f.player, Action.LEFT_CLICK_BLOCK,
                        f.item, other, BlockFace.UP);
                if (reason.equals("denied")) event.setUseInteractedBlock(Event.Result.DENY);
                f.mining.onInteract(event);
            }
            case "unconfirmed" -> previous.accept(f.task);
            default -> fail(reason);
        }
        verify(f.speed).removeModifier(f.key);
        f.start();
        previous.accept(f.task);
        verify(f.speed).removeModifier(f.key);
        f.mining.close();
        verify(f.speed, times(2)).removeModifier(f.key);
    }
}
