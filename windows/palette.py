from io import BytesIO
import colorsys
import math
from PIL import Image

Image.MAX_IMAGE_PIXELS = 16_000_000


def checked_image(image_bytes):
    if len(image_bytes) > 8 * 1024 * 1024:
        raise ValueError('Artwork exceeds the size limit')
    source = Image.open(BytesIO(image_bytes), formats=('PNG', 'JPEG', 'WEBP', 'BMP'))
    if source.width * source.height > 16_000_000:
        source.close()
        raise ValueError('Artwork exceeds the pixel limit')
    return source

def luminous(rgb):
    peak=max(rgb)
    if peak==0: return (140,140,140)
    scale=max(140/peak,min(1,235/peak))
    return tuple(min(255,round(value*scale)) for value in rgb)

def extract_palette(image_bytes):
    """Return two vivid but restrained colours from locally available artwork."""
    with checked_image(image_bytes) as source:
        source.thumbnail((96,96))
        image=source.convert('RGB')
        candidates=[]
        neutral=[]
        for count, rgb in image.quantize(colors=12).convert('RGB').getcolors(96*96) or []:
            r,g,b=rgb
            hi=max(rgb); lo=min(rgb)
            saturation=(hi-lo)/max(1,hi)
            lightness=(hi+lo)/2/255
            if lightness>.07: neutral.append((count,rgb))
            if saturation<.25 or lightness<.13 or lightness>.89: continue
            score=count*(.35+saturation)*(.5+lightness)
            candidates.append((score,rgb))
        candidates.sort(reverse=True)
        if not candidates:
            if not neutral: return ('#71757e','#b4b8c0')
            neutral.sort(reverse=True)
            first=neutral[0][1]
            def contrast(rgb): return abs(sum(rgb)-sum(first))
            second=max((rgb for _,rgb in neutral[1:]),key=contrast,default=None)
            if second is None or contrast(second)<90:
                adjustment=75 if sum(first)<360 else -75
                second=tuple(max(35,min(225,value+adjustment)) for value in first)
            return tuple('#%02x%02x%02x'%luminous(rgb) for rgb in (first,second))
        first=candidates[0][1]
        def distance(a,b): return sum((x-y)**2 for x,y in zip(a,b))**.5
        second=next((rgb for _,rgb in candidates[1:] if distance(first,rgb)>75),None)
        if second is None:
            r,g,b=first
            second=(min(255,int(r*.55+45)),min(255,int(g*.65+55)),min(255,int(b*.75+75)))
        return tuple('#%02x%02x%02x'%luminous(rgb) for rgb in (first,second))


def extract_line_color(image_bytes):
    """Choose a vivid colour actually present in the cover, favouring bold accents."""
    with checked_image(image_bytes) as source:
        source.thumbnail((128,128))
        image=source.convert('RGB')
        swatches=image.quantize(colors=24).convert('RGB').getcolors(128*128) or []
    vivid=[]
    neutrals=[]
    for count,rgb in swatches:
        hue,saturation,value=colorsys.rgb_to_hsv(*(channel/255 for channel in rgb))
        if value<.08: continue
        neutrals.append((count*value,rgb))
        if saturation<.24 or value<.18: continue
        score=math.sqrt(count)*saturation**2*(.5+value)
        vivid.append((score,rgb))
    if vivid:
        rgb=max(vivid)[1]
        hue,saturation,value=colorsys.rgb_to_hsv(*(channel/255 for channel in rgb))
        rgb=tuple(round(channel*255) for channel in colorsys.hsv_to_rgb(
            hue,min(1,saturation*1.25),max(.80,value)))
    elif neutrals:
        rgb=luminous(max(neutrals)[1])
    else:
        rgb=(160,160,160)
    return '#%02x%02x%02x'%rgb
