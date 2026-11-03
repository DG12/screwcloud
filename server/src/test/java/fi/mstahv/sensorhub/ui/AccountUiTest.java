package fi.mstahv.sensorhub.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.vaadin.browserless.BrowserlessUIContext;
import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.textfield.TextField;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import fi.mstahv.sensorhub.account.Accounts;
import fi.mstahv.sensorhub.account.UserAccount;

/**
 * Signing in is optional, and the pages say so; an account's own page is for the
 * account alone.
 */
@UiTest
class AccountUiTest {

    @Autowired
    private Accounts accounts;

    @Test
    void theFrontPageOffersAnAccountWithoutAskingForOne(@Autowired BrowserlessUIContext ui) {
        ui.navigate(DeviceListView.class);
        Browser.answerAsFirstVisit(ui.getUI());

        String text = textOf(ui.getCurrentView());
        assertTrue(text.contains("No account needed"), text);
        assertTrue(text.contains("Sign in or create an account"), text);
    }

    @Test
    void theAccountPageSendsAnAnonymousVisitorToSignIn(@Autowired BrowserlessUIContext ui) {
        ui.getUI().navigate("account");

        assertInstanceOf(SignInView.class, ui.getCurrentView());
    }

    @Test
    void aSignUpStillWaitingForItsPasskeyIsNotSignedIn(@Autowired BrowserlessUIContext ui) {
        accounts.reserve("halfway");
        SignedIn.midSignUp(ui.getUI(), "halfway");

        ui.getUI().navigate("account");

        assertInstanceOf(SignInView.class, ui.getCurrentView());
    }

    @Test
    void aSignedInAccountSeesItsOwnPage(@Autowired BrowserlessUIContext ui) {
        accounts.reserve("cottage");
        SignedIn.as(ui.getUI(), "cottage");

        ui.getUI().navigate("account");
        Browser.answerAsFirstVisit(ui.getUI());

        assertInstanceOf(AccountView.class, ui.getCurrentView());
        assertTrue(textOf(ui.getCurrentView()).contains("Signed in as cottage"));
    }

    @Test
    void signingInMakesTheBrowserTheAccounts(@Autowired BrowserlessUIContext ui) {
        UserAccount account = accounts.reserve("cottage");
        SignedIn.as(ui.getUI(), "cottage");

        ui.navigate(DeviceListView.class);
        Browser.answerStorageWith(ui.getUI(), "browser-of-cottage");

        assertEquals(account.getId(), accounts.accountOf("browser-of-cottage").orElseThrow());
        assertTrue(textOf(ui.getCurrentView()).contains("Signed in as cottage"));
    }

    @Test
    void aCodeJoinsTheBrowserWithoutSigningItIn(@Autowired BrowserlessUIContext ui) {
        UserAccount account = accounts.reserve("cottage");
        String code = accounts.issueLinkCode(account.getId());

        ui.navigate(SignInView.class);
        Browser.answerStorageWith(ui.getUI(), "browser-with-code");
        TextField field = Slots.deepFindAll(ui.getCurrentView(), TextField.class).stream()
                .filter(candidate -> "Code".equals(candidate.getLabel()))
                .findFirst().orElseThrow();
        field.setValue(code);
        Slots.deepFindAll(ui.getCurrentView(), Button.class).stream()
                .filter(button -> "Join this browser".equals(button.getText()))
                .findFirst().orElseThrow().click();

        assertEquals(account.getId(), accounts.accountOf("browser-with-code").orElseThrow());

        ui.navigate(DeviceListView.class);
        Browser.answerStorageWith(ui.getUI(), "browser-with-code");
        String text = textOf(ui.getCurrentView());
        assertTrue(text.contains("belongs to cottage, without being signed in"), text);
    }

    @Test
    void onlyAPathOnThisSiteIsFollowedAfterSigningIn() {
        assertTrue(SignInView.isLocalPath("device/AB2C"));
        assertTrue(SignInView.isLocalPath("account"));
        assertFalse(SignInView.isLocalPath("//evil.example"));
        assertFalse(SignInView.isLocalPath("https://evil.example"));
        assertFalse(SignInView.isLocalPath("/absolute"));
        assertFalse(SignInView.isLocalPath("device/../../x"));
    }

    @Test
    void aCodeIsShownInGroupsOfFour() {
        assertEquals("ABCD EFGH", AccountView.group("ABCDEFGH"));
        assertEquals("ABCD EFGH JK", AccountView.group("ABCDEFGHJK"));
    }

    private static String textOf(Object view) {
        return ((Component) view).getElement().getTextRecursively();
    }
}
