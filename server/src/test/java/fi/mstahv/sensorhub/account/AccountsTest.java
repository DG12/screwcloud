package fi.mstahv.sensorhub.account;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;

import jakarta.validation.ConstraintViolationException;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.security.web.webauthn.api.AuthenticatorTransport;
import org.springframework.security.web.webauthn.api.Bytes;
import org.springframework.security.web.webauthn.api.ImmutableCredentialRecord;
import org.springframework.security.web.webauthn.api.ImmutablePublicKeyCose;
import org.springframework.security.web.webauthn.api.PublicKeyCredentialType;

import fi.mstahv.sensorhub.DatabaseTest;
import fi.mstahv.sensorhub.TestDatabase;

@DatabaseTest
@Import({TestDatabase.class, Accounts.class, OneTimeCodes.class, PasskeyCredentials.class,
        PasskeyUserEntities.class})
class AccountsTest {

    @Autowired
    private Accounts accounts;

    @Autowired
    private PasskeyCredentials credentials;

    @Autowired
    private PasskeyUserEntities userEntities;

    @Autowired
    private UserAccountRepository repository;

    @Autowired
    private OneTimeCodeRepository codeRepository;

    @Autowired
    private OneTimeCodes codes;

    @Test
    void aUsernameIsKeptLowerCaseSoTwoSpellingsAreOneAccount() {
        addPasskey(accounts.reserve("Matti"), 42);

        assertThrows(Accounts.UsernameTaken.class, () -> accounts.reserve("MATTI"));
        assertTrue(accounts.find("mAtTi").isPresent());
    }

    @Test
    void aUsernameOutsideTheRulesIsRefused() {
        assertThrows(ConstraintViolationException.class, () -> accounts.reserve("ab"));
        assertThrows(ConstraintViolationException.class, () -> accounts.reserve("mökki"));
        assertThrows(ConstraintViolationException.class, () -> accounts.reserve("with space"));
    }

    @Test
    void anAbandonedSignUpGivesItsNameBack() {
        UserAccount started = accounts.reserve("cottage");

        accounts.abandon("cottage");

        assertTrue(accounts.find("cottage").isEmpty());
        assertFalse(repository.existsById(started.getId()));
    }

    @Test
    void anAccountWithAPasskeyCannotBeAbandoned() {
        UserAccount account = accounts.reserve("cottage");
        addPasskey(account, 1);

        accounts.abandon("cottage");

        assertTrue(accounts.find("cottage").isPresent());
    }

    @Test
    void aFreshSignUpWithoutAPasskeyStillHoldsItsName() {
        // Somebody is looking for their phone; the name is not up for grabs yet.
        accounts.reserve("cottage");

        assertThrows(Accounts.UsernameTaken.class, () -> accounts.reserve("cottage"));
    }

    @Test
    void theLastPasskeyCannotBeRemoved() {
        UserAccount account = accounts.reserve("cottage");
        addPasskey(account, 1);
        Long only = accounts.passkeysOf(account.getId()).getFirst().id();

        assertFalse(accounts.removePasskey(account.getId(), only));
        assertEquals(1, accounts.passkeysOf(account.getId()).size());
    }

    @Test
    void oneOfSeveralPasskeysCanBeRemoved() {
        UserAccount account = accounts.reserve("cottage");
        addPasskey(account, 1);
        addPasskey(account, 2);
        Long first = accounts.passkeysOf(account.getId()).getFirst().id();

        assertTrue(accounts.removePasskey(account.getId(), first));
        assertEquals(1, accounts.passkeysOf(account.getId()).size());
    }

    @Test
    void somebodyElsesPasskeyCannotBeRemoved() {
        UserAccount mine = accounts.reserve("mine");
        addPasskey(mine, 1);
        addPasskey(mine, 2);
        UserAccount theirs = accounts.reserve("theirs");
        addPasskey(theirs, 3);
        addPasskey(theirs, 4);
        Long theirPasskey = accounts.passkeysOf(theirs.getId()).getFirst().id();

        assertFalse(accounts.removePasskey(mine.getId(), theirPasskey));
        assertEquals(2, accounts.passkeysOf(theirs.getId()).size());
    }

    @Test
    void aBrowserBelongsToOneAccountAndSigningInElsewhereMovesIt() {
        UserAccount first = accounts.reserve("first");
        UserAccount second = accounts.reserve("second");

        accounts.link(first.getId(), "browser");
        accounts.link(second.getId(), "browser");

        assertEquals(second.getId(), accounts.accountOf("browser").orElseThrow());
        assertTrue(accounts.browsersOf(first.getId()).isEmpty());
    }

    @Test
    void aLinkCodeJoinsTheBrowserThatTypesItOnce() {
        UserAccount account = accounts.reserve("cottage");
        String code = accounts.issueLinkCode(account.getId());

        assertTrue(accounts.redeemLinkCode(code, "new-browser").isPresent());
        assertEquals(account.getId(), accounts.accountOf("new-browser").orElseThrow());
        assertTrue(accounts.redeemLinkCode(code, "another-browser").isEmpty(), "works once");
        assertTrue(accounts.accountOf("another-browser").isEmpty());
    }

    @Test
    void aLinkCodeIsForgivingAboutHowItIsTyped() {
        UserAccount account = accounts.reserve("cottage");
        String code = accounts.issueLinkCode(account.getId());
        String typed = code.substring(0, 4).toLowerCase() + " " + code.substring(4);

        assertTrue(accounts.redeemLinkCode(typed, "browser").isPresent());
    }

    @Test
    void theCodeItselfIsNotStored() {
        UserAccount account = accounts.reserve("cottage");
        String code = accounts.issueLinkCode(account.getId());

        // Only its hash: a copy of the database holds nothing that can be typed.
        assertTrue(repository.findAll().stream().noneMatch(a -> a.getUsername().contains(code)));
        assertEquals(64, OneTimeCodes.hash(code).length());
    }

    @Test
    void passkeysAreFoundByTheIdentifierWebAuthnKnowsTheAccountBy() {
        UserAccount account = accounts.reserve("cottage");
        addPasskey(account, 7);

        var entity = userEntities.findByUsername("cottage");
        assertEquals(1, credentials.findByUserId(entity.getId()).size());
        assertEquals("cottage", userEntities.findById(entity.getId()).getName());
    }

    /*
       What Spring Security does when a passkey is registered: mints the account's
       WebAuthn identifier if it has none, then stores the credential.
    */
    private void addPasskey(UserAccount account, int seed) {
        if (account.getWebauthnId() == null) {
            userEntities.save(org.springframework.security.web.webauthn.api.ImmutablePublicKeyCredentialUserEntity
                    .builder()
                    .id(new Bytes(new byte[] {(byte) seed, 1, 2, 3}))
                    .name(account.getUsername())
                    .displayName(account.getUsername())
                    .build());
            repository.flush();
        }
        byte[] userId = repository.findById(account.getId()).orElseThrow().getWebauthnId();
        credentials.save(ImmutableCredentialRecord.builder()
                .credentialType(PublicKeyCredentialType.PUBLIC_KEY)
                .credentialId(new Bytes(new byte[] {(byte) seed, 9, 9}))
                .userEntityUserId(new Bytes(userId))
                .publicKey(new ImmutablePublicKeyCose(new byte[] {1, 2, 3}))
                .signatureCount(0)
                .uvInitialized(true)
                .backupEligible(false)
                .backupState(false)
                .transports(Set.of(AuthenticatorTransport.INTERNAL))
                .created(Instant.now())
                .lastUsed(Instant.now())
                .label("Test passkey " + seed)
                .build());
    }

    @Test
    void aCodeStopsWorkingWhenItsTimeIsUp() {
        UserAccount account = accounts.reserve("cottage");
        Instant issuedAt = Instant.parse("2026-11-03T10:00:00Z");
        String code = new OneTimeCodes(codeRepository, Clock.fixed(issuedAt, ZoneOffset.UTC))
                .issue(OneTimeCode.Purpose.LINK_BROWSER, account.getId(), null);

        var elevenMinutesLater = new OneTimeCodes(codeRepository,
                Clock.fixed(issuedAt.plus(Duration.ofMinutes(11)), ZoneOffset.UTC));

        assertTrue(elevenMinutesLater.redeem(OneTimeCode.Purpose.LINK_BROWSER, code).isEmpty());
    }

    @Test
    void aCodeOnlyWorksForWhatItWasIssuedFor() {
        UserAccount account = accounts.reserve("cottage");
        String code = accounts.issueLinkCode(account.getId());

        assertTrue(codes.redeem(OneTimeCode.Purpose.HANDOVER, code).isEmpty());
    }

    @Test
    void codesAreLongerWhenTheyLiveLonger() {
        assertEquals(List.of(8, 10, 10), List.of(
                OneTimeCodes.length(OneTimeCode.Purpose.LINK_BROWSER),
                OneTimeCodes.length(OneTimeCode.Purpose.SHARE),
                OneTimeCodes.length(OneTimeCode.Purpose.HANDOVER)));
    }
}
