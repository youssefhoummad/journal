import struct, sys
# usage: dims.py file.png portrait|landscape
d = open(sys.argv[1], 'rb').read(32)
w, h = struct.unpack('>II', d[16:24])
ok = (h > w) if sys.argv[2] == 'portrait' else (w > h)
print(sys.argv[1], w, h, sys.argv[2], 'OK' if ok else 'FAIL')
sys.exit(0 if ok else 1)
