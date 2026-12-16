package eu.hexasis.baseline.client.chat;

import javax.net.ssl.SNIHostName;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;

final class PinnedHttpClient {
	private static final int CONNECT_TIMEOUT_MILLIS = 8_000;
	private static final int READ_TIMEOUT_MILLIS = 8_000;
	private static final int MAX_HEADER_BYTES = 64 * 1024;
	private static final int MAX_HEADER_LINE_BYTES = 8 * 1024;
	private static final int BUFFER_SIZE = 8 * 1024;
	static final PinnedHttpClient DEFAULT = new PinnedHttpClient(InetAddress::getAllByName,
			PinnedHttpClient::isPublicAddress);

	private final AddressResolver addressResolver;
	private final Predicate<InetAddress> publicAddressPredicate;

	PinnedHttpClient(AddressResolver addressResolver, Predicate<InetAddress> publicAddressPredicate) {
		this.addressResolver = addressResolver;
		this.publicAddressPredicate = publicAddressPredicate;
	}

	PinnedHttpResponse get(URI uri) throws IOException {
		return get(uri, "image/*,*/*;q=0.8", ImageCache.MAX_DOWNLOAD_BYTES, PinnedHttpClient::isSupportedMediaType);
	}

	PinnedHttpResponse get(
			URI uri, String accept, int maximumBodyBytes, Predicate<String> supportedContentType) throws IOException {
		if (maximumBodyBytes < 1) {
			throw new IllegalArgumentException("Maximum HTTP body size must be positive.");
		}
		List<InetAddress> addresses = resolveValidatedAddresses(uri, addressResolver, publicAddressPredicate);
		IOException connectionFailure = null;
		for (InetAddress address : addresses) {
			try {
				return request(uri, address, accept, maximumBodyBytes, supportedContentType);
			} catch (IOException exception) {
				if (connectionFailure == null) {
					connectionFailure = exception;
				} else {
					connectionFailure.addSuppressed(exception);
				}
			}
		}
		throw connectionFailure == null ? new IOException("No public addresses were resolved.") : connectionFailure;
	}

	void validateRemoteUri(URI uri) throws IOException {
		resolveValidatedAddresses(uri, addressResolver, publicAddressPredicate);
	}

	private PinnedHttpResponse request(
			URI uri, InetAddress address, String accept, int maximumBodyBytes,
			Predicate<String> supportedContentType) throws IOException {
		String host = hostName(uri);
		int port = port(uri);
		Socket connection = new Socket();
		Socket requestSocket = connection;
		try {
			connection.connect(new InetSocketAddress(address, port), CONNECT_TIMEOUT_MILLIS);
			if (!address.equals(connection.getInetAddress())) {
				throw new IOException("Connected address differs from the validated media address.");
			}
			connection.setSoTimeout(READ_TIMEOUT_MILLIS);
			if (uri.getScheme().equalsIgnoreCase("https")) {
				requestSocket = createSecureSocket(connection, host, port);
			}
			return readResponse(requestSocket, uri, port, accept, maximumBodyBytes, supportedContentType);
		} finally {
			try {
				requestSocket.close();
			} finally {
				if (requestSocket != connection) {
					connection.close();
				}
			}
		}
	}

	private static Socket createSecureSocket(Socket connection, String host, int port) throws IOException {
		SSLSocketFactory socketFactory = (SSLSocketFactory) SSLSocketFactory.getDefault();
		SSLSocket socket = (SSLSocket) socketFactory.createSocket(connection, host, port, true);
		SSLParameters parameters = socket.getSSLParameters();
		parameters.setEndpointIdentificationAlgorithm("HTTPS");
		if (!isIpLiteral(host)) {
			parameters.setServerNames(List.of(new SNIHostName(host)));
		}
		socket.setSSLParameters(parameters);
		socket.startHandshake();
		return socket;
	}

	private static PinnedHttpResponse readResponse(
			Socket socket, URI uri, int port, String accept, int maximumBodyBytes,
			Predicate<String> supportedContentType) throws IOException {
		OutputStream output = socket.getOutputStream();
		output.write(requestHeaders(uri, port, accept).getBytes(StandardCharsets.US_ASCII));
		output.flush();

		InputStream input = socket.getInputStream();
		int statusCode;
		Map<String, String> headers;
		int informationalResponses = 0;
		while (true) {
			String statusLine = readHttpLine(input, MAX_HEADER_LINE_BYTES);
			if (statusLine == null) {
				throw new IOException("Media server closed the connection before sending a response.");
			}
			String[] statusParts = statusLine.split(" ", 3);
			if (statusParts.length < 2 || !statusParts[0].matches("HTTP/1\\.[01]")) {
				throw new IOException("Media server returned an invalid HTTP status line.");
			}
			try {
				statusCode = Integer.parseInt(statusParts[1]);
			} catch (NumberFormatException exception) {
				throw new IOException("Media server returned an invalid HTTP status code.", exception);
			}
			headers = readHeaders(input, statusLine.length() + 2);
			if (statusCode < 100 || statusCode >= 200) {
				break;
			}
			if (++informationalResponses > 5) {
				throw new IOException("Media server sent too many informational responses.");
			}
		}

		String contentType = headers.get("content-type");
		long contentLength = contentLength(headers.get("content-length"));
		String location = headers.get("location");
		byte[] body = null;
		if (statusCode >= 200 && statusCode < 300 && supportedContentType.test(contentType)) {
			if (contentLength > maximumBodyBytes) {
				throw new IOException("HTTP response exceeds the download size limit.");
			}
			String contentEncoding = headers.get("content-encoding");
			if (contentEncoding != null && !contentEncoding.equalsIgnoreCase("identity")) {
				throw new IOException("Media server returned an unsupported content encoding.");
			}
			String transferEncoding = headers.get("transfer-encoding");
			if (transferEncoding != null && contentLength >= 0) {
				throw new IOException("Media server returned conflicting body length headers.");
			}
			if (transferEncoding != null && !transferEncoding.equalsIgnoreCase("chunked")) {
				throw new IOException("Media server returned an unsupported transfer encoding.");
			}
			body = transferEncoding == null
					? readBody(input, contentLength, maximumBodyBytes)
					: readChunkedBody(input, maximumBodyBytes);
		}
		return new PinnedHttpResponse(statusCode, contentType, contentLength, location, body);
	}

	private static String requestHeaders(URI uri, int port, String accept) {
		String target = uri.toASCIIString();
		URI asciiUri = URI.create(target);
		String path = asciiUri.getRawPath();
		if (path == null || path.isEmpty()) {
			path = "/";
		}
		if (asciiUri.getRawQuery() != null) {
			path += "?" + asciiUri.getRawQuery();
		}
		String hostHeader = hostName(uri);
		if (hostHeader.indexOf(':') >= 0) {
			hostHeader = "[" + hostHeader + "]";
		}
		int defaultPort = uri.getScheme().equalsIgnoreCase("https") ? 443 : 80;
		if (port != defaultPort) {
			hostHeader += ":" + port;
		}
		return "GET " + path + " HTTP/1.1\r\n"
				+ "Host: " + hostHeader + "\r\n"
				+ "User-Agent: Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
				+ "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36\r\n"
				+ "Accept: " + accept + "\r\n"
				+ "Accept-Encoding: identity\r\n"
				+ "Connection: close\r\n\r\n";
	}

	private static Map<String, String> readHeaders(InputStream input, int statusLineBytes) throws IOException {
		Map<String, String> headers = new LinkedHashMap<>();
		int totalBytes = statusLineBytes;
		while (true) {
			String line = readHttpLine(input, MAX_HEADER_LINE_BYTES);
			if (line == null) {
				throw new IOException("Media server returned incomplete HTTP headers.");
			}
			totalBytes += line.length() + 2;
			if (totalBytes > MAX_HEADER_BYTES) {
				throw new IOException("Media server returned oversized HTTP headers.");
			}
			if (line.isEmpty()) {
				return headers;
			}
			int separator = line.indexOf(':');
			if (separator < 1) {
				throw new IOException("Media server returned a malformed HTTP header.");
			}
			String name = line.substring(0, separator).trim().toLowerCase(Locale.ROOT);
			String value = line.substring(separator + 1).trim();
			headers.merge(name, value, (first, next) -> first + "," + next);
		}
	}

	private static String readHttpLine(InputStream input, int maxBytes) throws IOException {
		ByteArrayOutputStream line = new ByteArrayOutputStream();
		int value;
		while ((value = input.read()) != -1) {
			if (value == '\n') {
				byte[] bytes = line.toByteArray();
				int length = bytes.length > 0 && bytes[bytes.length - 1] == '\r' ? bytes.length - 1 : bytes.length;
				return new String(bytes, 0, length, StandardCharsets.ISO_8859_1);
			}
			if (line.size() >= maxBytes) {
				throw new IOException("Media server returned an oversized HTTP line.");
			}
			line.write(value);
		}
		if (line.size() == 0) {
			return null;
		}
		throw new IOException("Media server closed the connection in an HTTP line.");
	}

	private static long contentLength(String value) throws IOException {
		if (value == null) {
			return -1;
		}
		try {
			long length = Long.parseLong(value);
			if (length < 0) {
				throw new NumberFormatException("negative content length");
			}
			return length;
		} catch (NumberFormatException exception) {
			throw new IOException("Media server returned an invalid content length.", exception);
		}
	}

	private static byte[] readBody(InputStream input, long contentLength, int maximumBodyBytes) throws IOException {
		ByteArrayOutputStream body = new ByteArrayOutputStream(contentLength < 0 ? 0 : (int) contentLength);
		byte[] buffer = new byte[BUFFER_SIZE];
		long remaining = contentLength;
		while (remaining != 0) {
			int bytesToRead = remaining < 0 ? buffer.length : (int) Math.min(buffer.length, remaining);
			int count = input.read(buffer, 0, bytesToRead);
			if (count < 0) {
				if (remaining > 0) {
					throw new IOException("Media server returned a truncated response body.");
				}
				break;
			}
			if (body.size() + count > maximumBodyBytes) {
				throw new IOException("HTTP response exceeds the download size limit.");
			}
			body.write(buffer, 0, count);
			if (remaining > 0) {
				remaining -= count;
			}
		}
		return body.toByteArray();
	}

	private static byte[] readChunkedBody(InputStream input, int maximumBodyBytes) throws IOException {
		ByteArrayOutputStream body = new ByteArrayOutputStream();
		while (true) {
			String line = readHttpLine(input, MAX_HEADER_LINE_BYTES);
			if (line == null) {
				throw new IOException("Media server returned an incomplete chunked response.");
			}
			int extension = line.indexOf(';');
			String sizeValue = (extension < 0 ? line : line.substring(0, extension)).trim();
			long chunkLength;
			try {
				chunkLength = Long.parseLong(sizeValue, 16);
			} catch (NumberFormatException exception) {
				throw new IOException("Media server returned an invalid chunk size.", exception);
			}
			if (chunkLength < 0 || chunkLength > maximumBodyBytes - body.size()) {
				throw new IOException("HTTP response exceeds the download size limit.");
			}
			if (chunkLength == 0) {
				int trailerBytes = 0;
				while (true) {
					String trailer = readHttpLine(input, MAX_HEADER_LINE_BYTES);
					if (trailer == null) {
						throw new IOException("Media server returned incomplete HTTP trailers.");
					}
					trailerBytes += trailer.length() + 2;
					if (trailerBytes > MAX_HEADER_BYTES) {
						throw new IOException("Media server returned oversized HTTP trailers.");
					}
					if (trailer.isEmpty()) {
						return body.toByteArray();
					}
				}
			}
			copyExactly(input, body, chunkLength);
			if (input.read() != '\r' || input.read() != '\n') {
				throw new IOException("Media server returned malformed chunk framing.");
			}
		}
	}

	private static void copyExactly(InputStream input, ByteArrayOutputStream output, long length) throws IOException {
		byte[] buffer = new byte[BUFFER_SIZE];
		long remaining = length;
		while (remaining > 0) {
			int count = input.read(buffer, 0, (int) Math.min(buffer.length, remaining));
			if (count < 0) {
				throw new IOException("Media server returned a truncated chunk.");
			}
			output.write(buffer, 0, count);
			remaining -= count;
		}
	}

	private static boolean isSupportedMediaType(String contentType) {
		if (contentType == null) {
			return false;
		}
		String normalizedType = contentType.toLowerCase(Locale.ROOT);
		return normalizedType.startsWith("image/") || normalizedType.startsWith("video/mp4");
	}

	private static List<InetAddress> resolveValidatedAddresses(
			URI uri, AddressResolver addressResolver, Predicate<InetAddress> publicAddressPredicate) throws IOException {
		String scheme = uri.getScheme();
		String host = hostName(uri);
		int requestedPort = uri.getPort();
		if (!uri.isAbsolute() || !("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))
				|| host == null || uri.getUserInfo() != null || requestedPort == 0 || requestedPort > 65_535) {
			throw new IOException("Only public HTTP(S) media URLs are supported.");
		}
		InetAddress[] addresses = addressResolver.resolve(host);
		if (addresses == null || addresses.length == 0) {
			throw new IOException("Media URL did not resolve to an address.");
		}
		List<InetAddress> publicAddresses = new ArrayList<>(addresses.length);
		for (InetAddress address : addresses) {
			if (!publicAddressPredicate.test(address)) {
				throw new IOException("Private or reserved network image URLs are not supported.");
			}
			publicAddresses.add(address);
		}
		return publicAddresses;
	}

	static boolean isPublicAddress(InetAddress address) {
		if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
				|| address.isSiteLocalAddress() || address.isMulticastAddress()) {
			return false;
		}
		byte[] bytes = address.getAddress();
		if (bytes.length == 4) {
			return isPublicIpv4(bytes);
		}
		if (isIpv4MappedAddress(bytes)) {
			return isPublicIpv4(new byte[]{bytes[12], bytes[13], bytes[14], bytes[15]});
		}
		if (hasZeroPrefix(bytes, 12) || (bytes[0] & 0xe0) != 0x20) {
			return false;
		}
		int thirdByte = bytes[2] & 0xff;
		int fourthByte = bytes[3] & 0xff;
		return !(bytes[0] == 0x20 && bytes[1] == 0x01 && thirdByte <= 1
				|| bytes[0] == 0x20 && bytes[1] == 0x01 && thirdByte == 0x0d && fourthByte == 0xb8
				|| bytes[0] == 0x20 && bytes[1] == 0x02
				|| bytes[0] == 0x3f && (bytes[1] & 0xf0) == 0xf0
				|| bytes[0] == 0x00 && bytes[1] == 0x64 && bytes[2] == (byte) 0xff && bytes[3] == (byte) 0x9b);
	}

	private static boolean isPublicIpv4(byte[] bytes) {
		int first = bytes[0] & 0xff;
		int second = bytes[1] & 0xff;
		int third = bytes[2] & 0xff;
		return first != 0 && first < 224
				&& !(first == 100 && second >= 64 && second <= 127)
				&& !(first == 192 && second == 0 && third == 0)
				&& !(first == 192 && second == 0 && third == 2)
				&& !(first == 192 && second == 88 && third == 99)
				&& !(first == 198 && (second == 18 || second == 19))
				&& !(first == 198 && second == 51 && third == 100)
				&& !(first == 203 && second == 0 && third == 113);
	}

	private static boolean isIpv4MappedAddress(byte[] bytes) {
		if (bytes.length != 16) {
			return false;
		}
		for (int index = 0; index < 10; index++) {
			if (bytes[index] != 0) {
				return false;
			}
		}
		return bytes[10] == (byte) 0xff && bytes[11] == (byte) 0xff;
	}

	private static boolean hasZeroPrefix(byte[] bytes, int length) {
		for (int index = 0; index < length; index++) {
			if (bytes[index] != 0) {
				return false;
			}
		}
		return true;
	}

	private static String hostName(URI uri) {
		String host = uri.getHost();
		if (host != null && host.startsWith("[") && host.endsWith("]")) {
			return host.substring(1, host.length() - 1);
		}
		return host;
	}

	private static boolean isIpLiteral(String host) {
		return host.indexOf(':') >= 0 || host.matches("[0-9.]+");
	}

	private static int port(URI uri) {
		if (uri.getPort() >= 0) {
			return uri.getPort();
		}
		return uri.getScheme().equalsIgnoreCase("https") ? 443 : 80;
	}

	/** Host-name resolution boundary used by the pinned HTTP client. */
	@FunctionalInterface
	interface AddressResolver {
		/**
		 * Resolves a host name to its IP addresses.
		 *
		 * @param host host name to resolve
		 * @return resolved addresses, or an empty array when the host has no address records
		 * @throws IOException if name resolution fails
		 */
		InetAddress[] resolve(String host) throws IOException;
	}
}