"""Minimal NBT read/write (gzip'd level.dat), enough to change a few fields."""
import gzip
import struct

END, BYTE, SHORT, INT, LONG, FLOAT, DOUBLE, BYTE_ARRAY, STRING, LIST, COMPOUND, INT_ARRAY, LONG_ARRAY = range(13)


class Tag:
    def __init__(self, type_, value):
        self.type = type_
        self.value = value

    def __repr__(self):
        return f"Tag({self.type}, {self.value!r})"


def _read(f, t):
    if t == BYTE:
        return struct.unpack(">b", f.read(1))[0]
    if t == SHORT:
        return struct.unpack(">h", f.read(2))[0]
    if t == INT:
        return struct.unpack(">i", f.read(4))[0]
    if t == LONG:
        return struct.unpack(">q", f.read(8))[0]
    if t == FLOAT:
        return struct.unpack(">f", f.read(4))[0]
    if t == DOUBLE:
        return struct.unpack(">d", f.read(8))[0]
    if t == BYTE_ARRAY:
        n = struct.unpack(">i", f.read(4))[0]
        return f.read(n)
    if t == STRING:
        n = struct.unpack(">H", f.read(2))[0]
        return f.read(n).decode("utf-8")
    if t == LIST:
        et = f.read(1)[0]
        n = struct.unpack(">i", f.read(4))[0]
        return (et, [_read(f, et) for _ in range(n)])
    if t == COMPOUND:
        d = {}
        while True:
            ct = f.read(1)[0]
            if ct == END:
                return d
            name = _read(f, STRING)
            d[name] = Tag(ct, _read(f, ct))
    if t == INT_ARRAY:
        n = struct.unpack(">i", f.read(4))[0]
        return list(struct.unpack(f">{n}i", f.read(4 * n)))
    if t == LONG_ARRAY:
        n = struct.unpack(">i", f.read(4))[0]
        return list(struct.unpack(f">{n}q", f.read(8 * n)))
    raise ValueError(t)


def _write(f, t, v):
    if t == BYTE:
        f.write(struct.pack(">b", v))
    elif t == SHORT:
        f.write(struct.pack(">h", v))
    elif t == INT:
        f.write(struct.pack(">i", v))
    elif t == LONG:
        f.write(struct.pack(">q", v))
    elif t == FLOAT:
        f.write(struct.pack(">f", v))
    elif t == DOUBLE:
        f.write(struct.pack(">d", v))
    elif t == BYTE_ARRAY:
        f.write(struct.pack(">i", len(v)))
        f.write(v)
    elif t == STRING:
        b = v.encode("utf-8")
        f.write(struct.pack(">H", len(b)))
        f.write(b)
    elif t == LIST:
        et, items = v
        f.write(bytes([et]))
        f.write(struct.pack(">i", len(items)))
        for i in items:
            _write(f, et, i)
    elif t == COMPOUND:
        for name, tag in v.items():
            f.write(bytes([tag.type]))
            _write(f, STRING, name)
            _write(f, tag.type, tag.value)
        f.write(bytes([END]))
    elif t == INT_ARRAY:
        f.write(struct.pack(">i", len(v)))
        f.write(struct.pack(f">{len(v)}i", *v))
    elif t == LONG_ARRAY:
        f.write(struct.pack(">i", len(v)))
        f.write(struct.pack(f">{len(v)}q", *v))


def load(path):
    import io
    with gzip.open(path, "rb") as g:
        f = io.BytesIO(g.read())
    t = f.read(1)[0]
    name = _read(f, STRING)
    return name, _read(f, t)


def save(path, name, root):
    import io
    f = io.BytesIO()
    f.write(bytes([COMPOUND]))
    _write(f, STRING, name)
    _write(f, COMPOUND, root)
    with gzip.open(path, "wb") as g:
        g.write(f.getvalue())
