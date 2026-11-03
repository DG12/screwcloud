package fi.mstahv.sensorhub.ui;

import java.util.List;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;

import com.vaadin.flow.component.UI;

import fi.mstahv.sensorhub.account.AccountUserDetails;

/**
 * Puts a browserless window's session in the state a passkey sign-in leaves it in.
 *
 * <p>The ceremony itself needs a browser and an authenticator, so a test skips to
 * its outcome: the security context stored in the HTTP session, which is where
 * Vaadin's context holder strategy reads it from.
 */
final class SignedIn {

    private SignedIn() {
    }

    static void as(UI ui, String username, String... extraAuthorities) {
        var authorities = new java.util.ArrayList<SimpleGrantedAuthority>(List.of(
                new SimpleGrantedAuthority("ROLE_USER"),
                new SimpleGrantedAuthority(AccountUserDetails.PASSKEY)));
        for (String extra : extraAuthorities) {
            authorities.add(new SimpleGrantedAuthority(extra));
        }
        ui.getSession().getSession().setAttribute(
                HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,
                new SecurityContextImpl(UsernamePasswordAuthenticationToken.authenticated(
                        username, null, authorities)));
    }

    /** Authenticated, but without the passkey mark: a sign-up still in progress. */
    static void midSignUp(UI ui, String username) {
        ui.getSession().getSession().setAttribute(
                HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,
                new SecurityContextImpl(UsernamePasswordAuthenticationToken.authenticated(
                        username, null, List.of(new SimpleGrantedAuthority("ROLE_USER")))));
    }
}
