"""Build a tintable alpha mask at the original GV70 artwork resolution."""
from pathlib import Path
import numpy as np
from PIL import Image, ImageFilter

root = Path(__file__).parent
w, h = Image.open(root / "profile.png").size
assert (w, h) == (1774, 887)
y, x = np.ogrid[:h, :w]


def curve(points):
    xs, ys = zip(*points)
    kernel = np.exp(-0.5 * (np.arange(-36, 37) / 12)**2)
    return np.convolve(np.interp(x[0], xs, ys), kernel / kernel.sum(), 'same')


def ramp(t):
    t = np.clip(t, 0, 1)
    return t*t*(3-2*t)


# Guide curves locate each reflection in the source artwork.
roof = curve([(110,404),(225,311),(270,268),(300,263),(375,246),
              (450,225),(525,211),(600,200),(700,196),(795,206),
              (900,221),(975,240),(1050,271),(1125,309),(1200,350),(1280,371)])
top = curve([(140,490),(225,407),(300,369),(375,349),(450,343),
             (525,348),(600,362),(675,383),(750,402),(825,413),(900,413),
             (975,403),(1050,394),(1125,388),(1200,380),(1275,376),(1350,370)])
bottom = curve([(126,527),(225,451),(300,417),(375,397),(450,388),
                (525,390),(600,404),(675,420),(750,429),(825,431),(900,425),
                (975,420),(1050,412),(1125,403),(1200,395),(1275,388),
                (1350,387),(1425,392),(1500,400),(1575,414),(1650,438),(1680,457)])
sill = curve([(422,551),(495,529),(562,521),(620,521),(688,529),
              (827,556),(945,572),(1030,574),(1160,565),(1240,550)])

# Start inside the luminous core. Weight by brightness so the faint
# detached filaments do not pull the paint boundary away from the stroke.
rgb = np.asarray(Image.open(root / 'profile.png').convert('RGB'), dtype=float)


def core(guide, above, below):
    weights = np.square(rgb[:, :, 1] / 255) * (y >= guide-above) * (y <= guide+below)
    center = (weights*y).sum(axis=0) / np.maximum(weights.sum(axis=0), 1e-8)
    center = np.where(weights.sum(axis=0) > .02, center, guide)
    return np.convolve(center, np.hanning(15)/7, 'same')


roof_edge = core(roof, 23, 5)
shoulder_edge = core(bottom, np.clip(bottom-top+2, 9, 54), 4)
sill_edge = np.minimum(core(sill, 10, 4), sill - 4)

# Let the upper wash recede before the shoulder so the gold stays distinct.
upper = (ramp((x-125)/205) * ramp((1280-x)/170) * ramp((top-y)/48)
         * ramp((y-roof_edge+2)/4) * (.11 + .43*np.exp(-np.maximum(y-roof,0)/73)))
rear = np.exp(-((x-417)/230)**2)
hood = np.exp(-((x-1350)/260)**2)
d = np.maximum(y-bottom, 0)
body = (ramp((x-126)/150)*ramp((1670-x)/155)*ramp((y-shoulder_edge+3)/6)
        * (.68+.32*rear+.17*hood) * (.23*np.exp(-d/13)
        + .77*np.exp(-(d/(78+41*rear+15*hood))**1.55)))
lower = (ramp((x-422)/145)*ramp((1240-x)/145)*ramp((y-sill_edge+2)/4)
         * .31*np.exp(-(np.maximum(y-sill,0)/27)**1.52))
mask = Image.fromarray((255*np.maximum.reduce([upper,body,lower])).astype('uint8'))
rgba = Image.new('RGBA', (w, h), 'white')
rgba.putalpha(mask.filter(ImageFilter.GaussianBlur(1.5)))
rgba.save(root / 'illumination.png', optimize=True)

# Remove the black matte at soft edges while retaining original brightness.
alpha = rgb.max(axis=2)
straight = np.round(rgb * 255 / np.maximum(alpha[..., None], 1))
ink = Image.fromarray(np.dstack((straight, alpha)).astype('uint8'))
ink.save(root / 'highlights.png', optimize=True)

comparison = Image.new('RGB', (800, 720))
for i, color in enumerate(['#c0293f', '#20685e', '#fafafa']):
    frame = Image.new('RGB', (w, h))
    frame.paste(Image.new('RGB', (w, h), color), mask=rgba.getchannel('A').point(lambda v: v*.88))
    frame.paste(ink, mask=ink)
    comparison.paste(frame.crop((0,120,1774,652)).resize((800,240), Image.Resampling.LANCZOS), (0,i*240))
comparison.save(root / 'comparison.png')
