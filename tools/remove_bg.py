#!/usr/bin/env python3
# remove_bg.py - Remove background from logo PNG images for Android app icon.

import os
import shutil
from collections import Counter
from PIL import Image

# Configuration
SOURCE_LOGO = r"C:\Users\Acer\Downloads\logo.png"
RES_DIR     = r"D:\programs\TouchIT\app\src\main\res"
BACKUP_DIR  = r"D:\programs\TouchIT\tools\icon_backup"
TOOLS_DIR   = r"D:\programs\TouchIT\tools"

DENSITIES = [
    ("mipmap-mdpi",     48),
    ("mipmap-hdpi",     72),
    ("mipmap-xhdpi",    96),
    ("mipmap-xxhdpi",   144),
    ("mipmap-xxxhdpi",  192),
]

FOREGROUND_SIZE = 432  # mipmap-xxxhdpi\ic_launcher_foreground.png
TOLERANCE = 40


def color_distance(c1, c2):
    return ((c1[0] - c2[0]) ** 2 + (c1[1] - c2[1]) ** 2 + (c1[2] - c2[2]) ** 2) ** 0.5


def sample_background_color(img):
    w, h = img.size
    corners = [
        img.getpixel((0, 0)),
        img.getpixel((w - 1, 0)),
        img.getpixel((0, h - 1)),
        img.getpixel((w - 1, h - 1)),
    ]
    most_common = Counter(corners).most_common(1)[0][0]
    return most_common[:3]


def remove_background(img, bg_color, tolerance=TOLERANCE):
    img = img.convert("RGBA")
    pixels = img.load()
    w, h = img.size
    for y in range(h):
        for x in range(w):
            r, g, b, a = pixels[x, y]
            if a == 0:
                continue
            if color_distance((r, g, b), bg_color) <= tolerance:
                pixels[x, y] = (r, g, b, 0)
    return img


def make_square_canvas(img, target_size, pad_fraction=0.10):
    canvas = Image.new("RGBA", (target_size, target_size), (0, 0, 0, 0))
    fit_size = int(target_size * (1.0 - 2.0 * pad_fraction))
    scale = min(fit_size / img.width, fit_size / img.height)
    new_w = max(1, int(img.width * scale))
    new_h = max(1, int(img.height * scale))
    resized = img.resize((new_w, new_h), Image.LANCZOS)
    offset_x = (target_size - new_w) // 2
    offset_y = (target_size - new_h) // 2
    canvas.paste(resized, (offset_x, offset_y), resized)
    return canvas


def make_density_icon(img, size):
    canvas = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    scale = min(size / img.width, size / img.height)
    new_w = max(1, int(img.width * scale))
    new_h = max(1, int(img.height * scale))
    resized = img.resize((new_w, new_h), Image.LANCZOS)
    offset_x = (size - new_w) // 2
    offset_y = (size - new_h) // 2
    canvas.paste(resized, (offset_x, offset_y), resized)
    return canvas


def main():
    if not os.path.isfile(SOURCE_LOGO):
        print(f"ERROR: Source logo not found at {SOURCE_LOGO}")
        return

    print(f"Opening source logo: {SOURCE_LOGO}")
    logo = Image.open(SOURCE_LOGO).convert("RGBA")
    print(f"Logo size: {logo.size[0]} x {logo.size[1]}")

    bg_color = sample_background_color(logo)
    print(f"Detected background color (RGB): {bg_color}")

    cleaned = remove_background(logo, bg_color, TOLERANCE)
    print(f"Background removed with tolerance {TOLERANCE}.")

    os.makedirs(BACKUP_DIR, exist_ok=True)
    os.makedirs(TOOLS_DIR, exist_ok=True)

    for folder_name in os.listdir(RES_DIR):
        folder_path = os.path.join(RES_DIR, folder_name)
        if os.path.isdir(folder_path) and folder_name.startswith("mipmap-"):
            dest = os.path.join(BACKUP_DIR, folder_name)
            if os.path.exists(dest):
                shutil.rmtree(dest)
            shutil.copytree(folder_path, dest)
            print(f"Backed up: {folder_name}")

    fg_path = os.path.join(RES_DIR, "mipmap-xxxhdpi", "ic_launcher_foreground.png")
    if os.path.isfile(fg_path):
        dest = os.path.join(BACKUP_DIR, "ic_launcher_foreground.png")
        shutil.copy2(fg_path, dest)
        print(f"Backed up: mipmap-xxxhdpi\\ic_launcher_foreground.png")

    fg_dir = os.path.join(RES_DIR, "mipmap-xxxhdpi")
    os.makedirs(fg_dir, exist_ok=True)
    fg_img = make_square_canvas(cleaned, FOREGROUND_SIZE, pad_fraction=0.10)
    fg_img.save(fg_path, "PNG")
    print(f"Created: {fg_path} ({FOREGROUND_SIZE} x {FOREGROUND_SIZE})")

    for density, size in DENSITIES:
        density_dir = os.path.join(RES_DIR, density)
        os.makedirs(density_dir, exist_ok=True)

        icon = make_density_icon(cleaned, size)

        out_square = os.path.join(density_dir, "ic_launcher.png")
        icon.save(out_square, "PNG")
        print(f"Created: {out_square} ({size} x {size})")

        out_round = os.path.join(density_dir, "ic_launcher_round.png")
        icon.save(out_round, "PNG")
        print(f"Created: {out_round} ({size} x {size})")

    print("\nDone! All icon PNGs have been regenerated with transparent backgrounds.")


if __name__ == "__main__":
    main()
