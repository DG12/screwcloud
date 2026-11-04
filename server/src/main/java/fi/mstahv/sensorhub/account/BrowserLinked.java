package fi.mstahv.sensorhub.account;

/**
 * A browser has just become an account's — signed up on, signed in on for the
 * first time, or joined with a code. Not published when a browser that already
 * belonged to the account signs in again.
 *
 * <p>Published inside the linking transaction, so a listener's writes commit or
 * roll back with the link.
 */
public record BrowserLinked(Long accountId, String clientId) {
}
