package eu.hexasis.baseline.protocol;

import java.net.InetAddress;
import java.net.UnknownHostException;

/** Validates numeric IPv4 and IPv6 address literals without resolving host names. */
public final class BaselineIpAddress {
	private BaselineIpAddress() {
	}

	/** Returns whether the value is a syntactically valid numeric IPv4 or IPv6 address. */
	public static boolean isValid(String value) {
		if (value == null || value.length() > 45) {
			return false;
		}
		if (value.indexOf(':') >= 0) {
			if (!value.matches("[0-9a-fA-F:.]+")) {
				return false;
			}
			try {
				InetAddress.getByName(value);
				return true;
			} catch (UnknownHostException exception) {
				return false;
			}
		}
		String[] octets = value.split("\\.", -1);
		if (octets.length != 4) {
			return false;
		}
		for (String octet : octets) {
			if (octet.isEmpty() || (octet.length() > 1 && octet.charAt(0) == '0')
					|| !octet.chars().allMatch(digit -> digit >= '0' && digit <= '9')) {
				return false;
			}
			try {
				if (Integer.parseInt(octet) > 255) {
					return false;
				}
			} catch (NumberFormatException exception) {
				return false;
			}
		}
		return true;
	}
}