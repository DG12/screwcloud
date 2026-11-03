package fi.mstahv.sensorhub.account;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AuthorizeHttpRequestsConfigurer;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.security.web.SecurityFilterChain;

import com.vaadin.flow.spring.security.VaadinAwareSecurityContextHolderStrategy;
import com.vaadin.flow.spring.security.VaadinSecurityConfigurer;

import fi.mstahv.sensorhub.ui.SignInView;

/**
 * Spring Security, configured so that nothing changes for anyone who does not
 * sign in.
 *
 * <h2>Everything is anonymous unless a view says otherwise</h2>
 *
 * <p>Signing in is optional (see {@code user-authentication.md}): the device
 * list, a device's page and the firmware page work without an account exactly
 * as they did before this class existed. So every HTTP request is permitted, and
 * the decision is made where it means something — per view, by Vaadin's
 * navigation access control, which denies a view that carries no annotation.
 * Every view therefore says {@code @AnonymousAllowed} or {@code @PermitAll} out
 * loud, and a new one that forgets is refused rather than quietly public.
 *
 * <p>What a signed-in user may see of a <em>device</em> is not decided here at
 * all: it depends on the device's access level and on whose it is, which no URL
 * pattern knows. That is {@code DeviceAccess}.
 *
 * <h2>Passkeys only</h2>
 *
 * <p>Spring Security serves the WebAuthn ceremonies' endpoints itself, and the
 * browser half is {@link WebAuthnJs}. There are no passwords: the login view's
 * form login, which Vaadin's configurer switches on, has nothing it could ever
 * match — see {@link AccountUserDetails}.
 */
@EnableWebSecurity
@Configuration
public class SecurityConfiguration {

    /**
     * @param relyingPartyId the passkeys' scope: the server's host name, without
     *        scheme or port. A passkey made for one host is useless on another,
     *        so a self-hosted server has its own
     * @param allowedOrigins where the WebAuthn ceremonies may be started from, as
     *        full origins with scheme and port
     */
    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http,
            @Value("${sensorhub.webauthn.rp-id}") String relyingPartyId,
            @Value("${sensorhub.webauthn.allowed-origins}") String[] allowedOrigins) {

        http.authorizeHttpRequests(auth -> auth
                // Adding a passkey to an account needs the account to be signed in.
                .requestMatchers("/webauthn/register/**").authenticated());

        http.webAuthn(webAuthn -> webAuthn
                .rpId(relyingPartyId)
                .rpName("ScrewCloud")
                .allowedOrigins(allowedOrigins)
                // The account view registers passkeys; Spring's own page is not wanted.
                .disableDefaultRegistrationPage(true));

        http.with(VaadinSecurityConfigurer.vaadin(), vaadin -> vaadin
                .loginView(SignInView.class)
                /*
                   Every request: the images, the stylesheets, the pages. The
                   views decide for themselves — see the class notes.
                */
                .anyRequest(AuthorizeHttpRequestsConfigurer.AuthorizedUrl::permitAll));

        return http.build();
    }

    /**
     * Spring Security's WebAuthn filters take the global
     * {@link SecurityContextHolderStrategy} when they are created, rather than
     * the one configured for {@link HttpSecurity}. Vaadin installs its own as the
     * global one only after the filter chain is built, so without this the
     * registration endpoint would not see the signed-in user and answer 400.
     * Setting it here, when this bean is created, is early enough.
     */
    @Bean
    static SecurityContextHolderStrategy vaadinAwareSecurityContextHolderStrategy() {
        var strategy = new VaadinAwareSecurityContextHolderStrategy();
        SecurityContextHolder.setContextHolderStrategy(strategy);
        return strategy;
    }
}
