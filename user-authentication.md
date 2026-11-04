# Optional sign-in with passkeys, device ownership and access levels

> **Built, 2026-11**, together with `packet-encryption.md`. What follows is the
> plan as it stood before; where the build differs from it:
>
> - **The access level lives in `device_owner`**, not in `device_settings`: only
>   an owned device can be above Open, and a level with no owner to change it
>   would be a setting nobody could reach.
> - **Ownership survives the retention sweep.** A device silent for a year loses
>   its readings and settings as before, but not its owner, shares or keys: they
>   belong to an account, accounts are never removed, and an ID freed by age
>   would be one a stranger could take. A browser forgotten by the sweep leaves
>   its account with it.
> - **Codes:** a browser link is 8 characters for 10 minutes; an invitation 10
>   characters for 7 days (the plan left this open); a handover 10 characters for
>   a day. Only their SHA-256 is stored.
> - **Signing up** reserves the account row before the passkey is created,
>   because Spring Security asks for it by name in between. A sign-up abandoned
>   there gives its name back after an hour. Such a session is authenticated but
>   not signed in: only a session that carries the passkey mark counts.
> - **A restricted device's settings** (name, picture) are for the accounts it
>   admits; anybody else is sent to its page, which says why.
> - **The administrator's page** is `/admin`, for accounts named in
>   `sensorhub.admin.usernames`.
>
> **Added after the build: the passkey again, at the moment it matters.** A
> session signed in with a passkey proves who opened it, not who is at the
> screen now — a laptop left open at the cottage. So everything that widens who
> sees a device or the account asks for the passkey again, with user
> verification required: a level change, an offer, an invitation, a handover, a
> rebuild of an owned device, a browser link code, removing a passkey, accepting
> or redeeming a share, and an administrator's release. Narrowing — withdrawing
> a share, cancelling a handover, leaving — does not ask. Accepting this way is
> what makes Light's "a passkey when it is taken into use" literal. Built on
> `in.virit:passkey-reauthentication` (WebAuthn4J over Vaadin's connection, no
> extra endpoints, the session untouched); `PasskeyConfirmationUiTest` answers
> with a software ES256 authenticator, so the real verification runs.
>
> **Later: a share by username no longer waits to be accepted.** It is on the
> recipient's device lists at once (they hide it, or leave the share, if they
> don't want it). The passkey moment Light asks for is now the owner's, who
> confirms the share naming the recipient; an invitation code still asks the
> recipient's passkey when it is used. Every account's devices — shared,
> handed over, built, claimed — are put on its browsers' lists, and a browser
> joining the account gets them all.

## The requirements as understood

1. **Sign-in is optional.** Anonymous use stays exactly as it is today: a
   browser's `ClientId` in localStorage, devices added by identifier, plain
   firmware built without an account. The demo server stays open.
2. **An account is created by registering a passkey.** It gets a username.
   Several `ClientId`s can belong to one account.
3. **More browsers join an account with a one-time token** of moderate
   length, typed or pasted on the new browser. That browser's `ClientId` is
   then linked to the account.
4. **An encrypted device requires an account, and belongs to it.** The device
   is bound to the username, not to a `ClientId`. The owner can sign in on
   another computer and update the firmware, or build a replacement for a
   broken device under the same identifier.
5. **Ownership can be handed over** to another account.
6. **Each device has an access level**, chosen by its owner:
   - **Open** — the identifier is enough, as today.
   - **Light** — the device is shared with an account, and taking it into use
     on that account needs a passkey once. After that, the account's linked
     browsers see it without asking again.
   - **Strong** — the numbers are shown only in a session in which a passkey
     has been used. Linked browsers still list the device, but its values stay
     hidden until the passkey is presented.
7. **Devices built anonymously are not migrated.** They stay open and plain.
   From now on, though, the `ClientId` that built a device is recorded, so that
   a person who later creates an account can claim the devices their browser
   built.
8. **Spring Security's WebAuthn support** is the implementation; it works in
   a Vaadin app, and an older example,
   [mstahv/pathtopasskeys](https://github.com/mstahv/pathtopasskeys), exists to start from. It is already on Spring Boot 4.1 and Vaadin 25.

## Ownership

A device has at most one owning account. It becomes owned in one of two ways:

- **An encrypted build** by a signed-in user, for an identifier nobody owns.
  This is the usual way, and the only way to an encrypted device.
- **Claiming** a device built anonymously from one of the account's linked
  browsers (below). It stays plain until its owner rebuilds it with
  encryption, under the same identifier.

What only the owner may do:

- **Build firmware for the identifier**, encrypted or plain, from any browser
  they are signed in on. A build for an identifier owned by somebody else is
  refused with "this identifier is taken". This closes the takeover route
  described in `packet-encryption.md`.
- **Change the access level**, share the device and withdraw shares.
- **Hand the device over** to another account.

Replacing a broken device is an ordinary rebuild: the owner builds for the
same identifier and flashes the new board. Its key waits in `pending_key` and
takes over when the new board first reports. History, names, thresholds and
counters carry on, because they are keyed by the identifier and it did not
change.

## How it touches device-to-server traffic

Access control on the page is only worth having if the packet cannot be read
or forged on the way. Hence:

- **Light and Strong require an encrypted device** (protocol v3). A plain
  device can only be Open: its readings are on the wire for anyone to read,
  and anyone can send under its identifier.
- **Rebuilding without encryption** is allowed to the owner, at level Open
  only. The owner lowers the level first. The plain build deletes the keys and
  version 2 is accepted from the device again.
- **A handover rotates nothing by itself.** The previous owner downloaded a
  firmware image that holds the current key, and may still have it. The new
  owner is told so and offered a rebuild, which issues a fresh key.

## Data model

| Table | Columns | Purpose |
|---|---|---|
| `user_account` | `id`, `username` (unique), `created_at` | The account |
| WebAuthn tables | as Spring Security's JDBC repositories define them | Passkeys: user entity and credentials, several per account |
| `account_client` | `account_id`, `client_id` (unique), `linked_at` | Browsers that belong to an account |
| `one_time_token` | `purpose` (`LINK_BROWSER`/`SHARE`/`HANDOVER`), `account_id`, `device_id` (nullable), `token_hash`, `expires_at` | Browser linking, invitations and handovers; stored hashed, single use |
| `device_owner` | `device_id` (unique), `account_id`, `since` | Ownership |
| `device_grant` | `device_id`, `account_id`, `offered_at`, `accepted_at` (null while an offer) | Who the owner has shared the device with; a share by username waits here until accepted |
| `device_settings.access_level` | `OPEN`/`LIGHT`/`STRONG`, default `OPEN` | The per-device setting |
| `firmware_build.built_by_client` | nullable `client_id` | Recorded from now on, for claiming |

`built_by_client` is independent of the rest and worth adding at the very
start: every anonymous build made before accounts exist is otherwise a build
that can never be claimed.

## Flows

### Creating an account
On a browser that has a `ClientId`: choose a username, register a passkey. That
`ClientId` becomes the account's first linked browser, and its device list
carries over as it is. The build page offers this at the point where the
encryption checkbox would be, since that is where most people will first need
an account.

### Linking another browser
On a browser already signed in, ask for a link token: eight characters from
`DeviceIdSuggester`'s 32-symbol alphabet (40 bits), valid for ten minutes and
once. Enter it on the new browser. A linked browser counts for Light but not
for Strong, which needs a passkey in the session.

Signing in with a passkey on the new browser links it too. The token is for
browsers where using the passkey is awkward.

### Claiming devices built before sign-in
The account is shown the devices whose `built_by_client` is one of its linked
`ClientId`s and that nobody owns. Claiming makes them owned — and therefore
rebuildable only by the account, and encryptable under the same identifier.

### Sharing a Light or Strong device
Two ways, both ending with the recipient presenting a passkey — the "once"
Light asks for.

- **By invitation:** the owner creates a one-time link or code, the same
  mechanism as browser linking. The recipient opens it, signs in with a
  passkey (creating an account if needed) and the device is granted to their
  account. For people who have no account yet.
- **By username:** the owner types the recipient's username. It must match
  exactly: there is no search and no list of users, and the answer to a name
  that does not exist is the same as to one that does, so the field cannot be
  used to find out who has an account. The share waits as an offer until the
  recipient accepts it signed in with a passkey; it is not granted before.

### Handing a device over
1. The owner creates a handover code for the device. It is valid for a day —
   longer than a link token, because the two people may not be at a computer
   at the same time — and the owner can cancel it.
2. The recipient enters it signed in with a passkey and confirms.
3. Ownership moves. The previous owner's account loses the device, and the
   shares they made are withdrawn: who sees the device is the new owner's
   decision. The access level stays as it was, so a Strong device is not open
   for a moment in between.
4. The new owner is offered a rebuild, to rotate the key (see above).

### Viewing
- **Open:** as today.
- **Light:** the browser's `ClientId` is linked to the owner's account or to a
  granted account.
- **Strong:** as Light, and the current HTTP session has a passkey sign-in in
  it, for the lifetime of that session. No remember-me and no separate
  maximum age.

### Raising a device's level
Raising from Open removes the device from every browser that does not meet the
new level, along with those browsers' alert subscriptions. The owner should be
told how many browsers that is before confirming.

### Push notifications at Strong
A notification appears on a lock screen, where no passkey has been asked for.
At Strong it therefore says nothing that identifies anything: no device name,
no sensor, no value — only "Sensor alert — open the app to see what it is
about". The page it opens applies the Strong rule as any other page does. At
Open and Light, notifications stay as they are.

### Releasing an identifier (administrator)
For when an owner has lost every passkey, or an account is otherwise beyond
reach. Administrators are accounts named in the server's configuration (for
example `sensorhub.admin.usernames`), and the admin view requires a passkey in
the session, as Strong does.

Releasing an identifier removes its owner, its shares and its keys, and sets
its level to Open. The device is then unowned and plain: its version 3 packets
are rejected until somebody signs in and builds for the identifier again,
which makes them its owner. Its history, names and settings are kept. Every
release is logged with who did it and when.

## Where the check lives

Not in the views alone. A device's readings reach a browser through several
routes — the dashboard and device list, sparklines and the measurement grid,
`DeviceUpdates` pushing new readings to open pages, web push alerts — and
each of them has to ask. A `DeviceAccess` service ("may this session see the
values of this device?", "may it build for this identifier?") that the stores,
the update channels and `FirmwareBuilds` go through, with the views only
deciding how to show a refusal.

## Implementation notes

- The server is Spring Boot 4.1 and has no Spring Security today. Adding it
  means every view gets an explicit access annotation (`@AnonymousAllowed`
  nearly everywhere); Vaadin's security configurer handles the rest.
- Spring Security provides passkeys (`webAuthn()`) with JDBC repositories, and
  a one-time-token login (`oneTimeTokenLogin()`). Whether the latter fits
  browser linking, which is about attaching a `ClientId` rather than only
  starting a session, is to be checked; invitations and handovers are not
  logins and need their own handling either way.
- The relying party ID is the server's domain, so passkeys registered on a
  self-hosted server are that server's own. Configurable, not hardcoded.
- [mstahv/pathtopasskeys](https://github.com/mstahv/pathtopasskeys), a
  Vaadin + Spring Security passkey example on Spring Boot 4.1.2 and Vaadin
  25.3, is the starting point.

## Order of work, both plans together

1. `firmware_build.built_by_client`. Small, and starts the record early.
2. Spring Security with every view anonymous: nothing visible changes.
3. Accounts and passkeys: registration, sign-in, browser linking.
4. Ownership in `FirmwareBuilds` and `DeviceAccess`: the build refusal for
   owned identifiers, claiming.
5. Packet encryption, `packet-encryption.md` steps 1–5, with the checkbox
   offered to signed-in users only.
6. Access levels, sharing and handover, the anonymous Strong notification.
7. The administrator view for releasing identifiers.

## Decisions

None open. Settled during planning:

- Strong notifications carry nothing identifying.
- A handover code lasts a day.
- An administrator can release an identifier whose owner has lost every
  passkey.
- Strong lasts for the HTTP session, with no maximum age of its own.
- Sharing works both by invitation and by exact username.
- Accounts are never removed automatically, used or not.
