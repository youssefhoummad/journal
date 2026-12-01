import re, subprocess, sys, time
import xml.etree.ElementTree as ET

def adb(*a):
    return subprocess.check_output(['adb', *a], text=True)

def find(name):
    adb('shell', 'uiautomator', 'dump', '/sdcard/ui.xml')
    root = ET.fromstring(adb('exec-out', 'cat', '/sdcard/ui.xml'))
    for n in root.iter('node'):
        if n.get('resource-id', '').endswith(':id/' + name):
            x1, y1, x2, y2 = map(int, re.findall(r'\d+', n.get('bounds')))
            return (x1 + x2) // 2, (y1 + y2) // 2, (x1, y1, x2, y2)
    return None

if __name__ == '__main__':
    name = sys.argv[1]
    frac = float(sys.argv[2]) if len(sys.argv) > 2 else None   # optional: tap at this fraction of the height of the view
    for _ in range(6):
        r = find(name)
        if r:
            x, y, b = r
            if frac is not None:
                y = int(b[1] + (b[3] - b[1]) * frac)
            adb('shell', 'input', 'tap', str(x), str(y))
            time.sleep(2)
            sys.exit(0)
        time.sleep(1.5)
    print('view not found: ' + name, file=sys.stderr)
    sys.exit(1)
