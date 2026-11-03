package fi.mstahv.sensorhub.account;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.stereotype.Component;

import com.vaadin.flow.server.VaadinServletRequest;
import com.vaadin.flow.server.VaadinServletResponse;
import com.vaadin.flow.spring.security.AuthenticationContext;

/**
 * Who is signed in to the session the current request belongs to.
 *
 * <h2>Signed in means a passkey was presented</h2>
 *
 * <p>{@link #get()} is empty unless the session carries
 * {@link AccountUserDetails#PASSKEY}. That excludes exactly one other kind of
 * authenticated session: a sign-up in progress, which has to be authenticated
 * for Spring Security to accept the new passkey (see {@link #beginSignUp}) but
 * has proved nothing yet. Everything that asks "who is this?" asks here, so it
 * cannot forget the distinction.
 *
 * <p>Since every signed-in session has presented a passkey, it is also what the
 * Strong access level asks for — for as long as the HTTP session lives, with no
 * remember-me to outlive it.
 */
@Component
public class CurrentAccount {

    private final AuthenticationContext authentication;
    private final Accounts accounts;
    private final AccountUserDetails details;
    private final HttpSessionSecurityContextRepository sessions = new HttpSessionSecurityContextRepository();

    CurrentAccount(AuthenticationContext authentication, Accounts accounts,
                   AccountUserDetails details) {
        this.authentication = authentication;
        this.accounts = accounts;
        this.details = details;
    }

    /** The signed-in account, or empty for an anonymous session. */
    public Optional<UserAccount> get() {
        if (!signedIn()) {
            return Optional.empty();
        }
        return authentication.getPrincipalName().flatMap(accounts::find);
    }

    /** The signed-in account's id, or empty. */
    public Optional<Long> id() {
        return get().map(UserAccount::getId);
    }

    /** Whether a passkey has been presented in this session. */
    public boolean signedIn() {
        return authentication.isAuthenticated()
                && authentication.hasAuthority(AccountUserDetails.PASSKEY);
    }

    public boolean isAdministrator() {
        return signedIn() && authentication.hasAuthority(AccountUserDetails.ROLE_ADMIN);
    }

    /**
     * Authenticates the session as a freshly reserved account, without the
     * passkey mark, so that Spring Security will accept the account's first
     * passkey. {@link #completeSignUp} adds the mark when the passkey is stored;
     * a sign-up that fails in between is ended with {@link #signOut}.
     *
     * <p>The session gets a new identifier, as it does on any sign-in: an
     * identifier somebody planted before this moment must not become an
     * authenticated one.
     */
    public void beginSignUp(UserAccount account) {
        changeSessionId();
        save(UsernamePasswordAuthenticationToken.authenticated(account.getUsername(), null,
                List.of(new SimpleGrantedAuthority("ROLE_USER"))));
    }

    /** The account's first passkey is stored: the session is now signed in. */
    public void completeSignUp(UserAccount account) {
        save(UsernamePasswordAuthenticationToken.authenticated(account.getUsername(), null,
                details.authoritiesOf(account.getUsername())));
    }

    /** A sign-up whose passkey never arrived: the session is anonymous again. */
    public void cancelSignUp() {
        SecurityContextHolder.getContextHolderStrategy().clearContext();
        VaadinServletRequest request = VaadinServletRequest.getCurrent();
        VaadinServletResponse response = VaadinServletResponse.getCurrent();
        if (request != null && response != null) {
            sessions.saveContext(SecurityContextHolder.getContextHolderStrategy().createEmptyContext(),
                    request.getHttpServletRequest(), response.getHttpServletResponse());
        }
    }

    /**
     * Ends the session's sign-in and, through Vaadin, the session itself; the
     * browser is sent to the front page.
     */
    public void signOut() {
        authentication.logout();
    }

    private static void changeSessionId() {
        VaadinServletRequest request = VaadinServletRequest.getCurrent();
        if (request != null && request.getHttpServletRequest().getSession(false) != null) {
            request.getHttpServletRequest().changeSessionId();
        }
    }

    private void save(Authentication token) {
        SecurityContextHolderStrategy strategy = SecurityContextHolder.getContextHolderStrategy();
        SecurityContext context = strategy.createEmptyContext();
        context.setAuthentication(token);
        strategy.setContext(context);
        VaadinServletRequest request = VaadinServletRequest.getCurrent();
        VaadinServletResponse response = VaadinServletResponse.getCurrent();
        if (request == null || response == null) {
            throw new IllegalStateException("Signing in needs an HTTP request to store the session in");
        }
        sessions.saveContext(context, request.getHttpServletRequest(), response.getHttpServletResponse());
    }

    /** For tests and diagnostics: the authorities of the current session. */
    Collection<? extends GrantedAuthority> authorities() {
        return authentication.getGrantedAuthorities();
    }
}
