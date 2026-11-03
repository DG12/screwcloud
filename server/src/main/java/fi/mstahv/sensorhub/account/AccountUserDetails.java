package fi.mstahv.sensorhub.account;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import fi.mstahv.sensorhub.validation.UsernameValidator;

/**
 * What Spring Security knows of an account once a passkey has proved it.
 *
 * <h2>The authorities</h2>
 *
 * <ul>
 * <li>{@value #PASSKEY} — a passkey was presented in this session. Every
 * authentication that comes through here comes from a passkey, because nothing
 * else can succeed (below), so it is granted unconditionally. It is the mark
 * the Strong access level looks for, and the mark {@link CurrentAccount} uses
 * to tell a signed-in session from a sign-up still in progress.
 * <li>{@code ROLE_ADMIN} — the username is listed in
 * {@code sensorhub.admin.usernames}. Administrators are configured rather than
 * stored, so that granting the role needs access to the server, not just to an
 * account that already has it.
 * </ul>
 *
 * <h2>There are no passwords</h2>
 *
 * <p>Vaadin's security configurer switches on form login with the login view, so
 * a POST with a username and a password is something this server answers. The
 * password given here is a bcrypt marker that no input hashes to — not an empty
 * string, which only fails because no encoder is mapped to it, a reason that a
 * later change to the encoder configuration could remove.
 */
@Service
public class AccountUserDetails implements UserDetailsService {

    public static final String PASSKEY = "PASSKEY";
    public static final String ROLE_ADMIN = "ROLE_ADMIN";

    /** A bcrypt "hash" that is not one: {@code matches} is false for every input. */
    private static final String NO_PASSWORD = "{bcrypt}no-password";

    private final UserAccountRepository accounts;
    private final Set<String> administrators;

    AccountUserDetails(UserAccountRepository accounts,
                       @Value("${sensorhub.admin.usernames:}") Set<String> administrators) {
        this.accounts = accounts;
        this.administrators = administrators.stream()
                .filter(name -> !name.isBlank())
                .map(UsernameValidator::normalise)
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
    }

    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        UserAccount account = accounts.findByUsername(UsernameValidator.normalise(username))
                .orElseThrow(() -> new UsernameNotFoundException("No account " + username));
        return User.withUsername(account.getUsername())
                .password(NO_PASSWORD)
                .authorities(authoritiesOf(account.getUsername()))
                .build();
    }

    /** What a passkey-authenticated session of this username carries. */
    List<GrantedAuthority> authoritiesOf(String username) {
        List<GrantedAuthority> authorities = new ArrayList<>();
        authorities.add(new SimpleGrantedAuthority("ROLE_USER"));
        authorities.add(new SimpleGrantedAuthority(PASSKEY));
        if (isAdministrator(username)) {
            authorities.add(new SimpleGrantedAuthority(ROLE_ADMIN));
        }
        return authorities;
    }

    public boolean isAdministrator(String username) {
        return username != null && administrators.contains(UsernameValidator.normalise(username));
    }
}
