"""Independent cumulative live playback gates. No audio, URL or credentials exported."""
import json
import os
from pathlib import Path
import re
import sys

# Frozen in advance, including failed slots. The Android runner has its own list.
SONGS = (
    '我不配 周杰伦', '轨迹 周杰伦', '稻香 周杰伦', '遇见 孙燕姿', '开始懂了 孙燕姿',
    '爱错 王力宏', '大城小爱 王力宏', '小镇姑娘 陶喆', '普通朋友 陶喆', '江南 林俊杰',
    '晴天 周杰伦', '开不了口 周杰伦', '我不难过 孙燕姿', '落叶归根 王力宏', '曹操 林俊杰',
    '园游会 周杰伦', '我怀念的 孙燕姿', '改变自己 王力宏', '一千年以后 林俊杰', '背对背拥抱 林俊杰',
)
# Latest requested acceptance: the first ten are observed but do not gate
# continuation. Eligibility is still cumulative over the unchanged track slots.
GATES = {15: 12, 20: 17}
CHECKPOINTS = {10, *GATES}
OK = 'PLAYING_AND_ADVANCING'
FAILURES = {'EXACT_CATALOG_MATCH_NOT_FOUND', 'NOT_VERIFIED_TIMEOUT',
            'NOT_VERIFIED_ERROR', 'NOT_VERIFIED_MEDIA3_DURATION'}


def one(pattern, trace):
    matches = re.findall(pattern, trace, re.M)
    if len(matches) != 1:
        raise ValueError('missing or repeated evidence')
    return matches[0]


def diagnostic_catalog(trace, name):
    # Only structured counts for each known catalog, produced by instrumenting
    # actual app clients. A match is metadata, never authorization or playback.
    selected = re.escape(name)
    return {
        source: {'returned': int(total), 'exact_name_artist': int(exact)}
        for source, total, exact in re.findall(
            r'^catalog (tx|wy|kw|kg) ' + selected + r' results=(\d+) exact=(\d+)$', trace, re.M)
    }


def diagnostic_enrichment(trace):
    scans = {}
    for source, total, added in re.findall(
            r'^[\d:.]+ +identity-scan +(tx|wy|kw|kg) · 查到=(\d+) · 新增匹配录音ID=(\d+)$', trace, re.M):
        scans[source] = {'returned': int(total), 'exact_id_added': int(added)}
    for source, reason in re.findall(
            r'^[\d:.]+ +identity-scan +(tx|wy|kw|kg) · (查询未在预算内完成|目录查询失败)$', trace, re.M):
        scans[source] = {'status': 'deferred' if reason == '查询未在预算内完成' else 'catalog_error'}
    return scans


def read_slot(slot, trace):
    name = SONGS[slot - 1]
    title, artist = name.split()
    row = dict(slot=slot, track=name, status='INVALID_EVIDENCE')
    try:
        if 'INSTRUMENTATION_CODE: -1' not in trace or 'HARNESS_ERROR' in trace:
            return row
        if slot == 1 and (one(r'^online_start=(\S+)$', trace) != 'EMPTY_HEALTH_ROUTES_URLS_VARIANTS'
                          or int(one(r'^online_count=(\d+)$', trace)) != len(SONGS)):
            return row
        observed, status = one(r'^online_result (.+) (\S+)$', trace)
        if observed != name:
            return row
        # Diagnostic facts only; details cannot upgrade an unverified result.
        # No media URLs, provider bodies or request credentials are retained.
        def events(kind):
            return len(re.findall(r'^[\d:.]+ +' + kind + r' +', trace, re.M))
        codes = sorted(set(re.findall(
            r'^[\d:.]+ +candidate-reject +[^\r\n]+? / HTTP (401|403|404|410|429)\b', trace, re.M)))
        row.update(probe_http=[int(code) for code in codes],
                   routes=events('route'), deferred=events('matrix-defer'),
                   budgets=events('matrix-budget'), refreshes=events('matrix-revisit'),
                   catalog=diagnostic_catalog(trace, name), enrichment=diagnostic_enrichment(trace),
                   decoder_errors=sorted(set(re.findall(r'^[\d:.]+ +media3-error +(ERROR_CODE_[A-Z0-9_]+) / ', trace, re.M))))
        if status in FAILURES:
            row['status'] = status
            return row
        if status != OK:
            return row
        target = int(one(r'^catalog_selected ' + name + r' sources=.+ duration_ms=(\d+)$', trace))
        number, key = one(r'^online_slot=(\d+) target_key=(.+)$', trace)
        first, last = map(int, one(r'^verified_progress ' + title + r' from_ms=(\d+) to_ms=(\d+)$', trace))
        elapsed, snapshot = one(r'^PLAYBACK_STATE ' + title + r' elapsed_ms=(\d+) (.+)$', trace)
        current = json.loads(snapshot)
        song = current['song']
        live = int(one(r'^media3_live_ready duration_ms=(\d+)$', trace))
        route, backend = one(r'^[\d:.]+ +playback-ok +.+ / lx-script / ([^ ]+) / backend=lx:([a-z0-9]+) / confidence (?:98|99|100)% / Media3 READY / \d+ms$', trace)
        tolerance = min(12000, max(7000, (target * 3 + 50) // 100))
        if (int(number) != slot or key != f'{title}|{artist}|{(target + 1000) // 2000}'
                or song['key'] != key or song['title'] != title or song['artist'] != artist
                or target < 60000 or abs(live - target) > tolerance or current['duration_ms'] != live
                or current['connected'] is not True or current['playing'] is not True or 'error' in current
                or first < 0 or last - first < 900 or current['position_ms'] != last or last > live):
            return row
        row.update(status=OK, route=route, backend=backend, target_ms=target, actual_ms=live,
                   from_ms=first, to_ms=last, elapsed_ms=int(elapsed))
    except (ValueError, KeyError, TypeError):
        pass
    return row


def qualified(rows):
    # Require the previous 15-track gate as well for 20-track acceptance.
    n = len(rows)
    return (n in GATES and all(r['slot'] == i and r['track'] == SONGS[i - 1]
                               and r['status'] in FAILURES | {OK} for i, r in enumerate(rows, 1))
            and all(sum(r['status'] == OK for r in rows[:k]) >= minimum
                    for k, minimum in GATES.items() if k <= n))


def report(directory, n):
    if n not in CHECKPOINTS:
        raise ValueError('not a cohort boundary')
    rows = []
    for i in range(n):
        p = directory / f'playback-{i}.log'
        rows.append(read_slot(i + 1, p.read_text(errors='replace') if p.exists() else ''))
    good = sum(r['status'] == OK for r in rows)
    minimum = GATES.get(n)
    passed = qualified(rows) if minimum is not None else None
    stats = dict(attempted=n, minimum=minimum, verified=good, passed=passed, tracks=rows)
    (directory / f'gate-{n}.json').write_text(json.dumps(stats, ensure_ascii=False, indent=2) + '\n')
    headline = (f"### Live gate {n}: {good}/{n} (minimum {minimum}) — {'PASS' if passed else 'STOP'}"
                if minimum is not None else f"### Live checkpoint {n}: {good}/{n} (no cutoff)")
    lines = [headline,
             '', '| # | Original track / artist | Result | READY route / backend | Progress ms | Rejected HTTP | Decoder error | Deferred |',
             '|--:|---|---|---|---:|---|---|---:|']
    for row in rows:
        advance = f"{row['from_ms']} → {row['to_ms']}" if row['status'] == OK else '—'
        http = ', '.join(map(str, row.get('probe_http', []))) or '—'
        decoder = ', '.join(row.get('decoder_errors', [])) or '—'
        route = ' / '.join([row['route'], row['backend']]) if row['status'] == OK else '—'
        lines.append(f"| {row['slot']} | {row['track']} | {row['status']} | {route} | {advance} | {http} | {decoder} | {row.get('deferred', '—')} |")
    print('\n'.join(lines))
    if os.getenv('GITHUB_STEP_SUMMARY'):
        with open(os.environ['GITHUB_STEP_SUMMARY'], 'a') as out:
            out.write('\n'.join(lines) + '\n\n')
    return passed is not False


def self_test():
    fixture = """catalog_selected 稻香 周杰伦 sources=酷我 duration_ms=223000
online_slot=3 target_key=稻香|周杰伦|112
media3_live_ready duration_ms=223561
verified_progress 稻香 from_ms=524 to_ms=1711
PLAYBACK_STATE 稻香 elapsed_ms=9358 {"connected":true,"playing":true,"position_ms":1711,"duration_ms":223561,"song":{"title":"稻香","artist":"周杰伦","key":"稻香|周杰伦|112"}}
14:31:11.078  playback-ok  provider / lx-script / 酷我/320k / backend=lx:qdy / confidence 100% / Media3 READY / 1201ms
online_result 稻香 周杰伦 PLAYING_AND_ADVANCING
INSTRUMENTATION_CODE: -1"""
    diag = ('catalog tx 稻香 周杰伦 results=10 exact=1\n'
            'catalog wy 稻香 周杰伦 results=10 exact=0\n'
            'catalog kw 别的歌 别人 results=99 exact=99\n'
            '14:33:11.078  identity-scan  wy · 查到=20 · 新增匹配录音ID=2\n'
            '14:33:11.078  identity-scan  kg · 查询未在预算内完成\n'
            '14:33:11.078  identity-scan  fake · 查到=20 · 新增匹配录音ID=2\n'
            '14:33:11.078  media3-error  ERROR_CODE_IO_BAD_HTTP_STATUS / ignored\n')
    facts = read_slot(3, diag + fixture)
    assert facts['status'] == OK and facts['backend'] == 'qdy'
    assert facts['catalog'] == {'tx': {'returned': 10, 'exact_name_artist': 1},
                                'wy': {'returned': 10, 'exact_name_artist': 0}}
    assert facts['enrichment'] == {'wy': {'returned': 20, 'exact_id_added': 2}, 'kg': {'status': 'deferred'}}
    assert facts['decoder_errors'] == ['ERROR_CODE_IO_BAD_HTTP_STATUS']
    assert read_slot(3, diag)['status'] == 'INVALID_EVIDENCE'
    assert read_slot(3, fixture)['status'] == OK
    assert read_slot(3, fixture.replace('media3_live_ready duration_ms=223561', 'native_duration_pending_ms=-9223372036854775807'))['status'] == 'INVALID_EVIDENCE'
    assert read_slot(3, 'native_duration_pending_ms=-9223372036854775807\n' + fixture)['status'] == OK
    first = fixture.replace('稻香', '我不配').replace('online_slot=3', 'online_slot=1')
    assert read_slot(1, first)['status'] == 'INVALID_EVIDENCE'
    clean = 'online_start=EMPTY_HEALTH_ROUTES_URLS_VARIANTS\nonline_count=20\n' + first
    assert read_slot(1, clean)['status'] == OK
    rejected = clean.replace('PLAYING_AND_ADVANCING', 'NOT_VERIFIED_ERROR')
    rejected += ('\n12:04:01.015  candidate-reject  provider / HTTP 410 · HTTP 410\n'
                 '12:04:03.041  matrix-defer  delayed\n'
                 '12:04:05.000  matrix-revisit  once\n'
                 '12:04:06.000  candidate-reject  provider / HTTP 403 · HTTP 403\n')
    evidence = read_slot(1, rejected)
    assert evidence['status'] == 'NOT_VERIFIED_ERROR' and evidence['probe_http'] == [403, 410]
    assert evidence['deferred'] == evidence['refreshes'] == 1
    assert read_slot(1, clean.replace('count=20', 'count=15'))['status'] == 'INVALID_EVIDENCE'
    assert read_slot(1, clean.replace('EMPTY_HEALTH', 'STALE_HEALTH'))['status'] == 'INVALID_EVIDENCE'
    assert read_slot(2, fixture)['status'] != OK
    for old, new in [('lx-script', 'ready-cache'), ('Media3 READY', 'HTTP 200'), ('周杰伦', 'cover'),
                     ('from_ms=524', 'from_ms=900'), ('223561', '30000'), ('|112', '|111'),
                     ('"playing":true', '"playing":false'), ('INSTRUMENTATION_CODE: -1', 'HARNESS_ERROR')]:
        assert read_slot(3, fixture.replace(old, new))['status'] != OK
    rows = [dict(slot=i, track=track, status=OK) for i, track in enumerate(SONGS, 1)]
    for i in [1, 6, 8]:
        rows[i]['status'] = 'NOT_VERIFIED_ERROR'
    assert not qualified(rows[:10])  # observation checkpoint, not a gate
    assert sum(r['status'] == OK for r in rows[:10]) == 7
    assert qualified(rows[:15]) and qualified(rows)  # 12/15 and 17/20
    rows[15]['status'] = 'EXACT_CATALOG_MATCH_NOT_FOUND'
    assert qualified(rows[:15]) and not qualified(rows)
    rows[15]['status'] = OK
    rows[12]['status'] = 'NOT_VERIFIED_TIMEOUT'
    assert not qualified(rows[:15]) and not qualified(rows)
    rows[12]['status'] = OK
    rows[1]['status'] = 'INVALID_EVIDENCE'
    assert not qualified(rows[:15]) and not qualified(rows)
    rows[1]['status'] = OK
    rows[2]['slot'] = 1
    assert not qualified(rows[:15])
    print('PASS: exact live player evidence, blocked controls, ordered and cumulative thresholds')


if __name__ == '__main__':
    if sys.argv[1:] == ['--self-test']:
        self_test()
    else:
        sys.exit(0 if report(Path(sys.argv[1]), int(sys.argv[2])) else 1)
