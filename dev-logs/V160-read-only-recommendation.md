# V160: explicit music recommendation and safe truncation handling

Stable baseline: `cef0a5d8050990be70535950cca2768e602d52e7`.

## Reproduction

The phone displayed a successfully verified taste analysis, then two failures for the built-in “给我 5 首 R&B” chip. The V159 production Java runtime/client/registry were replayed with simulated model HTTP replies. Taste analysis used `get_recent_listens` and `get_taste_profile`; both subsequent requests had **no tools**. A text-only promise triggered the generic authorization/evidence guard; a `finish_reason: length` triggered the exact truncation message. The screenshot and replay do not prove the live provider account, output text, or token usage.

## Design

A clearly scoped genre recommendation is a native, read-only goal with a named count and genre, not a free-form chat turn or a playback request. It should display only backed candidates and honestly distinguish shortages. Composite commands stay in the ordinary guarded planner. A following explicit playback choice can use the current exact recommendations rather than guessing from old text. The previously used anonymous ListenBrainz genre query returned HTTP 401 during diagnosis. The new bounded fallback performs at most a public NetEase genre-list read and a matching public playlist metadata read when the primary style result is short. Two real anonymous GETs were observed at HTTP 200, and the actual returned IDs/tracks passed the production Java decoder and native registry replay. This is playlist-category evidence, not an individual track tag or an audio classification. Keyword-only matches are shown separately and never count as genre proof. Device-side access still depends on network and the source.

Separately, typed truncation qualifies for one bounded compact attempt only when the first attempted request was completely rejected, the goal is a self-contained read or text reply, and there is no mutation, uncertainty, selection, or old referent. The previous partial messages, arguments and hidden reasoning are never replayed. The retry is narrower than or equal to the original offer; neither a write nor a chain of fallbacks is admitted. If a summary was truncated after verified read results already exist, keep the recorded results instead of asking again.

## Verification bounds

The Android 16 test opens the real Agent, restores a visible previous-analysis context, taps the shipped chip, and compares five names and the confirmed real registry event against controlled catalog fixtures. It checks both no write and no playback/library changes. Separate production-runtime tests use simulated JSON/SSE, including incomplete envelopes, repeated failure, cancellation and rejected writes. User’s physical handset and live provider availability remain unverified.
