package com.booksaw.betterTeams;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** Central scheduler bridge so the plugin also runs on Folia without linking to Paper-only APIs. */
public final class FoliaScheduler {
    private FoliaScheduler() {}

    /**
     * Folia is the only server that ships the regionised server implementation.
     * <p>
     * Testing for the region scheduler API is not enough: Paper also exposes
     * {@code Server#getGlobalRegionScheduler()} and {@code Entity#getScheduler()}
     * (implemented on top of the main thread), so that check would treat every server as
     * Folia and disable features that are only skipped on Folia, such as the below name
     * scoreboard.
     */
    private static final boolean FOLIA = hasClass("io.papermc.paper.threadedregions.RegionizedServer");

    public static boolean isFolia() {
        return FOLIA;
    }

    private static boolean folia() { return FOLIA; }

    public static void run(Plugin plugin, Runnable task) {
        if (!folia()) { Bukkit.getScheduler().runTask(plugin, task); return; }
        invokeGlobal("run", plugin, consumer(task));
    }

    public static void runLater(Plugin plugin, Runnable task, long delay) {
        if (!folia()) { Bukkit.getScheduler().runTaskLater(plugin, task, delay); return; }
        invokeGlobal("runDelayed", plugin, consumer(task), delay);
    }

    public static void runTimer(Plugin plugin, Runnable task, long delay, long period) {
        if (!folia()) { Bukkit.getScheduler().runTaskTimer(plugin, task, delay, period); return; }
        invokeGlobal("runAtFixedRate", plugin, consumer(task), delay, period);
    }

    public static void runAsyncTimer(Plugin plugin, Runnable task, long delay, long period) {
        if (!folia()) { Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, ignored -> task.run(), delay, period); return; }
        Executors.newSingleThreadScheduledExecutor(r -> { Thread t = new Thread(r, "BetterTeams-update"); t.setDaemon(true); return t; })
                .scheduleAtFixedRate(() -> run(plugin, task), delay * 50L, period * 50L, TimeUnit.MILLISECONDS);
    }

    public static void runAsync(Plugin plugin, Runnable task) {
        if (!folia()) { Bukkit.getScheduler().runTaskAsynchronously(plugin, task); return; }
        Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "BetterTeams-async"); t.setDaemon(true); return t; }).execute(task);
    }

    public static void runOnEntity(Plugin plugin, Entity entity, Runnable task) {
        if (!folia()) { run(plugin, task); return; }
        try {
            Object scheduler = entity.getClass().getMethod("getScheduler").invoke(entity);
            Method method = scheduler.getClass().getMethod("run", Plugin.class, Consumer.class, Runnable.class);
            method.invoke(scheduler, plugin, consumer(task), null);
        } catch (ReflectiveOperationException e) { throw new IllegalStateException("Unable to schedule Folia entity task", e); }
    }

    public static void runLaterOnEntity(Plugin plugin, Entity entity, Runnable task, long delay) {
        if (!folia()) { Bukkit.getScheduler().runTaskLater(plugin, task, delay); return; }
        try {
            Object scheduler = entity.getClass().getMethod("getScheduler").invoke(entity);
            Method method = scheduler.getClass().getMethod("runDelayed", Plugin.class, Consumer.class, Runnable.class, long.class);
            method.invoke(scheduler, plugin, consumer(task), null, delay);
        } catch (ReflectiveOperationException e) { throw new IllegalStateException("Unable to schedule Folia entity task", e); }
    }

    @SuppressWarnings("unchecked")
    public static CompletableFuture<Boolean> teleportAsync(Entity entity, Location destination) {
        try {
            return (CompletableFuture<Boolean>) entity.getClass().getMethod("teleportAsync", Location.class)
                    .invoke(entity, destination);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Folia does not expose asynchronous entity teleport", e);
        }
    }

    /**
     * Teleports the entity to the destination, using the API that the running server
     * actually supports.
     * <p>
     * On Folia {@code Entity#teleport(Location)} always throws
     * {@code UnsupportedOperationException("Must use teleportAsync while in region threading")},
     * so the asynchronous variant is the only usable one there. The callback is always
     * invoked on the thread that owns the entity's region.
     *
     * @param callback receives {@code true} when the entity was moved, {@code false} when the
     *                 server refused or the entity is no longer available (may be {@code null})
     */
    public static void teleport(Plugin plugin, Entity entity, Location destination, Consumer<Boolean> callback) {
        if (!folia()) {
            boolean success = entity.teleport(destination);
            if (callback != null) {
                callback.accept(success);
            }
            return;
        }

        teleportAsync(entity, destination).whenComplete((success, error) -> {
            boolean moved = error == null && Boolean.TRUE.equals(success);
            if (error != null) {
                plugin.getLogger().warning("Could not teleport " + entity.getName() + ": " + error);
            }
            if (callback == null) {
                return;
            }
            // the completion may fire on another thread, so hop back onto the entity's region
            runOnEntity(plugin, entity, () -> callback.accept(moved));
        });
    }

    private static Consumer<Object> consumer(Runnable task) { return ignored -> task.run(); }
    private static void invokeGlobal(String name, Object... args) {
        try {
            Object scheduler = Bukkit.getServer().getClass().getMethod("getGlobalRegionScheduler").invoke(Bukkit.getServer());
            for (Method method : scheduler.getClass().getMethods()) {
                if (method.getName().equals(name) && method.getParameterCount() == args.length) { method.invoke(scheduler, args); return; }
            }
            throw new NoSuchMethodException(name);
        } catch (ReflectiveOperationException e) { throw new IllegalStateException("Unable to schedule Folia global task", e); }
    }
    private static boolean hasClass(String name) {
        try {
            Class.forName(name, false, FoliaScheduler.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException | LinkageError e) {
            return false;
        }
    }
}
