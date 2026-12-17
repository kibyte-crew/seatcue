# Security policy

## Reporting a vulnerability

Please report vulnerabilities **privately** through
[GitHub's security advisories](https://github.com/kibyte-crew/seatcue/security/advisories/new), not in a
public issue, discussion or pull request. Don't include real booking IDs, tokens or personal data.

Helpful details: the SeatCue version, your Android version and device, what you did, and what you saw. We will
read every report and reply as soon as we can. We are a small volunteer project, so we can't promise a
response time. Once a fix is released, we are happy to credit you if you want.

## Supported versions

Only the latest release receives security fixes. Update by installing the newer APK over the old one.

## What SeatCue does and doesn't protect against

SeatCue has no account and no server of its own. Everything runs on your phone.

**What to know**
- Your alerts and settings are stored on your phone. There is no SeatCue server, so nothing is sent to one.
- SeatCue's requests go to BookMyShow, to watch for seats. The only other destination is an ntfy server, and
  only if you turn forwarding on (it is off by default).
- With ntfy forwarding on, each alert message is sent to the server you choose (`ntfy.sh` unless you change
  it), under a topic you pick. Anyone who knows the topic can read it, so make it hard to guess.
- SeatCue never books, holds or pays for anything, and asks for no payment details.
- Android backup is on for SeatCue (`allowBackup=true`), so your alerts and settings may be included in your
  own Google account backup, like any other app.

**Does not protect against**
- A rooted or compromised phone, or someone with access to your unlocked phone.
- BookMyShow, ntfy server operators or Google seeing what they receive under their own terms.
- BookMyShow's unofficial APIs changing or being blocked, which can stop checks working.

## Verifying a release

Every release lists a SHA-256 checksum for each APK, in a `SeatCue-X.Y.Z.apk.sha256` file. Download both files
and check:

```sh
sha256sum -c SeatCue-*.apk.sha256        # macOS: shasum -a 256 -c SeatCue-*.apk.sha256
```

Releases are signed with the project's release key. If the checksum doesn't match, don't install the file.
Only download SeatCue from the [official releases page](https://github.com/kibyte-crew/seatcue/releases).

## Scope

In scope: the SeatCue app and the code in this repository. Out of scope: BookMyShow's services, ntfy servers,
Android itself, and problems that need a rooted or already-compromised phone.
