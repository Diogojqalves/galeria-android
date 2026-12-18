# Convert Android vector drawables to SVG and render previews with resvg.
import sys, os, io, xml.etree.ElementTree as ET
import resvg_py
from PIL import Image, ImageDraw
A = "{http://schemas.android.com/apk/res/android}"
RES, OUT = sys.argv[1], sys.argv[2]
os.makedirs(OUT, exist_ok=True)
cnt = [0]
def col(c):
    c = c.lstrip('#')
    if len(c) == 8: return '#' + c[2:], int(c[:2], 16) / 255
    return '#' + c[-6:], 1.0
def conv(el, defs, override=None):
    out = []
    for ch in el:
        tag = ch.tag
        if tag == 'group':
            rot = float(ch.get(A+'rotation', 0)); px = ch.get(A+'pivotX', '0'); py = ch.get(A+'pivotY', '0')
            tx = ch.get(A+'translateX', '0'); ty = ch.get(A+'translateY', '0')
            tr = f'translate({tx},{ty}) rotate({rot},{px},{py})'
            clip = ''
            cp = ch.find('clip-path')
            if cp is not None:
                cnt[0] += 1; cid = f'c{cnt[0]}'
                defs.append(f'<clipPath id="{cid}"><path d="{cp.get(A+"pathData")}"/></clipPath>')
                clip = f' clip-path="url(#{cid})"'
            out.append(f'<g transform="{tr}"><g{clip}>' + conv(ch, defs, override) + '</g></g>')
        elif tag == 'path':
            d = ch.get(A+'pathData'); alpha = float(ch.get(A+'fillAlpha', 1))
            fill = ch.get(A+'fillColor')
            if fill:
                c, a = col(override or fill); paint = c; alpha *= a
            else:
                g = ch.find('{http://schemas.android.com/aapt}attr/gradient') or ch.find('.//gradient')
                cnt[0] += 1; gid = f'g{cnt[0]}'
                stops = ''.join(f'<stop offset="{i.get(A+"offset")}" stop-color="{col(i.get(A+"color"))[0]}" stop-opacity="{col(i.get(A+"color"))[1]}"/>' for i in g.findall('item'))
                defs.append(f'<linearGradient id="{gid}" gradientUnits="userSpaceOnUse" x1="{g.get(A+"startX")}" y1="{g.get(A+"startY")}" x2="{g.get(A+"endX")}" y2="{g.get(A+"endY")}">{stops}</linearGradient>')
                paint = f'url(#{gid})'
            rule = 'evenodd' if ch.get(A+'fillType') == 'evenOdd' else 'nonzero'
            out.append(f'<path d="{d}" fill="{paint}" fill-opacity="{alpha}" fill-rule="{rule}"/>')
    return ''.join(out)
def svg_of(name):
    root = ET.parse(os.path.join(RES, 'drawable', name + '.xml')).getroot()
    defs = []; body = conv(root, defs)
    return f'<svg xmlns="http://www.w3.org/2000/svg" width="432" height="432" viewBox="0 0 108 108"><defs>{"".join(defs)}</defs>{body}</svg>'
def png(svg):
    return Image.open(io.BytesIO(bytes(resvg_py.svg_to_bytes(svg_string=svg)))).convert('RGBA')
bg = png(svg_of('ic_launcher_background')); fg = png(svg_of('ic_launcher_foreground')); mono = png(svg_of('ic_launcher_monochrome'))
full = Image.alpha_composite(bg, fg)
S = 432
def mask(kind):
    m = Image.new('L', (S, S), 0); dr = ImageDraw.Draw(m)
    # launcher shows the central 72dp of 108dp
    o = S * 18 / 108; e = S - o
    if kind == 'circle': dr.ellipse([o, o, e, e], fill=255)
    else: dr.rounded_rectangle([o, o, e, e], radius=(e - o) * 0.30, fill=255)
    return m
def masked(img, kind, size=192):
    out = Image.new('RGBA', (S, S), (0, 0, 0, 0)); out.paste(img, (0, 0), mask(kind))
    o = int(S * 18 / 108); return out.crop((o, o, S - o, S - o)).resize((size, size), Image.LANCZOS)
dbg = full.copy(); ImageDraw.Draw(dbg).ellipse([S*21/108, S*21/108, S*87/108, S*87/108], outline=(255, 0, 0, 255), width=2)
dbg.resize((216, 216), Image.LANCZOS).save(os.path.join(OUT, 'full-108dp-safezone.png'))
masked(full, 'circle').save(os.path.join(OUT, 'preview-circle.png'))
masked(full, 'squircle').save(os.path.join(OUT, 'preview-squircle.png'))
# themed icon: tinted silhouette on a pastel surface (as Android 13+ shows it)
alpha = mono.split()[3]
tint = Image.new('RGBA', (S, S), (38, 48, 110, 255)); tint.putalpha(alpha)
surf = Image.new('RGBA', (S, S), (214, 222, 255, 255))
masked(Image.alpha_composite(surf, tint), 'circle').save(os.path.join(OUT, 'preview-monochrome.png'))
# small 48dp-ish check on light and dark wallpaper
sheet = Image.new('RGBA', (400, 120), (245, 245, 245, 255)); ImageDraw.Draw(sheet).rectangle([200, 0, 400, 120], fill=(25, 25, 30, 255))
for i, (k, x) in enumerate([('circle', 20), ('squircle', 110), ('circle', 220), ('squircle', 310)]):
    ic = masked(full, k, 72); sheet.alpha_composite(ic, (x, 24))
sheet.save(os.path.join(OUT, 'preview-small-light-dark.png'))
print('rendered')
