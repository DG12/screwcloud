package fi.mstahv.sensorhub.ui;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.spec.ECGenParameterSpec;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Set;

import org.springframework.security.web.webauthn.api.Bytes;
import org.springframework.security.web.webauthn.api.ImmutableCredentialRecord;
import org.springframework.security.web.webauthn.api.ImmutablePublicKeyCredentialUserEntity;
import org.springframework.security.web.webauthn.api.ImmutablePublicKeyCose;
import org.springframework.security.web.webauthn.api.PublicKeyCredentialType;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.internal.PendingJavaScriptInvocation;

import in.virit.passkeyreauth.StoredPasskey;
import tools.jackson.databind.node.JsonNodeFactory;

import fi.mstahv.sensorhub.account.PasskeyCredentials;
import fi.mstahv.sensorhub.account.PasskeyUserEntities;
import fi.mstahv.sensorhub.account.UserAccount;

/**
 * A passkey on a device that is not there: an ES256 key pair, and the answers
 * an authenticator would give with it.
 *
 * <p>The re-authentication asks the browser with one {@code executeJs} call. As
 * {@link Browser} does for localStorage, this completes that call with what a
 * real browser would return — a signed assertion over the server's own challenge
 * — so that everything after it, WebAuthn4J's verification included, runs as in
 * production. Nothing on the server side is stubbed.
 */
final class SoftwareAuthenticator {

    private static final Base64.Encoder BASE64URL = Base64.getUrlEncoder().withoutPadding();
    private static final byte USER_PRESENT = 0x01;
    private static final byte USER_VERIFIED = 0x04;

    private final KeyPair keys;
    private final byte[] credentialId = new byte[16];
    private final boolean verifiesUser;
    private byte[] userHandle;
    private int signatureCount;

    /** One that checks a fingerprint or a PIN, as a passkey on a phone does. */
    SoftwareAuthenticator() {
        this(true);
    }

    /** @param verifiesUser false for a security key that is only touched */
    SoftwareAuthenticator(boolean verifiesUser) {
        this.verifiesUser = verifiesUser;
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
            generator.initialize(new ECGenParameterSpec("secp256r1"));
            keys = generator.generateKeyPair();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
        new SecureRandom().nextBytes(credentialId);
    }

    /**
     * Stores the passkey for the account, as a completed registration would —
     * minting the account's WebAuthn identifier first if this is its first
     * passkey, as Spring Security does.
     */
    SoftwareAuthenticator registerFor(UserAccount account, PasskeyUserEntities userEntities,
                                      PasskeyCredentials credentials) {
        if (userEntities.findByUsername(account.getUsername()) == null) {
            userEntities.save(ImmutablePublicKeyCredentialUserEntity.builder()
                    .id(Bytes.random())
                    .name(account.getUsername())
                    .displayName(account.getUsername())
                    .build());
        }
        userHandle = userEntities.findByUsername(account.getUsername()).getId().getBytes();
        byte[] cose = StoredPasskey.fromX509(credentialId, keys.getPublic().getEncoded(), -7, 0)
                .publicKeyCose();
        credentials.save(ImmutableCredentialRecord.builder()
                .credentialType(PublicKeyCredentialType.PUBLIC_KEY)
                .credentialId(new Bytes(credentialId))
                .userEntityUserId(new Bytes(userHandle))
                .publicKey(new ImmutablePublicKeyCose(cose))
                .signatureCount(0)
                .uvInitialized(verifiesUser)
                .backupEligible(false)
                .backupState(false)
                .transports(Set.of())
                .created(Instant.now())
                .lastUsed(Instant.now())
                .label("software")
                .build());
        return this;
    }

    /**
     * Answers the passkey request the UI is waiting on, signing its challenge.
     *
     * @return how many requests were answered: one, unless nothing was asked
     */
    int answer(UI ui, String origin) {
        List<PendingJavaScriptInvocation> requests = requests(ui);
        for (PendingJavaScriptInvocation request : requests) {
            List<Object> parameters = request.getInvocation().getParameters();
            String challenge = (String) parameters.get(0);
            String rpId = (String) parameters.get(1);
            request.complete(JsonNodeFactory.instance.textNode(assertion(challenge, rpId, origin)));
        }
        return requests.size();
    }

    /** What the browser reports when the user closes its passkey prompt. */
    static int refuse(UI ui) {
        List<PendingJavaScriptInvocation> requests = requests(ui);
        requests.forEach(request -> request.completeExceptionally(
                JsonNodeFactory.instance.textNode("NotAllowedError")));
        return requests.size();
    }

    private static List<PendingJavaScriptInvocation> requests(UI ui) {
        return ui.getInternals().dumpPendingJavaScriptInvocations().stream()
                .filter(PendingJavaScriptInvocation::isSubscribed)
                .filter(invocation -> invocation.getInvocation().getExpression()
                        .contains("navigator.credentials.get"))
                .toList();
    }

    private String assertion(String challenge, String rpId, String origin) {
        try {
            byte[] clientData = ("{\"type\":\"webauthn.get\",\"challenge\":\"" + challenge
                    + "\",\"origin\":\"" + origin + "\",\"crossOrigin\":false}")
                    .getBytes(StandardCharsets.UTF_8);
            ByteBuffer authenticatorData = ByteBuffer.allocate(37)
                    .put(sha256(rpId.getBytes(StandardCharsets.UTF_8)))
                    .put((byte) (USER_PRESENT | (verifiesUser ? USER_VERIFIED : 0)))
                    .putInt(++signatureCount);

            ByteArrayOutputStream signed = new ByteArrayOutputStream();
            signed.write(authenticatorData.array());
            signed.write(sha256(clientData));
            Signature ecdsa = Signature.getInstance("SHA256withECDSA");
            ecdsa.initSign(keys.getPrivate());
            ecdsa.update(signed.toByteArray());

            String id = BASE64URL.encodeToString(credentialId);
            return "{\"id\":\"" + id + "\",\"rawId\":\"" + id + "\",\"type\":\"public-key\","
                    + "\"authenticatorAttachment\":\"platform\",\"clientExtensionResults\":{},"
                    + "\"response\":{"
                    + "\"clientDataJSON\":\"" + BASE64URL.encodeToString(clientData) + "\","
                    + "\"authenticatorData\":\"" + BASE64URL.encodeToString(authenticatorData.array()) + "\","
                    + "\"signature\":\"" + BASE64URL.encodeToString(ecdsa.sign()) + "\","
                    + "\"userHandle\":\"" + BASE64URL.encodeToString(userHandle) + "\"}}";
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static byte[] sha256(byte[] data) throws GeneralSecurityException {
        return MessageDigest.getInstance("SHA-256").digest(data);
    }
}
