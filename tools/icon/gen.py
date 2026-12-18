import sys, os
RES = sys.argv[1]
OUT = sys.argv[2]

def rr(x, y, w, h, r, ccw=False):
    f = lambda v: ('%.2f' % v).rstrip('0').rstrip('.')
    if not ccw:
        return (f"M{f(x+r)},{f(y)}H{f(x+w-r)}A{f(r)},{f(r)} 0,0 1 {f(x+w)},{f(y+r)}V{f(y+h-r)}"
                f"A{f(r)},{f(r)} 0,0 1 {f(x+w-r)},{f(y+h)}H{f(x+r)}A{f(r)},{f(r)} 0,0 1 {f(x)},{f(y+h-r)}"
                f"V{f(y+r)}A{f(r)},{f(r)} 0,0 1 {f(x+r)},{f(y)}Z")
    return (f"M{f(x+r)},{f(y)}A{f(r)},{f(r)} 0,0 0 {f(x)},{f(y+r)}V{f(y+h-r)}"
            f"A{f(r)},{f(r)} 0,0 0 {f(x+r)},{f(y+h)}H{f(x+w-r)}A{f(r)},{f(r)} 0,0 0 {f(x+w)},{f(y+h-r)}"
            f"V{f(y+r)}A{f(r)},{f(r)} 0,0 0 {f(x+w-r)},{f(y)}Z")

def circle(cx, cy, r):
    return f"M{cx-r},{cy}A{r},{r} 0,1 1 {cx+r},{cy}A{r},{r} 0,1 1 {cx-r},{cy}Z"

# geometry (108dp canvas, safe circle r=33 around 54,54)
CW, CH, CR = 45, 36, 6          # card
FX, FY = 54 - CW/2, 57 - CH/2     # front card top-left (centre 54,57)
BCX, BCY, BROT = 54, 51, -11    # back card centre / rotation
IN = 3.8                          # frame inset
PX, PY, PW, PH, PR = FX+IN, FY+IN, CW-2*IN, CH-2*IN, 2.5
front = rr(FX, FY, CW, CH, CR)
front_hole = rr(PX, PY, PW, PH, PR, ccw=True)
photo = rr(PX, PY, PW, PH, PR)
back = rr(BCX-CW/2, BCY-CH/2, CW, CH, CR)
x0, y0, x1, y1 = PX, PY, PX+PW, PY+PH
sun = circle(round(x1-8.5,2), round(y0+7.5,2), 4)
mtn_back = f"M{x0},{y1}V{y1-9}L{x0+10},{y0+8.5}L{x0+19},{y1-10.5}L{x0+23.5},{y1-14}L{x1},{y1-4}V{y1}Z"
mtn_front = f"M{x0},{y1}V{y1-3.5}C{x0+6},{y1-8} {x0+12},{y1-10} {x0+18},{y1-8}C{x0+24},{y1-6} {x0+29},{y1-9.5} {x1},{y1-7.5}V{y1}Z"
# clip that removes the front card (+gap) from the back card
G = 1.6
cutout = "M0,0H108V108H0Z" + rr(FX-G, FY-G, CW+2*G, CH+2*G, CR+G, ccw=True)

HDR = ('<?xml version="1.0" encoding="utf-8"?>\n'
       '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
       '    xmlns:aapt="http://schemas.android.com/aapt"\n'
       '    android:width="108dp"\n    android:height="108dp"\n'
       '    android:viewportWidth="108"\n    android:viewportHeight="108">\n')

def grad_path(d, x1_, y1_, x2_, y2_, stops, indent="    "):
    items = "".join(f'{indent}            <item android:offset="{o}" android:color="{c}" />\n' for o, c in stops)
    return (f'{indent}<path android:pathData="{d}">\n'
            f'{indent}    <aapt:attr name="android:fillColor">\n'
            f'{indent}        <gradient android:type="linear" android:startX="{x1_}" android:startY="{y1_}" android:endX="{x2_}" android:endY="{y2_}">\n'
            f'{items}{indent}        </gradient>\n{indent}    </aapt:attr>\n{indent}</path>\n')

def solid(d, color, indent="    ", alpha=None):
    a = f' android:fillAlpha="{alpha}"' if alpha is not None else ''
    return f'{indent}<path android:fillColor="{color}"{a} android:pathData="{d}" />\n'

bg = HDR + "    <!-- Galeria launcher background: violet to teal diagonal gradient -->\n" + \
    grad_path("M0,0H108V108H0Z", 0, 0, 108, 108, [(0, "#FF6D4AFF"), (0.55, "#FF3D6BF2"), (1, "#FF14B8C9")]) + "</vector>\n"

def back_group(inner, indent="    "):
    return (f'{indent}<group>\n{indent}    <clip-path android:pathData="{cutout}" />\n'
            f'{indent}    <group android:pivotX="{BCX}" android:pivotY="{BCY}" android:rotation="{BROT}">\n'
            f'{inner}{indent}    </group>\n{indent}</group>\n')

fg = HDR + "    <!-- Galeria: two stacked photo cards with a sunset landscape. Content stays inside the 66dp safe zone. -->\n"
fg += back_group(solid(back, "#FFFFFFFF", "            ", 0.55))
fg += solid(front, "#FFFFFFFF")
fg += (f'    <group>\n        <clip-path android:pathData="{photo}" />\n')
fg += grad_path(photo, 0, PY, 0, PY+PH, [(0, "#FFFFD27A"), (1, "#FFFF8A80")], "        ")
fg += solid(sun, "#FFFFF6DC", "        ")
fg += solid(mtn_back, "#FF8C7BFF", "        ")
fg += grad_path(mtn_front, 0, y1-10, 0, y1, [(0, "#FF4B3BD6"), (1, "#FF2E2A9E")], "        ")
fg += "    </group>\n</vector>\n"

mono = HDR + "    <!-- Themed-icon (Android 13+) silhouette of the foreground -->\n"
mono += back_group(solid(back, "#FFFFFFFF", "            "))
mono += solid(front + front_hole, "#FFFFFFFF")
mono += f'    <group>\n        <clip-path android:pathData="{photo}" />\n'
mono += solid(sun, "#FFFFFFFF", "        ")
mono += solid(mtn_back, "#FFFFFFFF", "        ", 0.6)
mono += solid(mtn_front, "#FFFFFFFF", "        ")
mono += "    </group>\n</vector>\n"

d = os.path.join(RES, "drawable")
for name, s in [("ic_launcher_background", bg), ("ic_launcher_foreground", fg), ("ic_launcher_monochrome", mono)]:
    open(os.path.join(d, name + ".xml"), "w", newline="\n").write(s)
adaptive = ('<?xml version="1.0" encoding="utf-8"?>\n'
            '<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
            '    <background android:drawable="@drawable/ic_launcher_background" />\n'
            '    <foreground android:drawable="@drawable/ic_launcher_foreground" />\n'
            '    <monochrome android:drawable="@drawable/ic_launcher_monochrome" />\n'
            '</adaptive-icon>\n')
for n in ("ic_launcher", "ic_launcher_round"):
    open(os.path.join(RES, "mipmap-anydpi-v26", n + ".xml"), "w", newline="\n").write(adaptive)
print("written")
