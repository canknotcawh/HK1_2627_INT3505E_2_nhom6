import numpy as np
import pytest

from v6_page_cache import PageCache


def page(root, name):
    folder = root / name
    folder.mkdir()
    for n in ('reference.png', 'texture.npy', 'config.json'):
        (folder / n).write_bytes(b'input')
    return folder


def test_cache_limits_lru_versions_and_read_only(tmp_path):
    a, b, c = [page(tmp_path, n) for n in 'abc']
    calls = []
    def load(folder):
        calls.append(folder)
        return np.ones(8, dtype=np.float32), {'page': folder.name}
    cache = PageCache(64, 2)
    first = cache.get(a, load)
    assert cache.get(a, load) is first and len(calls) == 1
    with pytest.raises(ValueError):
        first[0][0] = 2
    cache.get(b, load)
    cache.get(a, load)
    cache.get(c, load)
    assert set(cache.entries) == {a, c} and cache.bytes == 64
    (a / 'config.json').write_bytes(b'changed version')
    assert cache.get(a, load) is not first
    cache.clear()
    assert cache.bytes == 0 and not cache.entries


def test_oversized_page_is_not_retained(tmp_path):
    a = page(tmp_path, 'a')
    cache = PageCache(4)
    value = cache.get(a, lambda _: (np.ones(10, dtype=np.float32),))
    assert value[0].size == 10 and cache.bytes == 0 and not cache.entries


def test_cached_inputs_preserve_fingerprint_scores(tmp_path):
    from types import SimpleNamespace
    from benchmark_spread_v6 import watermark, encode
    from benchmark_camera_template import luma
    from spread_v6_test import fingerprint, chroma_preserving
    folder = tmp_path / '1'
    folder.mkdir()
    random = np.random.default_rng(42)
    base = random.integers(30, 220, (512, 512, 3), dtype=np.uint8)
    reference = luma(base)
    texture = np.ones(reference.shape, dtype=np.float32)
    np.save(folder / 'texture.npy', texture)
    key = b'test-key'
    meta = dict(context='test-page', documentId='test', sessions=['a', 'b'], amplitude=3)
    mark = watermark(reference.shape, meta['context'], 'dct', 'a', key=key)
    pixels = chroma_preserving(base, reference, encode(reference, mark, 3, texture, 0))
    aligned = np.dstack([pixels, np.full(reference.shape, 255, np.uint8)])
    args = SimpleNamespace(registry=tmp_path)
    old = fingerprint(args, '1', meta, base, aligned, key, None)
    reference.flags.writeable = False
    texture.flags.writeable = False
    new = fingerprint(args, '1', meta, base, aligned, key, None, reference=reference, texture=texture)
    assert old['top1'] == new['top1'] == 'a'
    assert old['status'] == new['status']
    assert old['scores'] == pytest.approx(new['scores'], abs=1e-6)


def test_resident_protocol_reuses_inputs_and_preserves_issued_pixels(tmp_path):
    import json
    import os
    from pathlib import Path
    import subprocess
    import sys
    from benchmark_camera_template import write

    folder = tmp_path / '1'
    folder.mkdir()
    write(folder / 'reference.png', np.random.default_rng(7).integers(20, 230, (256, 256, 3), dtype=np.uint8))
    np.save(folder / 'texture.npy', np.ones((256, 256), dtype=np.float32))
    (folder / 'config.json').write_text(json.dumps(dict(context='protocol-test', amplitude=3)))
    script = str(Path(__file__).with_name('spread_v6_dev.py'))
    env = dict(os.environ, APP_BOOK_PREVIEW_V6_TEST_KEY='dedicated-worker-test-key-32-bytes',
               V6_MEMORY_BYTES='0', V6_CACHE_BYTES=str(8 << 20), V6_CACHE_PAGES='2')
    expected = tmp_path / 'expected.bmp'
    subprocess.run([sys.executable, script, 'issue', str(folder), '1', 'a', str(expected)],
                   env=env, check=True, timeout=30, capture_output=True)
    process = subprocess.Popen([sys.executable, script, 'serve-v6'], env=env,
                               stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.PIPE,
                               text=True)
    try:
        replies = []
        for index, session in enumerate(['a', 'b', 'a']):
            output = tmp_path / f'actual-{index}.bmp'
            process.stdin.write(json.dumps(dict(id=str(index), args=['issue', str(folder), '1', session, str(output)])) + '\n')
            process.stdin.flush()
            reply = json.loads(process.stdout.readline())
            assert reply['ok'] and reply['id'] == str(index)
            replies.append(reply)
            if session == 'a':
                assert output.read_bytes() == expected.read_bytes()
        assert len({r['pid'] for r in replies}) == 1
        assert replies[-1]['cacheHits'] == 2 and replies[-1]['cacheMisses'] == 1
        assert 0 < replies[-1]['cacheBytes'] <= 8 << 20
        assert (tmp_path / 'actual-0.bmp').read_bytes() != (tmp_path / 'actual-1.bmp').read_bytes()
    finally:
        process.kill()
        process.communicate(timeout=5)
