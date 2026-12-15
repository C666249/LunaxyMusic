"""Independent cumulative live playback gates. No audio, URL or credentials exported."""
import hashlib
import json
import os
from pathlib import Path
import re
import sys
import string

# Frozen in advance, including failed slots. The Android runner has its own list.
SONGS = (
    '我不配 周杰伦', '轨迹 周杰伦', '稻香 周杰伦', '遇见 孙燕姿', '开始懂了 孙燕姿',
    '爱错 王力宏', '大城小爱 王力宏', '小镇姑娘 陶喆', '普通朋友 陶喆', '江南 林俊杰',
    '晴天 周杰伦', '开不了口 周杰伦', '我不难过 孙燕姿', '落叶归根 王力宏', '曹操 林俊杰',
    '园游会 周杰伦', '我怀念的 孙燕姿', '改变自己 王力宏', '一千年以后 林俊杰', '背对背拥抱 林俊杰',
    '十年 陈奕迅', '倒带 蔡依林', '倔强 五月天', '勇气 梁静茹', '童话 光良',
    '流年 王菲', '隐形的翅膀 张韶涵', '有何不可 许嵩', '小情歌 苏打绿', '痴心绝对 李圣杰',
    '红豆 王菲',
    '七里香 周杰伦',
    '演员 薛之谦',
    '突然好想你 五月天',
    '后来 刘若英',
    '富士山下 陈奕迅',
    '光年之外 邓紫棋',
    '修炼爱情 林俊杰',
    '日不落 蔡依林',
    '天黑黑 孙燕姿',
    '可惜不是你 梁静茹',
    '青花瓷 周杰伦',
    '平凡之路 朴树',
    '南山南 马頔',
    '起风了 买辣椒也用券',
    '年轮 张碧晨',
    '清明雨上 许嵩',
    '泡沫 邓紫棋',
    '海阔天空 Beyond',
    '安静 周杰伦',
)
# Freeze the original 20 and the prospective 10. Report failures; do not
# stop at the 20/20 boundary or replace any track to rescue the aggregate.
GATES = {20: 20, 30: 30, 50: 50}
BASE = '64b123faba095854573c71460178a0c2ad16dd49'
DIGESTS = {
    '50': '175f25dd6057cda1a8053b0fbc373805031eb73247890b850b9cc88ca1b373b3',
    '20': '1818d66bcd5b2b91e5ea3e7a67c4e6c55823bfa3c63c93f0328dbe34265b9fcc',
    '30': 'f812b814411b2cce51fcaac0c44a7fa28dfbc7831ef9804d59e2a3340db1db98',
}
CHECKPOINTS = {10, 15, *GATES}
OK = 'PLAYING_AND_ADVANCING'
FAILURES = {'EXACT_CATALOG_MATCH_NOT_FOUND', 'NOT_VERIFIED_TIMEOUT',
            'NOT_VERIFIED_ERROR', 'NOT_VERIFIED_MEDIA3_DURATION'}


def manifest():
    java = Path(__file__).with_name('PlaybackEvidenceInstrumentation.java').read_text(encoding='utf-8')
    data = java.split('String[][] SONGS={', 1)[1].split('};', 1)[0]
    runner = tuple(f'{title} {artist}' for title, artist in re.findall(r'\{"([^"]+)","([^"]+)"\}', data))
    if runner != SONGS or len(SONGS) != 50 or len(set(SONGS)) != 50:
        raise ValueError('Android and host must use the same 50 unique, ordered tracks')
    for size, expected in DIGESTS.items():
        raw = ('\n'.join(SONGS[:int(size)]) + '\n').encode('utf-8')
        if hashlib.sha256(raw).hexdigest() != expected:
            raise ValueError(f'changed frozen cohort: {size}')
    return dict(base=BASE, run_commit=os.getenv('GITHUB_SHA'), sha256=DIGESTS,
                tracks=[dict(slot=i, track=name, cohort='original20' if i <= 20 else 'new10' if i <= 30 else 'extension20')
                        for i, name in enumerate(SONGS, 1)])


def freeze(directory):
    data = manifest()
    if any(directory.glob('playback-*.log')) or any(directory.glob('gate-*.json')):
        raise ValueError('new output directory required; never combine different runs')
    with (directory / 'manifest-50.json').open('x', encoding='utf-8') as out:
        json.dump(data, out, ensure_ascii=False, indent=2)
        out.write('\n')
    print('frozen_manifest ' + json.dumps(data, ensure_ascii=False))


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


def same_credit(expected, actual):
    # Independent, closed list of complete alternate credits. Do not strip
    # collaborators, version labels, or accept partial artist strings.
    if actual.casefold() == expected.casefold():
        return True
    names = {'邓紫棋': {'G.E.M.邓紫棋', 'G.E.M.鄧紫棋', '鄧紫棋'},
             '林俊杰': {'JJ Lin 林俊杰', '林俊杰 JJ Lin'},
             '周杰伦': {'Jay Chou 周杰伦', '周杰伦 Jay Chou'}}
    return actual in names.get(expected, set())


def read_slot(slot, trace):
    name = SONGS[slot - 1]
    title, artist = name.split()
    row = dict(slot=slot, track=name, status='INVALID_EVIDENCE')
    try:
        if 'HARNESS_ERROR' in trace or one(r'^INSTRUMENTATION_CODE: (.+)$', trace) != '-1':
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
        rejected_bodies = len(re.findall(
            r'^[\d:.]+ +candidate-reject +[^\r\n]+? / HTTP 2\d\d · 响应不是音频$', trace, re.M))
        row.update(probe_http=[int(code) for code in codes], non_audio=rejected_bodies,
                   catalog_timeouts=sorted(set(re.findall(r'^catalog_timeout (tx|wy|kw|kg) ', trace, re.M))),
                   catalog_errors=sorted(set(re.findall(r'^catalog_error (tx|wy|kw|kg) ', trace, re.M))),
                   routes=events('route'), deferred=events('matrix-defer'),
                   budgets=events('matrix-budget'), refreshes=events('matrix-revisit'),
                   catalog=diagnostic_catalog(trace, name), enrichment=diagnostic_enrichment(trace),
                   decoder_errors=sorted(set(re.findall(r'^[\d:.]+ +media3-error +(ERROR_CODE_[A-Z0-9_]+) / ', trace, re.M))))
        if status in FAILURES:
            row['status'] = status
            return row
        if status != OK or one(r'^playback_entry=(\S+)$', trace) != 'MainActivity.agentPlaySong_to_playPickedSong':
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
        actual_artist = song['artist']
        artist_key = ''.join(c for c in actual_artist.lower() if c not in string.punctuation and not c.isspace())
        if (int(number) != slot or key != f'{title}|{artist_key}|{(target + 1000) // 2000}'
                or song['key'] != key or song['title'] != title or not same_credit(artist, actual_artist)
                or target < 60000 or abs(live - target) > tolerance or current['duration_ms'] != live
                or current['connected'] is not True or current['playing'] is not True or 'error' in current
                or first < 0 or last - first < 900 or current['position_ms'] != last or last > live):
            return row
        row.update(status=OK, credit=actual_artist, literal_credit=actual_artist==artist, route=route, backend=backend, target_ms=target, actual_ms=live,
                   from_ms=first, to_ms=last, elapsed_ms=int(elapsed))
    except (ValueError, KeyError, TypeError):
        pass
    return row


def qualified(rows):
    # Ordered, cumulative gates. The new ten cannot rescue a miss in the first twenty.
    n = len(rows)
    return (n in GATES and all(r['slot'] == i and r['track'] == SONGS[i - 1]
                               and r['status'] in FAILURES | {OK} for i, r in enumerate(rows, 1))
            and all(sum(r['status'] == OK for r in rows[:k]) >= minimum
                    for k, minimum in GATES.items() if k <= n))


def cohorts(rows):
    result = {}
    for tag, begin, end in [('original20', 0, 20), ('new10', 20, 30), ('all30', 0, 30), ('extension20',30,50), ('all50',0,50)]:
        if len(rows) < end:
            continue
        subset = rows[begin:end]
        hits = sum(r['status'] == OK for r in subset)
        result[tag] = dict(total=end-begin, verified=hits, passed=hits == end-begin,
                           not_verified=[r['slot'] for r in subset if r['status'] != OK],
                           invalid=[r['slot'] for r in subset if r['status'] == 'INVALID_EVIDENCE'])
    return result


def report(directory, n):
    if n not in CHECKPOINTS:
        raise ValueError('not a cohort boundary')
    frozen = json.loads((directory / 'manifest-50.json').read_text(encoding='utf-8'))
    if frozen != manifest():
        raise ValueError('manifest or build changed mid-run')
    rows = []
    for i in range(n):
        p = directory / f'playback-{i}.log'
        rows.append(read_slot(i + 1, p.read_text(errors='replace') if p.exists() else ''))
    good = sum(r['status'] == OK for r in rows)
    minimum = GATES.get(n)
    passed = qualified(rows) if minimum is not None else None
    stats = dict(attempted=n, minimum=minimum, verified=good, passed=passed, cohorts=cohorts(rows), tracks=rows)
    (directory / f'gate-{n}.json').write_text(json.dumps(stats, ensure_ascii=False, indent=2) + '\n')
    headline = (f"### Live gate {n}: {good}/{n} (minimum {minimum}) — {'PASS' if passed else 'FAIL'}"
                if minimum is not None else f"### Live checkpoint {n}: {good}/{n} (no cutoff)")
    lines = [headline]
    for name, result in stats['cohorts'].items():
        lines.append(f"- {name}: {result['verified']}/{result['total']}; "
                     f"not verified slots={result['not_verified']}; invalid evidence={result['invalid']}")
    lines += ['', '| # | Track / artist | Result | READY route / backend | Progress ms | HTTP | Non-audio | Decoder error | Deferred |',
              '|--:|---|---|---|---:|---|---:|---|---:|']
    for row in rows:
        advance = f"{row['from_ms']} → {row['to_ms']}" if row['status'] == OK else '—'
        http = ', '.join(map(str, row.get('probe_http', []))) or '—'
        decoder = ', '.join(row.get('decoder_errors', [])) or '—'
        route = ' / '.join([row['route'], row['backend']]) if row['status'] == OK else '—'
        lines.append(f"| {row['slot']} | {row['track']} | {row['status']} | {route} | {advance} | {http} | {row.get('non_audio', '—')} | {decoder} | {row.get('deferred', '—')} |")
    print('\n'.join(lines))
    if os.getenv('GITHUB_STEP_SUMMARY'):
        with open(os.environ['GITHUB_STEP_SUMMARY'], 'a') as out:
            out.write('\n'.join(lines) + '\n\n')
    return passed is not False


def self_test():
    manifest()
    fixture = """playback_entry=MainActivity.agentPlaySong_to_playPickedSong
catalog_selected 稻香 周杰伦 sources=酷我 duration_ms=223000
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
    assert same_credit('Band','BAND') and same_credit('邓紫棋','G.E.M.邓紫棋')
    assert not same_credit('邓紫棋','G.E.M.邓紫棋 / 其他') and not same_credit('Band','Band Cover')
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
    clean = 'online_start=EMPTY_HEALTH_ROUTES_URLS_VARIANTS\nonline_count=50\n' + first
    assert read_slot(1, clean)['status'] == OK
    rejected = clean.replace('PLAYING_AND_ADVANCING', 'NOT_VERIFIED_ERROR')
    rejected += ('\n12:04:01.015  candidate-reject  provider / HTTP 410 · HTTP 410\n'
                 '12:04:03.041  matrix-defer  delayed\n'
                 '12:04:05.000  matrix-revisit  once\n'
                 '12:04:06.000  candidate-reject  provider / HTTP 403 · HTTP 403\n')
    evidence = read_slot(1, rejected)
    assert evidence['status'] == 'NOT_VERIFIED_ERROR' and evidence['probe_http'] == [403, 410]
    assert evidence['deferred'] == evidence['refreshes'] == 1
    assert read_slot(1, clean.replace('count=50', 'count=20'))['status'] == 'INVALID_EVIDENCE'
    assert read_slot(1, clean.replace('EMPTY_HEALTH', 'STALE_HEALTH'))['status'] == 'INVALID_EVIDENCE'
    assert read_slot(2, fixture)['status'] != OK
    for old, new in [('lx-script', 'ready-cache'), ('Media3 READY', 'HTTP 200'), ('周杰伦', 'cover'),
                     ('from_ms=524', 'from_ms=900'), ('223561', '30000'), ('|112', '|111'),
                     ('"playing":true', '"playing":false'), ('INSTRUMENTATION_CODE: -1', 'HARNESS_ERROR')]:
        assert read_slot(3, fixture.replace(old, new))['status'] != OK
    rows = [dict(slot=i, track=track, status=OK) for i, track in enumerate(SONGS, 1)]
    assert qualified(rows) and qualified(rows[:20])
    assert read_slot(3, fixture + '\nINSTRUMENTATION_CODE: -1')['status'] == 'INVALID_EVIDENCE'
    assert read_slot(3, fixture.replace('to_playPickedSong', 'to_stub'))['status'] == 'INVALID_EVIDENCE'
    assert read_slot(3, fixture.replace('CODE: -1', 'CODE: -10'))['status'] == 'INVALID_EVIDENCE'
    final = fixture.replace('稻香', '痴心绝对').replace('周杰伦', '李圣杰').replace('online_slot=3', 'online_slot=30')
    assert read_slot(30, final)['status'] == OK and read_slot(29, final)['status'] != OK
    assert read_slot(30, '00:00:00.000  candidate-reject  X / HTTP 200 · 响应不是音频\n' + final)['non_audio'] == 1
    assert not cohorts(rows[:20]).get('new10')
    rows[2]['status'] = 'NOT_VERIFIED_ERROR'
    assert not qualified(rows[:20]) and not qualified(rows)
    partition = cohorts(rows)
    assert [value['verified'] for value in partition.values()] == [19, 10, 29, 20, 49]
    assert partition['new10']['passed'] and not partition['all30']['passed']
    rows[2]['status'] = OK
    rows[-1]['status'] = 'INVALID_EVIDENCE'
    partition = cohorts(rows)
    assert [value['verified'] for value in partition.values()] == [20, 10, 30, 19, 49]
    assert qualified(rows[:20]) and not qualified(rows)
    assert partition['all50']['invalid'] == [50]
    rows[-1]['status'] = OK
    assert not qualified(rows[:10]) and not qualified(rows[:15])
    for i in range(len(rows)):
        rows[i]['status'] = 'NOT_VERIFIED_ERROR'
        assert not qualified(rows)
        rows[i]['status'] = OK
    rows[2]['slot'] = 1
    assert not qualified(rows)
    print('PASS: exact live player evidence, blocked controls, ordered and cumulative thresholds')


if __name__ == '__main__':
    if sys.argv[1:] == ['--self-test']:
        self_test()
    elif len(sys.argv) == 3 and sys.argv[1] == '--manifest':
        freeze(Path(sys.argv[2]))
    else:
        sys.exit(0 if report(Path(sys.argv[1]), int(sys.argv[2])) else 1)
