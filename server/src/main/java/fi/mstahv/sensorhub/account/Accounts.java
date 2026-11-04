package fi.mstahv.sensorhub.account;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.NotBlank;

import fi.mstahv.sensorhub.account.OneTimeCode.Purpose;
import fi.mstahv.sensorhub.validation.Username;
import fi.mstahv.sensorhub.validation.UsernameValidator;

/**
 * Accounts and the browsers that belong to them.
 *
 * <p>An account is created by registering its first passkey, which happens in
 * two steps the browser runs in between: the row is made first, because Spring
 * Security asks for the account by name while the passkey is being created, and
 * the passkey is stored when the browser hands it over. A sign-up abandoned
 * between the two leaves an account without a passkey, which nobody can ever
 * sign in to — so such a row does not hold its name: see {@link #reserve}.
 */
@Service
@Validated
public class Accounts {

    /**
     * How long an account without a passkey keeps its name. Long enough for
     * somebody to find their phone; short enough that a sign-up abandoned
     * yesterday does not keep a name from the next person who wants it.
     */
    static final Duration UNFINISHED_SIGN_UP = Duration.ofHours(1);

    private final UserAccountRepository accounts;
    private final PasskeyRepository passkeys;
    private final AccountClientRepository clients;
    private final OneTimeCodes codes;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    @Autowired
    Accounts(UserAccountRepository accounts, PasskeyRepository passkeys,
             AccountClientRepository clients, OneTimeCodes codes, ApplicationEventPublisher events) {
        this(accounts, passkeys, clients, codes, events, Clock.systemUTC());
    }

    Accounts(UserAccountRepository accounts, PasskeyRepository passkeys,
             AccountClientRepository clients, OneTimeCodes codes, ApplicationEventPublisher events,
             Clock clock) {
        this.accounts = accounts;
        this.passkeys = passkeys;
        this.clients = clients;
        this.codes = codes;
        this.events = events;
        this.clock = clock;
    }

    /** Thrown when a username is already somebody's. */
    public static class UsernameTaken extends RuntimeException {
        public UsernameTaken(String username) {
            super("The username " + username + " is taken");
        }
    }

    /**
     * Makes the account a passkey is about to be registered for.
     *
     * <p>A name held by a sign-up that never got as far as a passkey, and is
     * older than {@link #UNFINISHED_SIGN_UP}, is taken over rather than refused.
     *
     * @throws UsernameTaken if the name belongs to an account that is in use
     */
    @Transactional
    public UserAccount reserve(@NotBlank @Username String username) {
        String normalised = UsernameValidator.normalise(username);
        Optional<UserAccount> existing = accounts.findByUsername(normalised);
        if (existing.isPresent()) {
            UserAccount holder = existing.get();
            boolean abandoned = passkeys.countByAccountId(holder.getId()) == 0
                    && holder.getCreatedAt().isBefore(clock.instant().minus(UNFINISHED_SIGN_UP));
            if (!abandoned) {
                throw new UsernameTaken(normalised);
            }
            accounts.delete(holder);
            accounts.flush();
        }
        return accounts.save(new UserAccount(normalised, clock.instant()));
    }

    /**
     * Undoes {@link #reserve} for a sign-up whose passkey never arrived. Only an
     * account with no passkey is removed, so this cannot be used on one in use.
     */
    @Transactional
    public void abandon(String username) {
        accounts.findByUsername(UsernameValidator.normalise(username))
                .filter(account -> passkeys.countByAccountId(account.getId()) == 0)
                .ifPresent(accounts::delete);
    }

    @Transactional(readOnly = true)
    public Optional<UserAccount> find(String username) {
        return username == null ? Optional.empty()
                : accounts.findByUsername(UsernameValidator.normalise(username));
    }

    @Transactional(readOnly = true)
    public Optional<UserAccount> find(Long accountId) {
        return accountId == null ? Optional.empty() : accounts.findById(accountId);
    }

    /** Whether the account has a passkey, i.e. whether anybody can sign in to it. */
    @Transactional(readOnly = true)
    public boolean hasPasskey(Long accountId) {
        return passkeys.countByAccountId(accountId) > 0;
    }

    /** The account's passkeys, oldest first, for the account page. */
    @Transactional(readOnly = true)
    public List<PasskeyInfo> passkeysOf(Long accountId) {
        return passkeys.findByAccountIdOrderByCreatedAsc(accountId).stream()
                .map(passkey -> new PasskeyInfo(passkey.getId(), passkey.getLabel(),
                        passkey.getCreated(), passkey.getLastUsed()))
                .toList();
    }

    /** What the account page shows of a passkey: nothing that is a key. */
    public record PasskeyInfo(Long id, String label, Instant created, Instant lastUsed) {
    }

    /**
     * Removes one of the account's passkeys — but never the last one, which
     * would leave an account nobody can sign in to and devices nobody can
     * rebuild.
     *
     * @return whether it was removed
     */
    @Transactional
    public boolean removePasskey(Long accountId, Long passkeyId) {
        if (passkeys.countByAccountId(accountId) <= 1) {
            return false;
        }
        return passkeys.findById(passkeyId)
                .filter(passkey -> passkey.getAccountIdForCheck().equals(accountId))
                .map(passkey -> {
                    passkeys.delete(passkey);
                    return true;
                })
                .orElse(false);
    }

    /**
     * Makes a browser the account's. A browser belongs to one account at most,
     * so one that belonged to another is moved. Every call is announced with
     * {@link BrowserLinked} — whether the browser is new to the account or
     * recognised again — which is how its device list is kept the account's.
     */
    @Transactional
    public void link(Long accountId, String clientId) {
        if (clientId == null || clientId.isBlank()) {
            return;
        }
        Instant now = clock.instant();
        clients.findByClientId(clientId).ifPresentOrElse(
                existing -> {
                    boolean moved = !existing.getAccountId().equals(accountId);
                    if (moved) {
                        existing.moveTo(accountId, now);
                    }
                    events.publishEvent(new BrowserLinked(accountId, clientId, moved));
                },
                () -> {
                    clients.save(new AccountClient(accountId, clientId, now));
                    events.publishEvent(new BrowserLinked(accountId, clientId, true));
                });
    }

    /** Lets a browser go, from the account page. */
    @Transactional
    public void unlink(Long accountId, String clientId) {
        clients.findByClientId(clientId)
                .filter(link -> link.getAccountId().equals(accountId))
                .ifPresent(clients::delete);
    }

    /** The account a browser belongs to, if any. */
    @Transactional(readOnly = true)
    public Optional<Long> accountOf(String clientId) {
        return clientId == null ? Optional.empty()
                : clients.findByClientId(clientId).map(AccountClient::getAccountId);
    }

    /** The account's browsers, oldest link first. */
    @Transactional(readOnly = true)
    public List<AccountClient> browsersOf(Long accountId) {
        return clients.findByAccountIdOrderByLinkedAtAsc(accountId);
    }

    /** Every browser token belonging to any of these accounts. */
    @Transactional(readOnly = true)
    public List<String> clientIdsOf(Collection<Long> accountIds) {
        return accountIds.isEmpty() ? List.of() : clients.findClientIdsOfAccounts(accountIds);
    }

    /** A code that links another browser to the account; see {@link OneTimeCodes}. */
    @Transactional
    public String issueLinkCode(Long accountId) {
        return codes.issue(Purpose.LINK_BROWSER, accountId, null);
    }

    /**
     * Links the browser that typed a code to the account that issued it.
     *
     * @return the account, or empty for a code that does not work
     */
    @Transactional
    public Optional<UserAccount> redeemLinkCode(String code, String clientId) {
        return codes.redeem(Purpose.LINK_BROWSER, code)
                .flatMap(redeemed -> accounts.findById(redeemed.getAccountId()))
                .map(account -> {
                    link(account.getId(), clientId);
                    return account;
                });
    }

    /** Forgets browsers the retention sweep is forgetting. */
    @Transactional
    public void forgetBrowsers(Collection<String> clientIds) {
        if (!clientIds.isEmpty()) {
            clients.deleteByClientIdIn(clientIds);
        }
    }
}
