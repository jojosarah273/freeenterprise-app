"""Golbez spellset and equipment configuration."""
import re
import f4c


def _ff4strlen(text):
    return len(re.sub(r'\[.*?\]', '*', text))


def _item_description(name, description, is_weapon=False, is_armor=False,
                      strength=0, percent=0, magic_strength=0,
                      magic_percent=0, metallic=False):
    if is_weapon or is_armor:
        header_left = name
        if is_weapon:
            header_right = f'[$31]{strength}/{percent}%'
        else:
            header_right = f'[$3B]{strength}/{percent}% [$41]{magic_strength}/{magic_percent}%'
        icons = []
        if metallic:
            icons.append(0x8A)
        if icons:
            header_left += '[$cc]' + ''.join(f'[${b:02X}]' for b in icons) + '[$cd]'
        filler = ' ' * (27 - _ff4strlen(header_left) - _ff4strlen(header_right))
        header_text = f'[$00][$fa]{header_left}{filler}{header_right}[$fb][$00][$00]'
    else:
        header_left = name
        filler = ' ' * (27 - _ff4strlen(header_left))
        header_text = f'[$00][$fa]{header_left}{filler}[$fb][$00][$00]'

    lines = [header_text]
    if len(description) == 1:
        lines.append('[$00][$fa]                           [$fb][$00][$00]')
    for line in description:
        line = line.replace('+', '[$cb]').replace('(', '[$cc]').replace(')', '[$cd]')
        lines.append(f'[$00][$fa]{line}{" " * (27 - _ff4strlen(line))}[$fb][$00][$00]')
    while len(lines) < 4:
        lines.append('[$00][$fa]                           [$fb][$00][$00]')

    out = []
    for line in lines:
        if _ff4strlen(line) != 32:
            raise ValueError(f'description line length {_ff4strlen(line)}: {line}')
        out.extend(f4c.encode_text(line))
    return bytes(out)


def apply(env):
    initial_black = [
        '#Fire1', '#Fire2', '#Fire3',
        '#Ice1', '#Ice2', '#Ice3',
        '#Lit1', '#Lit2', '#Lit3',
        '#Virus',
        '#Venom',
        '#Warp'
    ]
    learned_black = [
        (32, '#Psych'),
        (35, '#Drain'),
        (42, '#Quake'),
        (55, '#Meteo'),
        (60, '#Nuke'),
    ]
    learned_text = '\n        '.join(f'{level} {spell}' for level, spell in learned_black)
    env.add_scripts(
        'spellset(#FusoyaWhite) { initial { } }',
        'spellset(#FusoyaBlack) { initial { ' + ' '.join(initial_black) + ' }\n'
        '    learned {\n        ' + learned_text + '\n    }\n}'
    )

    # New dark equipment. Names must be patched explicitly because the item
    # IDs are repurposed from older equipment.
    names = {
        0x20: '[darksword]Abyss',
        0x3D: '[darksword]Void',
        0x6D: '[helmet]Abyss',
        0x71: '[helmet]Void',
        0x8E: '[armor]Void',
        0x8F: '[armor]Abyss',
        0xA1: '[gauntlet]Void',
        0xA9: '[gauntlet]Abyss',
    }
    env.add_scripts(*[f'text(item name ${i:02X}) {{{name}}}' for i, name in names.items()])

    descriptions = {
        0x20: ('Abyss', ['A blade of pure void.', 'It hungers for darkness.']),
        0x3D: ('Void', ['A sword forged from', 'the space between stars.']),
        0x6D: ('Abyss Helm', ['Armor from the abyss.', 'It resists darkness.']),
        0x71: ('Void Helm', ['A helm of void metal.', 'It resists darkness.']),
        0x8E: ('Void Armor', ['Armor of void metal.', 'It resists darkness.']),
        0x8F: ('Abyss Armor', ['Armor from the abyss.', 'It resists darkness.']),
        0xA1: ('Void Gauntlet', ['A gauntlet of void.', 'It resists darkness.']),
        0xA9: ('Abyss Gauntlet', ['A gauntlet of the', 'abyss. Dark power.']),
    }
    stats = {
        0x20: (160, 99, 0, 0, True, False),
        0x3D: (110, 95, 0, 0, True, False),
        0x6D: (12, 0, 8, 5, True, True),
        0x71: (9, 0, 4, 2, True, True),
        0x8E: (16, 0, 6, 2, True, True),
        0x8F: (25, 0, 10, 6, True, True),
        0xA1: (7, 0, 3, 2, True, True),
        0xA9: (10, 0, 7, 4, True, True),
    }
    for item_id, (name, lines) in descriptions.items():
        strength, percent, magic_strength, magic_percent, is_weapon, is_armor = stats[item_id]
        env.meta.setdefault('item_description_overrides', {})[item_id] = _item_description(
            name, lines,
            is_weapon=is_weapon, is_armor=is_armor,
            strength=strength, percent=percent,
            magic_strength=magic_strength, magic_percent=magic_percent,
            metallic=True,
        )
