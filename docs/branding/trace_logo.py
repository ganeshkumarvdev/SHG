"""Trace the supplied two-colour PNG into SVG paths using only Python stdlib."""
from pathlib import Path
import struct
import zlib
from collections import defaultdict

ROOT = Path(__file__).resolve().parent
raw = (ROOT / "SHG_sample_design.png").read_bytes()
w, h, depth, kind, *_ = struct.unpack(">IIBBBBB", raw[16:29])
assert (depth, kind) == (8, 6), "Expected 8-bit RGBA reference"
data = bytearray()
pos = 8
while pos < len(raw):
    n = struct.unpack(">I", raw[pos:pos+4])[0]
    if raw[pos+4:pos+8] == b"IDAT":
        data.extend(raw[pos+8:pos+8+n])
    pos += n + 12
packed = zlib.decompress(data)
rows = []
stride = w * 4
for y in range(h):
    start = y * (stride + 1)
    mode = packed[start]
    row = bytearray(packed[start+1:start+1+stride])
    prev = rows[-1] if rows else bytes(stride)
    for i in range(stride):
        a = row[i-4] if i >= 4 else 0
        b = prev[i]
        c = prev[i-4] if i >= 4 else 0
        if mode == 0: value = 0
        elif mode == 1: value = a
        elif mode == 2: value = b
        elif mode == 3: value = (a+b)//2
        elif mode == 4:
            t = a+b-c
            distances = (abs(t-a), abs(t-b), abs(t-c))
            value = (a,b,c)[distances.index(min(distances))]
        else: raise ValueError("Unsupported PNG filter")
        row[i] = (row[i]+value) & 255
    rows.append(row)


def simplify(points, tolerance=0.7):
    if len(points) < 3: return points
    ax,ay = points[0]; bx,by = points[-1]
    dx,dy = bx-ax,by-ay
    den = dx*dx+dy*dy
    distances = []
    for x,y in points[1:-1]:
        t = max(0,min(1,((x-ax)*dx+(y-ay)*dy)/den)) if den else 0
        distances.append((x-ax-t*dx)**2+(y-ay-t*dy)**2)
    maximum = max(distances, default=0)
    if maximum <= tolerance*tolerance: return [points[0],points[-1]]
    index = distances.index(maximum)+1
    return simplify(points[:index+1],tolerance)[:-1]+simplify(points[index:],tolerance)


def trace(cyan):
    mask = set()
    for y,row in enumerate(rows):
        for x in range(w):
            r,g,b,a = row[4*x:4*x+4]
            if a > 127 and b-r > 45 and ((g > 120 and g-r > 60) if cyan else (g < 110 and r < 110)):
                mask.add((x,y))
    edges = defaultdict(list)
    for x,y in mask:
        if (x,y-1) not in mask: edges[(x,y)].append((x+1,y))
        if (x+1,y) not in mask: edges[(x+1,y)].append((x+1,y+1))
        if (x,y+1) not in mask: edges[(x+1,y+1)].append((x,y+1))
        if (x-1,y) not in mask: edges[(x,y+1)].append((x,y))
    paths = []
    while edges:
        start = min(edges)
        points = [start]
        current = start
        while True:
            nxt = edges[current].pop()
            if not edges[current]: del edges[current]
            points.append(nxt)
            current = nxt
            if current == start: break
        if len(points) < 30: continue
        mid = len(points)//2
        points = simplify(points[:mid+1])[:-1]+simplify(points[mid:])
        paths.append("M"+"L".join(f"{x},{y}" for x,y in points[:-1])+"Z")
    return " ".join(paths)

cyan = trace(True)
navy = trace(False)
mark = f'<path fill="#1AB4DD" fill-rule="evenodd" d="{cyan}"/><path fill="#32358B" fill-rule="evenodd" d="{navy}"/>'
def svg(view,body,title="NammaSHG"):
    return f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="{view}" role="img" aria-labelledby="title"><title id="title">{title}</title>{body}</svg>\n'
for suffix,ink in [("", "#002FA7"),("-dark","#F3F6FA")]:
    (ROOT/f"namma-shg-symbol{suffix}.svg").write_text(svg("0 0 479 458",mark),encoding="utf-8")
    body = f'<g transform="translate(0 6) scale(.23)">{mark}</g><text x="126" y="77" fill="{ink}" font-family="Helvetica Neue,Helvetica,Arial,sans-serif" font-size="48" font-weight="700" letter-spacing="-1.4">Namma<tspan font-weight="400">SHG</tspan></text>'
    (ROOT/f"namma-shg-wordmark{suffix}.svg").write_text(svg("0 0 424 120",body),encoding="utf-8")
body = '<rect width="512" height="512" fill="#FFFFFF"/>'+f'<g transform="translate(64.4 72.8) scale(.8)">{mark}</g>'
(ROOT/"namma-shg-app-icon.svg").write_text(svg("0 0 512 512",body),encoding="utf-8")
print("Created five true SVG assets with traced paths and no embedded images.")
