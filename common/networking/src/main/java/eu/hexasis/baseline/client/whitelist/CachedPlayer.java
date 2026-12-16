package eu.hexasis.baseline.client.whitelist;

import eu.hexasis.baseline.protocol.BaselinePlayerProfile;

record CachedPlayer(BaselinePlayerProfile profile, boolean whitelisted) {
}