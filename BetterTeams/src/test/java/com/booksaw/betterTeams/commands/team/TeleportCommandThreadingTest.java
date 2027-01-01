package com.booksaw.betterTeams.commands.team;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Teleporting commands must run on the thread that owns the player's region (Folia) or
 * the main thread (Paper), because they read the player's location and move the player.
 * <p>
 * On Folia {@code Entity#teleport(Location)} always throws
 * {@code UnsupportedOperationException("Must use teleportAsync while in region threading")}.
 * When such a command is dispatched asynchronously the throw happens off-region, is swallowed
 * by the command's own error handling and the player simply is never teleported, which is the
 * "cannot teleport to the team warp" bug.
 */
@DisplayName("Teleport command threading Tests")
class TeleportCommandThreadingTest {

	@Test
	@DisplayName("warp must not be dispatched asynchronously")
	void warpRunsOnTheOwningThread() {
		WarpCommand command = new WarpCommand();
		assertFalse(command.checkAsync(new String[0]),
				"/team warp reads the player's location and teleports them, "
						+ "so it must not be dispatched on an asynchronous thread");
	}

	@Test
	@DisplayName("home must not be dispatched asynchronously")
	void homeRunsOnTheOwningThread() {
		HomeCommand command = new HomeCommand();
		assertFalse(command.checkAsync(new String[0]),
				"/team home reads the player's location and teleports them, "
						+ "so it must not be dispatched on an asynchronous thread");
	}

	@Test
	@DisplayName("warp accepts an optional password argument")
	void warpAcceptsOptionalPassword() {
		// the password is the second argument, so the command must allow more than one
		assertTrue(new WarpCommand().getMaximumArguments() >= 2,
				"/team warp <name> [password] must accept a password argument");
	}
}
