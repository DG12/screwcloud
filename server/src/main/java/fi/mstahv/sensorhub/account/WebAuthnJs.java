package fi.mstahv.sensorhub.account;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;

import org.springframework.security.web.csrf.CsrfToken;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.server.VaadinServletRequest;

/**
 * The browser side of the passkey ceremonies, for Java.
 *
 * <p>The script ({@code webauthn.js}) talks straight to the endpoints Spring
 * Security serves, so all the logic that matters stays there. All this adds is
 * the CSRF token, so those endpoints keep their protection rather than being
 * excluded from it.
 *
 * <p>Both calls answer with a future that fails when the browser or the server
 * says no — which includes the reader pressing Cancel on the system dialog, the
 * most common way for either to end.
 */
public final class WebAuthnJs {

    private static final String SCRIPT = loadScript();

    private WebAuthnJs() {
    }

    /**
     * Asks the browser for a passkey of this site and signs the session in with
     * it. The page has to be reloaded afterwards to be rendered as signed in.
     */
    public static CompletableFuture<Void> authenticate(UI ui) {
        CsrfToken csrf = csrfToken();
        return ui.getPage().executeJs(SCRIPT + "return window.screwcloudWebAuthn.authenticate({[$0]: $1});",
                        csrf.getHeaderName(), csrf.getToken())
                .toCompletableFuture(Void.class);
    }

    /**
     * Creates a passkey for the signed-in account and stores it on the server.
     *
     * @param label what the account page will call it
     */
    public static CompletableFuture<Void> register(UI ui, String label) {
        CsrfToken csrf = csrfToken();
        return ui.getPage().executeJs(SCRIPT + "return window.screwcloudWebAuthn.register({[$0]: $1}, $2);",
                        csrf.getHeaderName(), csrf.getToken(), label)
                .toCompletableFuture(Void.class);
    }

    private static CsrfToken csrfToken() {
        /*
           Spring Security's CsrfFilter puts the token on every request, Vaadin's
           own included even though those are exempt from the check — so it is
           there during any server round trip a click causes.
        */
        VaadinServletRequest request = VaadinServletRequest.getCurrent();
        if (request == null || !(request.getAttribute(CsrfToken.class.getName()) instanceof CsrfToken token)) {
            throw new IllegalStateException("No CSRF token on this request");
        }
        return token;
    }

    private static String loadScript() {
        try (InputStream in = WebAuthnJs.class.getResourceAsStream("webauthn.js")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
