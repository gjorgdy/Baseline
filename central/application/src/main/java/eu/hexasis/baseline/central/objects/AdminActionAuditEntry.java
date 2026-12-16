package eu.hexasis.baseline.central.objects;

import java.time.Instant;

/** A persisted, redacted record of one administrative action attempt. */
public record AdminActionAuditEntry(
		long id,
		Instant occurredAt,
		String action,
		String target,
		String outcome,
		String operatorIdentity,
		String sourceAddress) {
}