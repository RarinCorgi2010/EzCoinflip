package com.ezcoinflip.util;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.lang.reflect.Method;

/**
 * Scheduler abstraction for Folia / Bukkit compatibility.
 *
 * Folia-specific methods (getScheduler, getGlobalRegionScheduler) are called
 * via reflection so the plugin compiles cleanly against Spigot API.
 * On Paper/Spigot the standard BukkitScheduler is used as fallback.
 */
public class SchedulerUtil {

    private static final boolean FOLIA;

    // Cached reflection handles for Folia schedulers
    private static Method globalRegionScheduler_run;
    private static Method globalRegionScheduler_runDelayed;
    private static Method globalRegionScheduler_runAtFixedRate;
    private static Method globalRegionScheduler_cancel;

    private static Method entityScheduler_run;
    private static Method entityScheduler_runDelayed;

    private static Method bukkit_getGlobalRegionScheduler;
    private static Method player_getScheduler;

    static {
        boolean folia = false;
        try {
            Class.forName("io.papermc.paper.threadedregions.RegionizedServer");
            folia = true;
            initFoliaReflection();
        } catch (ClassNotFoundException ignored) {
        } catch (Exception e) {
            Bukkit.getLogger().warning("[SchedulerUtil] Folia detected but reflection init failed: " + e.getMessage());
            folia = false;
        }
        FOLIA = folia;
    }

    private static void initFoliaReflection() throws Exception {
        // Bukkit.getGlobalRegionScheduler()
        bukkit_getGlobalRegionScheduler = Bukkit.class.getMethod("getGlobalRegionScheduler");

        Class<?> globalClass = Class.forName("io.papermc.paper.threadedregions.scheduler.GlobalRegionScheduler");
        Class<?> scheduledTaskClass = Class.forName("io.papermc.paper.threadedregions.scheduler.ScheduledTask");
        Class<?> consumerClass = java.util.function.Consumer.class;

        globalRegionScheduler_run         = globalClass.getMethod("run", org.bukkit.plugin.Plugin.class, consumerClass);
        globalRegionScheduler_runDelayed  = globalClass.getMethod("runDelayed", org.bukkit.plugin.Plugin.class, consumerClass, long.class);
        globalRegionScheduler_runAtFixedRate = globalClass.getMethod("runAtFixedRate", org.bukkit.plugin.Plugin.class, consumerClass, long.class, long.class);
        globalRegionScheduler_cancel      = scheduledTaskClass.getMethod("cancel");

        // Player.getScheduler()
        player_getScheduler = Player.class.getMethod("getScheduler");

        Class<?> entityClass = Class.forName("io.papermc.paper.threadedregions.scheduler.EntityScheduler");
        entityScheduler_run        = entityClass.getMethod("run", org.bukkit.plugin.Plugin.class, consumerClass, Runnable.class);
        entityScheduler_runDelayed = entityClass.getMethod("runDelayed", org.bukkit.plugin.Plugin.class, consumerClass, Runnable.class, long.class);
    }

    public static boolean isFolia() {
        return FOLIA;
    }

    // ─── Public API ───────────────────────────────────────────────────────────

    /** Run once on the global region (Folia) or main thread (Bukkit). */
    public static void runGlobalSync(JavaPlugin plugin, Runnable task) {
        if (FOLIA) {
            try {
                Object scheduler = bukkit_getGlobalRegionScheduler.invoke(null);
                globalRegionScheduler_run.invoke(scheduler, plugin, (java.util.function.Consumer<Object>) st -> task.run());
            } catch (Exception e) {
                fallbackSync(plugin, task);
            }
        } else {
            fallbackSync(plugin, task);
        }
    }

    /** Run a repeating task. Returns a cancellable TaskHandle. */
    public static TaskHandle runTimer(JavaPlugin plugin, Runnable task, long delayTicks, long periodTicks) {
        if (FOLIA) {
            try {
                Object scheduler = bukkit_getGlobalRegionScheduler.invoke(null);
                final Object scheduledTask = globalRegionScheduler_runAtFixedRate.invoke(
                    scheduler, plugin,
                    (java.util.function.Consumer<Object>) st -> task.run(),
                    Math.max(1L, delayTicks), periodTicks
                );
                return () -> {
                    try { globalRegionScheduler_cancel.invoke(scheduledTask); }
                    catch (Exception ignored) {}
                };
            } catch (Exception e) {
                return fallbackTimer(plugin, task, delayTicks, periodTicks);
            }
        }
        return fallbackTimer(plugin, task, delayTicks, periodTicks);
    }

    /** Run a delayed task on the global region. */
    public static void runLater(JavaPlugin plugin, Runnable task, long delayTicks) {
        if (FOLIA) {
            try {
                Object scheduler = bukkit_getGlobalRegionScheduler.invoke(null);
                globalRegionScheduler_runDelayed.invoke(scheduler, plugin,
                    (java.util.function.Consumer<Object>) st -> task.run(),
                    Math.max(1L, delayTicks));
                return;
            } catch (Exception ignored) {}
        }
        Bukkit.getScheduler().runTaskLater(plugin, task, delayTicks);
    }

    /** Run a delayed task tied to a player's region (Folia) or global (Bukkit). */
    public static void runLaterForPlayer(JavaPlugin plugin, Player player, Runnable task, long delayTicks) {
        if (FOLIA) {
            try {
                Object entityScheduler = player_getScheduler.invoke(player);
                entityScheduler_runDelayed.invoke(entityScheduler, plugin,
                    (java.util.function.Consumer<Object>) st -> task.run(),
                    (Runnable) null,
                    Math.max(1L, delayTicks));
                return;
            } catch (Exception ignored) {}
        }
        Bukkit.getScheduler().runTaskLater(plugin, task, delayTicks);
    }

    // ─── Fallbacks ────────────────────────────────────────────────────────────

    private static void fallbackSync(JavaPlugin plugin, Runnable task) {
        Bukkit.getScheduler().runTask(plugin, task);
    }

    private static TaskHandle fallbackTimer(JavaPlugin plugin, Runnable task, long delay, long period) {
        BukkitTask bt = Bukkit.getScheduler().runTaskTimer(plugin, task, delay, period);
        return bt::cancel;
    }

    /** Cancellable task handle returned by runTimer(). */
    @FunctionalInterface
    public interface TaskHandle {
        void cancel();
    }
}
