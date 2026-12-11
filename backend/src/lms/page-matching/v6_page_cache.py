"""Byte-bounded, read-only page inputs shared by sequential V6 operations."""
from collections import OrderedDict
from pathlib import Path
import os

import numpy as np


class PageCache:
    def __init__(self, max_bytes, max_pages=2):
        self.max_bytes = max_bytes
        self.max_pages = max_pages
        self.entries = OrderedDict()
        self.bytes = 0
        self.hits = 0
        self.misses = 0

    def clear(self):
        self.entries.clear()
        self.bytes = 0

    def get(self, folder, loader):
        folder = Path(folder).resolve()
        version = tuple((folder / n).stat().st_mtime_ns for n in
                        ('reference.png', 'texture.npy', 'config.json'))
        old = self.entries.pop(folder, None)
        if old:
            self.bytes -= old[2]
            if old[0] == version:
                self.hits += 1
                self.entries[folder] = old
                self.bytes += old[2]
                return old[1]
        self.misses += 1
        value = loader(folder)
        arrays = [x for x in value if isinstance(x, np.ndarray)]
        size = sum(x.nbytes for x in arrays)
        for array in arrays:
            array.flags.writeable = False
        if size <= self.max_bytes and self.max_pages > 0:
            while self.entries and (self.bytes + size > self.max_bytes
                                    or len(self.entries) >= self.max_pages):
                _, (_, _, removed) = self.entries.popitem(last=False)
                self.bytes -= removed
            self.entries[folder] = (version, value, size)
            self.bytes += size
        return value


PAGE_CACHE = PageCache(int(os.environ.get('V6_CACHE_BYTES', str(128 * 1024 * 1024))),
                       int(os.environ.get('V6_CACHE_PAGES', '1')))
