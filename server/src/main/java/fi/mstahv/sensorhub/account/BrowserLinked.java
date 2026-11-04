package fi.mstahv.sensorhub.account;

/**
 * A browser is the account's: it has just joined — signed up on, signed in on
 * for the first time, or brought in with a code — or, with {@code joined}
 * false, it was recognised again as already being the account's, which happens
 * on every page a signed-in browser opens.
 *
 * <p>Published inside the linking transaction, so a listener's writes commit or
 * roll back with the link, and are done before the page reads its list.
 */
public record BrowserLinked(Long accountId, String clientId, boolean joined) {
}
