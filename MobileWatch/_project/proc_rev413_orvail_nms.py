#!/usr/bin/env python3
"""rev 413 - the 24 Orvail Box / Chest NMs (Aug + Dec 2026 updates).

Run from the project root. Adds each NM to mobs.json and to its zone's NM list
in zoneinfo.json. No page publishes levels, resistances or kits for these yet, so:
  - lv / nmlv / agg / lnk / resp are left ABSENT
  - grid, kit, detection, job and crystal are the FAMILY stamp, taken from a
    same-zone sibling, or the family's most common record where a family is named
Re-running is safe: records are rebuilt, zone rows are replaced in place.
"""
import collections, json, os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import jsonfmt
A = 'app/src/main/assets/'
P, Z = A + 'mobs.json', A + 'zoneinfo.json'
d = json.load(open(P, encoding='utf-8')); M = d['mobs']
z = json.load(open(Z, encoding='utf-8'))
# zone, place, NM, PH name, PH hex, drops, celestite, sibling (or a family name = its most common record)
FIELD = [
 ('Yahse Hunting Grounds', '(J-6/K-6), near Bivouac #1', 'Jolly Twitherym', '', '', 'Ruwa Gauntlets, Egbesu Clogs', 'Fervor', 'twitherym infestation'),
 ('Ceizak Battlegrounds', '(H-9), near Bivouac #1', 'Feral Chapuli', '', '', 'Ruwa Armet, Olorun Gloves', 'Fervor', 'fernfelling chapuli'),
 ('Foret de Hennetiel', '(H-11), near Bivouac #3', 'Spellward Orobon', '', '', 'Ruwa Hose, Nzame Bracers', 'Fervor', 'primordial orobon'),
 ('Foret de Hennetiel', '(J-7/J-8), near Frontier Station', 'Ironshell Craklaw', 'Hoary Craklaw', '039', 'Olorun Harness, Ruwa Hose', 'Regen', 'hoary craklaw'),
 ('Morimar Basalt Fields', '(H-5/H-6), near Bivouac #5, on the lower level', 'Spellward Ameretat', '', '', 'Olorun Mask, Ruwa Leggings', 'Fervor', 'ameretat'),
 ('Morimar Basalt Fields', '(E-7), near Bivouac #4', 'Ironhide Matamata', 'Sinewy Matamata', '176', 'Nzame Braccae, Olorun Mask', 'Sustain', 'sinewy matamata'),
 ('Yorcia Weald', '(H-9), near Bivouac #2', 'Voracious Rafflesia', '', '', 'Egbesu Mitts, Olorun Brais', 'Fervor', 'corpse flower'),
 ('Yorcia Weald', '(J-10), near Bivouac #2', 'Ravenous Snapweed', 'Snapweed', '0A6', 'Olorun Brais, Nzame Jerkin', 'Store TP', 'snapweed'),
 ('Marjami Ravine', '(F-7/F-8/G-7/G-8), near Bivouac #4', 'Elusive Stryx', '', '', 'Olorun Boots, Nzame Visor', 'Fervor', 'stryx'),
 ('Marjami Ravine', '(K-12/L-12), near Bivouac #1', 'Swiftwing Tulfaire', 'Tulfaire', '025', 'Nzame Visor, Egbesu Slops', 'Velocity', 'tulfaire'),
 ('Kamihr Drifts', '(G-8/H-8), near Bivouac #1/#3', 'Fierce Yztarg', '', '', 'Nzame Socks, Egbesu Beret', 'Fervor', 'gnarring yztarg'),
 ('Kamihr Drifts', '(I-11), near Bivouac #2', 'Keenfang Raaz', 'Cicatricose Raaz', '015', 'Ruwa Breastplate, Egbesu Frock', 'Counter', 'cicatricose raaz'),
]
DUNGEON = [
 ('Rala Waterways', '(D-8/9), Map 1', 'Stoneskin Slime', '', '', 'Nero Leggings, Caligo Boots', 'Conceal', 'chalybeous slime'),
 ('Rala Waterways', '(L-6/7), Map 1', 'Resilient Slug', 'New Moon Bats', '056', 'Nero Leggings, Rayless Socks', 'Inhibit', 'plantpassage slug'),
 ('Sih Gates', '(I-8), Map 1', 'Bruteforce Lyngbakr', '', '', 'Slate Mitts, Slate Clogs', 'Conceal', 'Sea Monk'),
 ('Sih Gates', '(I-11), Map 1', 'Belligerent Acuex', 'Fulvous Jagil', '06C', 'Slate Clogs, Nero Breastplate', 'Grit', 'sprightly acuex'),
 ('Moh Gates', '(I-8/9), Map 1', 'Counterspell Leech', '', '', 'Nero Gauntlets, Slate Beret', 'Conceal', 'writhing leech'),
 ('Moh Gates', '(F/G-7), Map 1', 'Ethereal Umbril', 'Disturbed Matamata', '048', 'Slate Beret, Caligo Harness', 'Casting', 'firth umbril'),
 ('Cirdas Caverns', '(D-12), Map 1', 'Swiftstrike Toad', '', '', 'Caligo Gloves, Rayless Visor', 'Conceal', 'Frog'),
 ('Cirdas Caverns', '(F-9), Map 1', 'Everlasting Marolith', 'Tunnel Lizard', '05A', 'Rayless Visor, Slate Frock', 'Refresh', 'asperous marolith'),
 ('Dho Gates', '(H/I-8), Map 1', 'Runic Worm', '', '', 'Nero Armet, Rayless Bracers', 'Conceal', 'crepuscular worm'),
 ('Dho Gates', '(K-7), Map 1', 'Bruiser Crab', 'Firth Umbril', '02F', 'Caligo Mask, Rayless Jerkin', 'Stalwart', 'Crab'),
 ('Woh Gates', '(H-7), Map 2', 'Evanescent Bat', '', '', 'Nero Hose, Caligo Brais', 'Conceal', 'soundsplitter bat'),
 ('Woh Gates', '(F-8, F-9, H-8), Map 2', 'Duskblade Dullahan', 'Bound Twitherym', '0FF', 'Rayless Braccae, Slate Slops', 'Might', 'wayward dullahan'),
]
NEW = {r[2].lower() for r in FIELD + DUNGEON}
KEEP = ('ab', 'det', 'job', 'crys', 'wk', 'st', 'ab_el', 'eco', 'img')
ORDER = ('n', 'fam', 'nm', 'ab', 'det', 'job', 'crys', 'wk', 'st', 'ab_el', 'eco', 'img', 'spawn', 'drops', 'zones', 'content', 'notes')

def modal(fam, key):
    c = collections.Counter(json.dumps(v.get(key), ensure_ascii=False) for k, v in M.items()
                            if v.get('fam') == fam and k not in NEW and v.get(key) is not None)
    if not c: return None
    top, n = c.most_common(1)[0]
    total = sum(1 for k, v in M.items() if v.get('fam') == fam and k not in NEW)
    return json.loads(top) if n * 2 >= total else None

before = json.loads(json.dumps(M)); slugs = {}
for zn in json.load(open(A + 'zones.json', encoding='utf-8'))['zones']: slugs[zn['name']] = zn['slug']
for rows, tag, box, key in ((FIELD, 'Field', 'Treasure Box', 'an Orvail Box Key'),
                            (DUNGEON, 'Dungeon', 'Treasure Chest', 'an Orvail Chest Key')):
    for zone, place, name, ph, hx, drops, cel, src in rows:
        if src in M:
            fam, base = M[src]['fam'], {k: M[src][k] for k in KEEP if k in M[src]}
        else:
            fam, base = src, {k: modal(src, k) for k in KEEP}
        det = modal(fam, 'det')
        if det and det != base.get('det'):
            print('  det', name, base.get('det'), '->', det); base['det'] = det
        spawn = ('Lottery (%s, PH 0x%s) at %s' % (ph, hx, place)) if ph else 'Timed at ' + place
        notes = ['Leaves a locked %s for 3 minutes when defeated.' % box,
                 'Anyone who earned EXP from the kill can open it once for free, but loses that on leaving the area. '
                 'Anyone else, or a second opening, needs %s from Shabi in Western Adoulin (I-9).' % key]
        if tag == 'Field':
            notes.append('Can take 1-2 hours to appear.' if ph else 'Respawns in roughly 20 minutes.')
        rec = dict(base, n=name, fam=fam, nm=True, spawn=spawn,
                   drops='%s, Celestite (%s)' % (drops, cel), zones=[[zone]],
                   content=['Orvail Box NMs: ' + tag], notes=notes)
        M[name.lower()] = {k: rec[k] for k in ORDER if rec.get(k) is not None}
        nms = z[slugs[zone]]['nms'] if 'nms' in z[slugs[zone]] else z[slugs[zone]].setdefault('nms', [])
        row = {'n': name, 'lv': '', 'spawn': spawn, 'drops': rec['drops']}
        at = next((i for i, q in enumerate(nms) if q['n'] == name), None)
        if at is None: nms.append(row)
        else: nms[at] = row

d['mobs'] = M = dict(sorted(M.items())) if list(before) == sorted(before) else M
assert len(NEW) == 24 and NEW <= set(M)
assert all(M[k] == v for k, v in before.items() if k not in NEW)
assert not [k for m in M.values() for k, v in m.items() if v is None]
assert all(k == v['n'].lower() for k, v in M.items() if k in NEW)
for k in NEW:
    assert all(a in d['abilities'] for a in M[k].get('ab', [])), k
    assert not M[k].get('img') or os.path.exists(A + M[k]['img']), k
    assert M[k]['fam'] in d['family_eco']
jsonfmt.dump(d, P); jsonfmt.dump(z, Z)
