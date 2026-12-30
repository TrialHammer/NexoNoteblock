package ink.ziip.hammer.nexonoteblock;

import com.nexomc.nexo.api.events.NexoMechanicsRegisteredEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabCompleter;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.logging.Level;
import java.util.stream.Stream;

public final class NexoNoteblockPlugin extends JavaPlugin implements Listener, CommandExecutor, TabCompleter {

    @Nullable
    private NexoNoteBlocks noteBlocks;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        PluginCommand command = getCommand("nexonoteblock");
        if (command != null) {
            command.setExecutor(this);
            command.setTabCompleter(this);
        }
        getServer().getPluginManager().registerEvents(this, this);
        reloadIntegration();
    }

    @Override
    public void onDisable() {
        HandlerList.unregisterAll((Listener) this);
        closeIntegration();
    }

    @EventHandler
    public void onNexoMechanicsRegistered(NexoMechanicsRegisteredEvent event) {
        reloadIntegration();
    }

    public boolean reloadIntegration() {
        closeIntegration();
        reloadConfig();
        Plugin nexo = getServer().getPluginManager().getPlugin("Nexo");
        if (nexo == null || !nexo.isEnabled()) {
            getLogger().warning("Nexo is not enabled; note block compatibility is inactive.");
            return false;
        }
        boolean enabled = getConfig().getBoolean("enabled", true);
        float volume = (float) getConfig().getDouble("sound-volume", 3.0);
        List<?> sites = getConfig().getList("legacy-locations", List.of());
        boolean automatic = getConfig().getBoolean("fallback.automatic-redstone", true);
        try {
            noteBlocks = NexoNoteBlocks.install(this, nexo, sites, automatic, enabled, volume);
            if (noteBlocks == null) {
                getLogger().info("NexoNoteblock compatibility is disabled by configuration.");
                return true;
            }
            if (noteBlocks.isIsolatedMode()) {
                getLogger().info("Enabled state-isolated vanilla note blocks with Nexo (zero custom-block state overlap; "
                        + noteBlocks.legacySiteCount() + " legacy locations, NMS bridge="
                        + NoteBlockPhysicsBridge.isAvailable() + ").");
            } else {
                getLogger().warning("Paper block-updates.disable-noteblock-updates is false! "
                        + "Set it to true in config/paper-global.yml so vanilla note blocks never enter Nexo custom-block states. "
                        + "Fallback guard mode active (" + noteBlocks.legacySiteCount()
                        + " locations, automatic-redstone=" + automatic + ").");
            }
            return true;
        } catch (RuntimeException | LinkageError exception) {
            getLogger().log(Level.WARNING, "Could not enable NexoNoteblock integration", exception);
            return false;
        }
    }

    private void closeIntegration() {
        if (noteBlocks != null) {
            noteBlocks.close();
            noteBlocks = null;
        }
    }

    @Override
    public boolean onCommand(
            @NotNull CommandSender sender,
            @NotNull Command command,
            @NotNull String label,
            @NotNull String[] args
    ) {
        String sub = args.length == 0 ? "status" : args[0].toLowerCase(Locale.ROOT);
        return switch (sub) {
            case "reload" -> {
                if (reloadIntegration()) {
                    sender.sendMessage(Component.text("[NexoNoteblock] 配置已重载并重新绑定 Nexo 音符盒兼容层。", NamedTextColor.GREEN));
                } else {
                    sender.sendMessage(Component.text("[NexoNoteblock] 重载失败，请查看控制台日志。", NamedTextColor.RED));
                }
                yield true;
            }
            case "status" -> {
                NexoNoteBlocks current = noteBlocks;
                if (current == null) {
                    sender.sendMessage(Component.text("[NexoNoteblock] 当前状态：未激活", NamedTextColor.YELLOW));
                } else {
                    String mode = current.isIsolatedMode() ? "isolated (零状态重叠模式)" : "fallback (降级过滤模式)";
                    sender.sendMessage(Component.text(
                            "[NexoNoteblock] 模式: " + mode
                                    + " | NMS 桥接: " + NoteBlockPhysicsBridge.isAvailable()
                                    + " | 历史坐标数: " + current.legacySiteCount(),
                            current.isIsolatedMode() ? NamedTextColor.GREEN : NamedTextColor.GOLD
                    ));
                }
                yield true;
            }
            default -> {
                sender.sendMessage(Component.text("用法: /" + label + " <status|reload>", NamedTextColor.GRAY));
                yield true;
            }
        };
    }

    @Override
    public @NotNull List<String> onTabComplete(
            @NotNull CommandSender sender,
            @NotNull Command command,
            @NotNull String alias,
            @NotNull String[] args
    ) {
        if (args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            return Stream.of("status", "reload").filter(opt -> opt.startsWith(prefix)).toList();
        }
        return List.of();
    }
}
