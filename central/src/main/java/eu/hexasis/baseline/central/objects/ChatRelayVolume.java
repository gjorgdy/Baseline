package eu.hexasis.baseline.central.objects;

/** An aggregate count of relayed chat messages and per-recipient fan-out failures. */
public record ChatRelayVolume(String serverId, String platform, long messages, long fanoutFailures) {
}