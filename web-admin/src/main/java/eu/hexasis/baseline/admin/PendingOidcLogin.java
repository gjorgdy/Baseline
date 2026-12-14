package eu.hexasis.baseline.admin;

record PendingOidcLogin(String nonce, String codeVerifier, long expiresAtMillis) {
}