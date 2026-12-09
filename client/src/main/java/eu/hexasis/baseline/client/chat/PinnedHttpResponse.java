package eu.hexasis.baseline.client.chat;

record PinnedHttpResponse(int statusCode, String contentType, long contentLength, String location, byte[] body) {
}