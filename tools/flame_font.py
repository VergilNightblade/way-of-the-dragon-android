"""Tạo phông số/chữ có viền lửa nhiều khung hình cho đồng hồ widget.
Gốc: Roboto (SIL Open Font License 1.1), chỉ giữ các ký tự đồng hồ dùng và làm méo đường viền.
Chạy: python3 tools/flame_font.py /đường/dẫn/Roboto[wdth,wght].ttf"""
import sys, math
from fontTools.ttLib import TTFont
from fontTools.varLib.instancer import instantiateVariableFont
from fontTools import subset
from fontTools.pens.recordingPen import DecomposingRecordingPen
from fontTools.pens.basePen import BasePen
from fontTools.pens.ttGlyphPen import TTGlyphPen

FRAMES = 6
CHARS = "0123456789:/, THỨCỦNẬ"
OUT = "app/src/main/res/font/"

class Flat(BasePen):
    """Đổi đường cong thành đa giác dày điểm."""
    def __init__(self, gs): super().__init__(gs); self.cs = []; self.c = []
    def _moveTo(self, p): self.c = [p]
    def _lineTo(self, p):
        a = self.c[-1]; n = max(1, int(math.dist(a, p) / 36))
        self.c += [(a[0] + (p[0]-a[0])*i/n, a[1] + (p[1]-a[1])*i/n) for i in range(1, n+1)]
    def _curveToOne(self, p1, p2, p3):
        a = self.c[-1]; n = max(3, int((math.dist(a, p1)+math.dist(p1, p2)+math.dist(p2, p3)) / 36))
        for i in range(1, n+1):
            t = i/n; u = 1-t
            self.c.append(tuple(u*u*u*a[k] + 3*u*u*t*p1[k] + 3*u*t*t*p2[k] + t*t*t*p3[k] for k in (0, 1)))
    def _closePath(self):
        if len(self.c) > 2:
            if math.dist(self.c[0], self.c[-1]) < 1: self.c.pop()
            self.cs.append(self.c)
        self.c = []
    _endPath = _closePath

def wave(x, y, ph):
    """Nhiễu lặp chu kỳ theo pha ph (0..2π), các sóng trôi lên trên."""
    return (math.sin(x*.031 + y*.017 - ph) * .5 + math.sin(x*.013 - y*.043 + ph + 1.7) * .3
            + math.sin(x*.067 + y*.059 - 2*ph + 4.1) * .2)

def warp(c, amp, ph):
    out = []; n = len(c)
    for i, (x, y) in enumerate(c):
        a, b = c[i-1], c[(i+1) % n]
        tx, ty = b[0]-a[0], b[1]-a[1]; L = math.hypot(tx, ty) or 1
        nx, ny = -ty/L, tx/L                       # TrueType: viền ngoài đi theo chiều kim đồng hồ → pháp tuyến hướng ra
        d = wave(x*.8, y*.8, ph) * 34
        up = max(0.0, ny)                          # mép trên: lưỡi lửa liếm lên
        tongue = max(0.0, math.sin(x*.028 + y*.007 + ph) * math.sin(x*.012 - ph + 2.0)) ** 2
        d += up * tongue * 190
        out.append((x + amp*(nx*d + wave(y*.8, x*.8, ph+2)*8), y + amp*(ny*d)))
    return out

def make(src, name, amp, frame):
    f = TTFont(src)
    instantiateVariableFont(f, {"wght": 500, "wdth": 100}, inplace=True)
    opt = subset.Options(); opt.layout_features = []; opt.hinting = False; opt.name_IDs = [0, 1, 2, 13, 14]
    s = subset.Subsetter(opt); s.populate(text=CHARS); s.subset(f)
    gs = f.getGlyphSet(); glyf = f["glyf"]; new = {}
    ph = 2*math.pi*frame/FRAMES
    for g in f.getGlyphOrder():
        rec = DecomposingRecordingPen(gs); gs[g].draw(rec)
        flat = Flat(gs); rec.replay(flat)
        pen = TTGlyphPen(None)
        for c in flat.cs:
            pts = [(round(x), round(y)) for x, y in warp(c, amp, ph)]
            pen.qCurveTo(*pts, None); pen.closePath()   # toàn điểm điều khiển: viền cong mềm như lửa
        new[g] = pen.glyph()
    for g, gl in new.items():
        glyf[g] = gl; gl.recalcBounds(glyf)
        adv = f["hmtx"][g][0]; f["hmtx"][g] = (adv, getattr(gl, "xMin", 0))
    for r in f["name"].names:
        if r.nameID == 1: r.string = "Wotd Flame"
    for t in ("GSUB", "GPOS", "GDEF", "STAT", "HVAR", "MVAR", "gvar", "fvar", "avar"):
        if t in f: del f[t]
    f.save(OUT + name)

for k in range(FRAMES):
    make(sys.argv[1], f"flame_t{k}.ttf", 1.0, k)    # giờ
    make(sys.argv[1], f"flame_d{k}.ttf", 0.45, k)   # ngày: chữ nhỏ, méo ít hơn
