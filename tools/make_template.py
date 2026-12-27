"""Generate our own empty GameTest structure (no external assets)."""
import gzip
from pathlib import Path
import struct
import sys

def name(kind, key):
    data = key.encode('utf-8')
    return bytes([kind]) + struct.pack('>H', len(data)) + data

def int_tag(key, value):
    return name(3, key) + struct.pack('>i', value)

def list_tag(key, kind, values):
    return name(9, key) + bytes([kind]) + struct.pack('>i', len(values)) + b''.join(values)

root = name(10, '')
root += int_tag('DataVersion', 3955)
root += list_tag('size', 3, [struct.pack('>i', 3)] * 3)
air = name(8, 'Name') + struct.pack('>H', len('minecraft:air')) + b'minecraft:air' + b'\0'
root += list_tag('palette', 10, [air])
root += list_tag('blocks', 10, [])
root += list_tag('entities', 10, [])
root += b'\0'
output = Path(sys.argv[1])
output.parent.mkdir(parents=True, exist_ok=True)
output.write_bytes(gzip.compress(root, mtime=0))
print('Generated empty test structure:', output)
