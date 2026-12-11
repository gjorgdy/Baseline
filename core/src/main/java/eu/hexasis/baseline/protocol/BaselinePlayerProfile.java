package eu.hexasis.baseline.protocol;

import java.util.UUID;

/** Profile fields retained for an authorized Minecraft player when the relay is unavailable. */
public record BaselinePlayerProfile(UUID uuid, String nickname, String colour) {
}