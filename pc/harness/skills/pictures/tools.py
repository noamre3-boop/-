"""Pictures: looking at their numbers, changing them, drawing."""
import importlib
import subprocess
import sys


def _pillow(part="Image"):
    try:
        return importlib.import_module("PIL." + part)
    except ImportError:
        subprocess.run([sys.executable, "-m", "pip", "install", "--quiet", "pillow"], check=True, capture_output=True)
        importlib.invalidate_caches()
        return importlib.import_module("PIL." + part)


def picture(name):
    """פותח תמונה כאובייקט של Pillow, עם size ועם save. לכל מה ש-change_picture לא עושה."""
    image = _pillow().open(name)
    return _pillow("ImageOps").exif_transpose(image)


def change_picture(name, out, width=0, height=0, gray=False, rotate=0, crop=None, bright=1, contrast=1, blur=0):
    """משנה תמונה ושומר: גודל, שחור לבן, סיבוב, חיתוך (left, top, right, bottom), בהירות, ניגוד, טשטוש. רק width או רק height שומר על היחס."""
    image = picture(name)
    if crop:
        image = image.crop(crop)
    if width or height:
        w, h = image.size
        image = image.resize((int(width or round(w * height / h)), int(height or round(h * width / w))), _pillow().LANCZOS)
    if rotate:
        image = image.rotate(-rotate, expand=True)
    if gray:
        image = image.convert("LA" if "A" in image.getbands() else "L")
    if bright != 1:
        image = _pillow("ImageEnhance").Brightness(image).enhance(bright)
    if contrast != 1:
        image = _pillow("ImageEnhance").Contrast(image).enhance(contrast)
    if blur:
        image = image.filter(_pillow("ImageFilter").GaussianBlur(blur))
    if out.lower().endswith((".jpg", ".jpeg")):
        image = image.convert("RGB")
    image.save(out)
    return f"saved {out}, {image.width}x{image.height}"


def new_picture(width, height, color="white"):
    """תמונה חדשה לציור. מחזיר (image, draw): מציירים עם draw.rectangle, draw.ellipse, draw.line, ושומרים עם image.save("out/שם.png")."""
    image = _pillow().new("RGB", (width, height), color)
    return image, _pillow("ImageDraw").Draw(image)


def draw_on(name, out, shapes):
    """מצייר על תמונה בקריאה אחת. shapes, כל אחד (סוג, נקודות, צבע, עובי): ("arrow", (x1,y1,x2,y2), "red", 8), ("box", ...), ("circle", ...), ("line", ...), ("fill", (x1,y1,x2,y2), "blue"), ("blur", (x1,y1,x2,y2)), ("text", (x,y), "white", 48, "המילים")."""
    import math
    image = picture(name).convert("RGB")
    for shape in shapes:
        kind, at, color, size, words = (list(shape) + ["red", 6, ""])[:5] if len(shape) == 5 else (list(shape) + ["red", 6, ""][len(shape) - 2:])[:5]
        draw = _pillow("ImageDraw").Draw(image)
        if kind == "box":
            draw.rectangle(at, outline=color, width=size)
        elif kind == "fill":
            draw.rectangle(at, fill=color)
        elif kind == "circle":
            draw.ellipse(at, outline=color, width=size)
        elif kind in ("line", "arrow"):
            draw.line(at, fill=color, width=size, joint="curve")
            if kind == "arrow":
                x1, y1, x2, y2 = at[-4:]
                turn, long = math.atan2(y2 - y1, x2 - x1), size * 4
                draw.polygon([(x2 + long * .6 * math.cos(turn), y2 + long * .6 * math.sin(turn))] + [(x2 - long * math.cos(turn + s), y2 - long * math.sin(turn + s)) for s in (.5, -.5)], fill=color)
        elif kind == "blur":
            image.paste(image.crop(at).filter(_pillow("ImageFilter").GaussianBlur(max(size, 14))), (int(at[0]), int(at[1])))
        elif kind == "text":
            fonts = _pillow("ImageFont")
            try:
                font = fonts.truetype("arialbd.ttf", size)
            except OSError:
                font = fonts.load_default(size)
            if any("\u0590" <= c <= "\u05ff" for c in words) and not _pillow("features").check("raqm"):
                words = words[::-1]
            draw.text(at, words, fill=color, font=font, stroke_width=max(1, size // 18), stroke_fill="black")
        else:
            raise ValueError("there is no shape " + str(kind))
    image.save(out)
    return f"saved {out}, {image.width}x{image.height}"
