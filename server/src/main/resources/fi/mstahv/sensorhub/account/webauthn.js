// The browser half of the WebAuthn ceremonies, used through WebAuthnJs.java.
//
// A trimmed version of Spring Security's own spring-security-webauthn.js, which
// only exposes functions wired to Spring's generated HTML pages. Both talk to
// the endpoints Spring Security serves, so the logic that matters — challenges,
// signature checks, storing the credential — stays in Spring Security. Taken
// from https://github.com/mstahv/pathtopasskeys, where it is explained.
//
// Both functions resolve when the ceremony has succeeded and reject with an
// Error otherwise; what to do next is the server's decision, not this script's.
"use strict";
(() => {
  if (window.screwcloudWebAuthn) {
    return;
  }

  const base64url = {
    encode(buffer) {
      const base64 = window.btoa(String.fromCharCode(...new Uint8Array(buffer)));
      return base64.replace(/=/g, "").replace(/\+/g, "-").replace(/\//g, "_");
    },
    decode(value) {
      const binStr = window.atob(value.replace(/-/g, "+").replace(/_/g, "/"));
      const bin = new Uint8Array(binStr.length);
      for (let i = 0; i < binStr.length; i++) {
        bin[i] = binStr.charCodeAt(i);
      }
      return bin.buffer;
    }
  };

  async function post(url, headers, body) {
    const response = await fetch(url, {
      method: "POST",
      headers: { "Content-Type": "application/json", ...headers },
      body: body ? JSON.stringify(body) : undefined
    });
    if (!response.ok) {
      throw new Error(`${url} responded with HTTP ${response.status}`);
    }
    return response.json();
  }

  async function authenticate(headers) {
    const options = await post("/webauthn/authenticate/options", headers);
    const cred = await navigator.credentials.get({
      publicKey: { ...options, challenge: base64url.decode(options.challenge) }
    });
    const { response } = cred;
    const result = await post("/login/webauthn", headers, {
      id: cred.id,
      rawId: base64url.encode(cred.rawId),
      response: {
        authenticatorData: base64url.encode(response.authenticatorData),
        clientDataJSON: base64url.encode(response.clientDataJSON),
        signature: base64url.encode(response.signature),
        userHandle: response.userHandle ? base64url.encode(response.userHandle) : undefined
      },
      credType: cred.type,
      clientExtensionResults: cred.getClientExtensionResults(),
      authenticatorAttachment: cred.authenticatorAttachment
    });
    if (!(result && result.authenticated)) {
      throw new Error(`Authentication failed: ${JSON.stringify(result)}`);
    }
  }

  async function register(headers, label) {
    const options = await post("/webauthn/register/options", headers);
    const cred = await navigator.credentials.create({
      publicKey: {
        ...options,
        user: { ...options.user, id: base64url.decode(options.user.id) },
        challenge: base64url.decode(options.challenge),
        excludeCredentials: (options.excludeCredentials || []).map((c) => ({
          ...c,
          id: base64url.decode(c.id)
        }))
      }
    });
    const { response } = cred;
    const result = await post("/webauthn/register", headers, {
      publicKey: {
        credential: {
          id: cred.id,
          rawId: base64url.encode(cred.rawId),
          response: {
            attestationObject: base64url.encode(response.attestationObject),
            clientDataJSON: base64url.encode(response.clientDataJSON),
            transports: response.getTransports ? response.getTransports() : []
          },
          type: cred.type,
          clientExtensionResults: cred.getClientExtensionResults(),
          authenticatorAttachment: cred.authenticatorAttachment
        },
        label
      }
    });
    if (!(result && result.success)) {
      throw new Error(`Registration failed: ${JSON.stringify(result)}`);
    }
  }

  window.screwcloudWebAuthn = { authenticate, register };
})();
