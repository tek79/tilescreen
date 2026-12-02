"""Writes core/Emoji.java's TABLE from the add-on's own lists: drawn_text.EMOJI (emoji -> icon name) and
tile_icons.GLYPHS (name -> codepoint), the first emoji of each icon. Run from the add-on's app folder:
    python3 -I /home/claude/tilescreen/test/emoji_table.py
and paste the rows it prints over TABLE's."""
import sys
sys.path.insert(0, '.')
import drawn_text, tile_icons

PLAIN = {0x2192, 0x2190, 0x2191, 0x2193, 0x2605, 0x2606, 0x2713, 0x2714, 0x2715, 0x266A, 0x266B}

def escaped(s):
    out = ''
    for ch in s:
        cp = ord(ch)
        if cp > 0xFFFF:
            cp -= 0x10000
            out += '\\u%04X\\u%04X' % (0xD800 + (cp >> 10), 0xDC00 + (cp & 0x3FF))
        else:
            out += '\\u%04X' % cp
    return out

first = {}
for emoji, name in drawn_text.EMOJI.items():
    code = tile_icons.GLYPHS.get(name)
    if code and code not in first:
        first[code] = emoji
for code, emoji in sorted(first.items()):
    # A symbol of the first plane is drawn as an emoji with its variation selector; arrows, stars and checks as text.
    shown = emoji if ord(emoji[0]) >= 0x1F000 or ord(emoji[0]) in PLAIN else emoji + '️'
    print(f'        {{0x{code}, "{escaped(shown)}"}},')
