# The mark

![All sketches and the chosen mark](sheet.png)

A balance (in many languages "saldo") is what is left between what came in and what went out. The mark shows exactly
that: the two halves of one coin, moved apart along an even line. Above the line money comes in, below it goes out, and
the line between them is the balance.

## Why this one

Ten ideas were drawn as vectors and compared at 48, 72 and 192 pixels, on light and dark, in the three shapes launchers
use, and in one colour (`sheet.png`, made from `sketches/`).

- The **lever** says "balance" most directly, but falls apart into four small pieces at 48 pixels.
- The **wallet** is clear, and is what many finance apps already show, often in white on green like here.
- The **banknote** looks like a camera, the **notched coin** like a power button, the **stack** and the **double line**
  like a list, the **pocket** like a bowl. The **wave** wastes most of the space.
- The **coin cut by a line** is close to the chosen one. Moving the halves apart makes it lively, says "in" and "out",
  and keeps it from looking like a half-full circle.

The two halves keep their shape and their line even at 24 pixels in one colour. There are no letters in it, because the
name may still change.

## How it is built

Everything is a whole number of units: radius 8, corners 1, two units between the halves, four to the side. So the mark
is 20 by 18 units and sits exactly on the pixels of a 24 pixel notification symbol. Its shape is the same when turned upside
down, so it looks centred in every mask.

| Colour | Value | Where |
|---|---|---|
| Green | `#0B5E45` | the ground of the mark; start screen, balance card, main button, widget |
| Mint | `#8CDCB9` | the lower half; the green of the dark theme |
| White | `#FFFFFF` | the upper half |

## Another mark

1. Replace `mark.svg`. It needs a square canvas that starts at 0 0 with a small margin around the drawing, and only
   filled paths with colours like `#FFFFFF`: in the drawing program turn strokes and text into outlines first.
2. Run `python3 design/make_icons.py` (needs Pillow: `pip install pillow`). It writes every form:
   launcher icon, themed icon, pictures for Android 7, notification symbol, the mark inside the app, the preview of the
   widget, and `store/icon.png` and `store/featureGraphic.png` for Google Play. The start screen follows by itself.
3. Another green: change `brand` in `app/src/main/res/values/colors.xml` and `Brand` in
   `app/src/main/java/com/youssefsolh/personalwallet/ui/theme/Color.kt`, then run the script again. `ThemeColorsTest`
   says whether everything can still be read.
4. Run the picture tests (`LookPicturesTest`) and look at `look_mark.png` and `look_start_screen.png`.

`python3 design/make_sheet.py` draws the sheet again.
