import re, subprocess, sys, time
import xml.etree.ElementTree as ET

def adb(*a):
    return subprocess.check_output(['adb', *a], text=True)

def dump():
    adb('shell', 'uiautomator', 'dump', '/sdcard/ui.xml')
    return ET.fromstring(adb('exec-out', 'cat', '/sdcard/ui.xml'))

def find_id(root, name):
    for n in root.iter('node'):
        if n.get('resource-id', '').endswith(':id/' + name):
            return n
    return None

def find_text(root, text):
    for n in root.iter('node'):
        if (n.get('text') or '').strip() == text:
            return n
    return None

if __name__ == '__main__':
    args = sys.argv[1:]
    mode = 'id'
    if args and args[0] == '--text':      # tap a view by its exact text
        mode = 'text'
        args = args[1:]
    name = args[0]
    frac = float(args[1]) if len(args) > 1 else None   # optional: tap at this fraction of the height of the view
    for _ in range(6):
        root = dump()
        n = find_id(root, name) if mode == 'id' else find_text(root, name)
        if n is not None:
            x1, y1, x2, y2 = map(int, re.findall(r'\d+', n.get('bounds')))
            x, y = (x1 + x2) // 2, (y1 + y2) // 2
            if frac is not None:
                y = int(y1 + (y2 - y1) * frac)
            adb('shell', 'input', 'tap', str(x), str(y))
            time.sleep(2)
            sys.exit(0)
        time.sleep(1.5)
    print('view not found: ' + name, file=sys.stderr)
    sys.exit(1)
