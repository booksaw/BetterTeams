package com.booksaw.betterTeams;

import com.booksaw.betterTeams.message.MessageManager;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;

/**
 * A class to handle a teleport with a delay
 *
 * @author booksaw
 */
public class PlayerTeleport {

	final String reference;
	private final Player player;
	private final Location location;
	private final Location playerLoc;

	/**
	 * This will start the cooldown (there is no delay)
	 *
	 * @param player    The player to teleport
	 * @param location  the location to teleport them to
	 * @param reference the reference for the message that should be sent when the
	 *                  player is teleported
	 * @throws Exception Well, isn't this a generic one?
	 */
	public PlayerTeleport(Player player, Location location, String reference) throws Exception {
		if (location == null || location.getWorld() == null) {
			throw new Exception("Location or world is null");
		}

		this.player = player;
		this.location = location;
		this.reference = reference;

		this.playerLoc = player.getLocation();


		if (Main.plugin.getConfig().getBoolean("noTeleport")) {
			MessageManager.sendMessage(player, "teleport.noTeleport", location.getWorld().getName(), location.getBlockX(), location.getBlockY(), location.getBlockZ());
			return;
		}

		if (player.hasPermission("betterteams.warmup.bypass")) {
			MessageManager.sendMessage(player, "teleport.bypass");
			FoliaScheduler.runOnEntity(Main.plugin, player, this::runTp);
			return;
		}

		int wait = Main.plugin.getConfig().getInt("tpDelay");
		if (wait <= 0) {
			FoliaScheduler.runOnEntity(Main.plugin, player, this::runTp);
			return;
		}

		// sending the wait message
		MessageManager.sendMessage(player, "teleport.wait", wait);

		FoliaScheduler.runLaterOnEntity(Main.plugin, player, () -> {
			if (canTp()) {
				try {
					runTp();
				} catch (Exception e) {
					throw new NullPointerException();
				}
			} else {
				cancel();
			}
		}, 20L * wait);

	}

	public void runTp() {
		if (location == null || location.getWorld() == null) {
			Main.plugin.getLogger().warning("[BetterTeams] Attempted to teleport to a null location or world.");
			return;
		}

		// Folia refuses Entity#teleport(Location) outright and requires the asynchronous
		// variant, so FoliaScheduler picks the right one and calls back on the entity's thread.
		FoliaScheduler.teleport(Main.plugin, player, location, success -> {
			if (Boolean.TRUE.equals(success)) {
				MessageManager.sendMessage(player, reference);
			} else {
				cancel();
			}
		});
	}

	public boolean canTp() {

		if (!Main.plugin.getConfig().getBoolean("noMove")) {
			return true;
		}

		return playerLoc.getWorld() == player.getLocation().getWorld() && playerLoc.distance(player.getLocation()) <= Math.abs(Main.plugin.getConfig().getInt("maxMove"));
	}

	public void cancel() {
		MessageManager.sendMessage(player, "teleport.fail");
	}

}
