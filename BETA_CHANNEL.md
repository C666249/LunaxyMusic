# Beta Channel Safety Notes

This source tree is the isolated Lunaxy Music Agent Beta69 R2 channel.

- Stable package: `com.xingyu.music`
- Beta package: `com.xingyu.music.beta1`
- Beta version: `92.9.22-beta69` (`versionCode 1009`)
- Display name: `Lunaxy Music Beta`
- Launcher / Android 12 splash icon: β variant

## Data isolation

Android app-private data is keyed by applicationId. Installing this Beta does not upgrade or replace Stable and does not share Stable's internal SharedPreferences, databases, private files/cache, Android Keystore namespace, or app-scoped external files directory.

Beta-specific wake/download/desktop-lyric action namespaces are also separated. User-exported ringtone media uses `Ringtones/Lunaxy Music Beta`.

## R2 test focus

Use Beta first to verify: foreground voice input no longer stops at error 12, 3-pass personal wake enrollment, “露娜希” background wake, expandable execution trace, and rendered Markdown.

## Signing

No Stable release keystore/private key is bundled. Build this Beta with the same dedicated/local Beta signing identity to allow Beta-over-Beta updates. Never replace the Stable signing identity.
