"""v0.5.0: the hand icons over the remote mallets (assets/textures/hand_{l,r}[_off].png), drawn with PIL.
python3 tools/make_hand_icons.py <out_dir>
hand_r: the right hand seen from behind (thumb on the left), gold rim, 「右」; hand_l: mirrored, blue rim, 「左」.
*_off: the same hand in grey with 「举手」 (no hand tracked, or the tracker frozen)."""
import sys
from PIL import Image, ImageDraw, ImageFilter, ImageFont

OUT = sys.argv[1]
S = 4            # supersampling
W = 256
FONT = "/usr/share/fonts/opentype/noto/NotoSansCJK-Bold.ttc"


def hand_mask(size):
    """A raised open right hand from behind: palm, four fingers, the thumb out to the left. White on black."""
    m = Image.new("L", (size, size), 0)
    d = ImageDraw.Draw(m)
    u = size / 256.0
    # palm
    d.rounded_rectangle([78 * u, 92 * u, 182 * u, 196 * u], radius=34 * u, fill=255)
    # wrist
    d.rounded_rectangle([94 * u, 170 * u, 166 * u, 216 * u], radius=18 * u, fill=255)
    # fingers: x centre, top, width
    for cx, top, w in ((92, 40, 24), (118, 26, 25), (144, 30, 25), (168, 50, 22)):
        d.rounded_rectangle([(cx - w / 2) * u, top * u, (cx + w / 2) * u, 120 * u], radius=w / 2 * u, fill=255)
    # thumb, out to the left and up
    thumb = Image.new("L", (size, size), 0)
    td = ImageDraw.Draw(thumb)
    td.rounded_rectangle([72 * u, 74 * u, 100 * u, 170 * u], radius=14 * u, fill=255)
    thumb = thumb.rotate(34, center=(96 * u, 170 * u), resample=Image.BICUBIC)
    m.paste(255, (0, 0), thumb)
    # the thumb's fleshy root joins it to the palm
    d.polygon([(80 * u, 112 * u), (60 * u, 128 * u), (84 * u, 186 * u), (112 * u, 186 * u)], fill=255)
    return m


def icon(right, on):
    size = W * S
    mask = hand_mask(int(size * 0.78))
    if not right:
        mask = mask.transpose(Image.FLIP_LEFT_RIGHT)
    rim = (255, 205, 90) if right else (110, 195, 255)
    fill = (255, 240, 205) if on else (150, 150, 150)
    edge = rim if on else (90, 90, 90)
    img = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    ox = (size - mask.width) // 2
    oy = int(size * 0.0)
    # glow halo when tracked
    if on:
        halo = mask.filter(ImageFilter.MaxFilter(9 * S + 1)).filter(ImageFilter.GaussianBlur(10 * S))
        g = Image.new("RGBA", mask.size, rim + (0,))
        g.putalpha(halo.point(lambda v: int(v * 0.85)))
        img.alpha_composite(g, (ox, oy))
    # outline then fill
    outline = mask.filter(ImageFilter.MaxFilter(5 * S + 1))
    o = Image.new("RGBA", mask.size, (40, 26, 12, 255) if on else (40, 40, 40, 255))
    o.putalpha(outline)
    img.alpha_composite(o, (ox, oy))
    rimimg = Image.new("RGBA", mask.size, edge + (255,))
    rimimg.putalpha(mask.filter(ImageFilter.MinFilter(1)))
    img.alpha_composite(rimimg, (ox, oy))
    inner = mask.filter(ImageFilter.MinFilter(4 * S + 1))
    f = Image.new("RGBA", mask.size, fill + (255,))
    f.putalpha(inner)
    img.alpha_composite(f, (ox, oy))
    # the label under the hand, on a dark pill so it reads over the hall
    d = ImageDraw.Draw(img)
    text = ("右" if right else "左") if on else "举手"
    font = ImageFont.truetype(FONT, int(46 * S), index=0)
    tb = d.textbbox((0, 0), text, font=font)
    tw, th = tb[2] - tb[0], tb[3] - tb[1]
    cx, cy = size // 2, int(size * 0.88)
    pad = 10 * S
    d.rounded_rectangle([cx - tw / 2 - pad, cy - th / 2 - pad, cx + tw / 2 + pad, cy + th / 2 + pad], radius=16 * S,
                        fill=(28, 20, 10, 235) if on else (30, 30, 30, 235), outline=edge + (255,), width=3 * S)
    d.text((cx - tw / 2 - tb[0], cy - th / 2 - tb[1]), text, font=font, fill=(rim if on else (230, 230, 230)) + (255,))
    return img.resize((W, W), Image.LANCZOS)


for right in (True, False):
    for on in (True, False):
        name = f"hand_{'r' if right else 'l'}{'' if on else '_off'}.png"
        icon(right, on).save(f"{OUT}/{name}", optimize=True)
        print(name)
