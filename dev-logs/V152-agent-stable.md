# V152 Stable Agent: integration notes

- Compared the branch head and successful release build 48925479209 with the Stable pointer. All referenced the same V151 commit when work started.
- Reproduced the V151 objective error using original Java: the exact read-only question classified as taste-write and exposed save authorization, though the queue-move gate rejected both supplied argument pairs.
- Source review: the V151 runtime exposed all tool definitions, copied conversation context, and required a write receipt for the misclassified query. Its trace final check also inspected model reply text.
- Trace behavior: test-only pinned org.json + Java verifies eight status projections. Verified writes and successful reads, denied, failed, awaiting readback and waiting for confirmation are not conflated. Default trace contains Chinese summaries; optional tool rows contain redacted/truncated receipts.
- Ran existing four-lane HTTP/Range exercise and byte-based decimal progress tests. Ran playback hash lock against exact Git bytes because Windows's default CRLF checkout changes byte-level hashes.
- At initial integration: source/UI syntax and the eight receipt cases passed. No V152 signed release, real provider result, physical handset gesture or over-install test was claimed by this checkpoint.

## Integrated verification

- All 10 local suites passed after merging Agent scope/recovery, queue/undo and motion. V151 offline replay preserved the two authorized reads and rejected all three out-of-scope calls (including the two recorded move attempts).
- Invalid initial task fixture expected one low-level insertion for five logical tracks; corrected to verify one logical receipt, native call safety, stable order, and no duplicate mutation.
- Original protected files, updater and signing/pointer workflow remain untouched. The unverified raw Windows copy is not a production APK.
