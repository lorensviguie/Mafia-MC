#!/usr/bin/env python3
"""
Musiques et bruits d'ambiance du Repas de la Mafia, entièrement synthétisés ici (aucun sample extérieur,
donc aucun problème de droits). Appelé par generate.py ; écrit les .ogg et sounds.json dans le pack.

Chaque son est décrit par une fonction qui renvoie un tableau numpy (mono ou stéréo, valeurs -1..1).
Il faut numpy et ffmpeg (encodeur libvorbis).
"""
import json
import subprocess
import tempfile
import wave
from pathlib import Path

import numpy as np

SR = 32000
RNG = np.random.default_rng(1957)


# ======================================================================
# Outils de synthèse
# ======================================================================
def t_axis(dur, sr=SR):
    return np.arange(int(dur * sr)) / sr


def midi(n):
    return 440.0 * 2 ** ((n - 69) / 12)


NOTE = {"C": 0, "C#": 1, "Db": 1, "D": 2, "D#": 3, "Eb": 3, "E": 4, "F": 5, "F#": 6, "Gb": 6,
        "G": 7, "G#": 8, "Ab": 8, "A": 9, "A#": 10, "Bb": 10, "B": 11}


def n(name):
    """'A4' -> numéro MIDI."""
    pitch, octave = name[:-1], int(name[-1])
    return 12 * (octave + 1) + NOTE[pitch]


def fft_filter(x, lo=None, hi=None, sr=SR, slope=1.0):
    """Filtre passe-bande doux dans le domaine fréquentiel (sans déphasage)."""
    spec = np.fft.rfft(x, axis=0)
    f = np.fft.rfftfreq(x.shape[0], 1 / sr)
    gain = np.ones_like(f)
    if hi is not None:
        gain *= 1 / (1 + (f / hi) ** (4 * slope))
    if lo is not None:
        gain *= 1 / (1 + (lo / np.maximum(f, 1e-3)) ** (4 * slope))
    if x.ndim == 2:
        gain = gain[:, None]
    return np.fft.irfft(spec * gain, n=x.shape[0], axis=0)


def reverb(x, seconds=1.8, mix=0.25, sr=SR, bright=5000, seed=0):
    """Réverbération par convolution avec un bruit à décroissance exponentielle."""
    rng = np.random.default_rng(seed)
    length = int(seconds * sr)
    tt = np.arange(length) / sr
    ir = rng.standard_normal(length) * np.exp(-tt * 6.9 / seconds)
    ir = fft_filter(ir, hi=bright, sr=sr)
    ir /= np.sqrt(np.sum(ir ** 2)) + 1e-9
    size = x.shape[0] + length
    nfft = 1 << (size - 1).bit_length()
    def conv(sig):
        return np.fft.irfft(np.fft.rfft(sig, nfft) * np.fft.rfft(ir, nfft), nfft)[:size]
    if x.ndim == 1:
        wet = conv(x)
        dry = np.concatenate([x, np.zeros(length)])
    else:
        wet = np.stack([conv(x[:, c]) for c in range(x.shape[1])], axis=1)
        dry = np.concatenate([x, np.zeros((length, x.shape[1]))])
    return dry * (1 - mix) + wet * mix


def loop_fold(x, length):
    """Replie la queue (réverb) sur le début : la boucle s'enchaîne sans coupure."""
    out = x[:length].copy()
    tail = x[length:]
    k = 0
    while k < tail.shape[0]:
        seg = tail[k:k + length]
        out[:seg.shape[0]] += seg
        k += length
    return out


def place(buf, sig, at, gain=1.0, pan=0.0):
    """Ajoute sig dans buf (stéréo) à la seconde `at`, panoramique -1..1."""
    i = int(at * SR)
    if i >= buf.shape[0]:
        return
    sig = sig[: buf.shape[0] - i]
    left = np.cos((pan + 1) * np.pi / 4)
    right = np.sin((pan + 1) * np.pi / 4)
    buf[i:i + sig.shape[0], 0] += sig * gain * left
    buf[i:i + sig.shape[0], 1] += sig * gain * right


def place_mono(buf, sig, at, gain=1.0):
    i = int(at * SR)
    if i >= buf.shape[0]:
        return
    sig = sig[: buf.shape[0] - i]
    buf[i:i + sig.shape[0]] += sig * gain


def env(tt, attack=0.005, decay=0.5):
    a = np.clip(tt / attack, 0, 1)
    return a * np.exp(-tt / decay)


def fade(x, fin=0.01, fout=0.05, sr=SR):
    x = x.copy()
    a, b = int(fin * sr), int(fout * sr)
    if a:
        x[:a] *= np.linspace(0, 1, a)[:, None] if x.ndim == 2 else np.linspace(0, 1, a)
    if b:
        x[-b:] *= np.linspace(1, 0, b)[:, None] if x.ndim == 2 else np.linspace(1, 0, b)
    return x


def mix(*sigs):
    """Additionne des signaux mono de longueurs différentes."""
    size = max(x.shape[0] for x in sigs)
    out = np.zeros(size)
    for x in sigs:
        out[:x.shape[0]] += x
    return out


def normalize(x, peak=0.89):
    m = np.max(np.abs(x))
    return x if m == 0 else x * (peak / m)


# ---------------------------- instruments -----------------------------
def epiano(note, dur, vel=0.6):
    f = midi(note)
    tt = t_axis(dur + 1.2)
    e = env(tt, 0.003, 0.9) * np.clip((dur + 0.15 - tt) / 0.15, 0, 1) ** 0.5
    tone = (np.sin(2 * np.pi * f * tt) + 0.25 * np.sin(2 * np.pi * 2 * f * tt) * np.exp(-tt * 3)
            + 0.08 * np.sin(2 * np.pi * 14.1 * f * tt) * np.exp(-tt * 40))
    trem = 1 + 0.08 * np.sin(2 * np.pi * 4.5 * tt)
    return tone * e * trem * vel


def bass(note, dur, vel=0.8):
    f = midi(note)
    tt = t_axis(dur + 0.1)
    e = env(tt, 0.008, 0.6) * np.clip((dur + 0.08 - tt) / 0.08, 0, 1)
    tone = np.sin(2 * np.pi * f * tt) + 0.35 * np.sin(2 * np.pi * 2 * f * tt) + 0.1 * np.sin(2 * np.pi * 3 * f * tt)
    thump = np.sin(2 * np.pi * f * 0.5 * tt) * np.exp(-tt * 30) * 0.3
    return (tone + thump) * e * vel


def brush(dur=0.18, vel=0.25, seed=0):
    rng = np.random.default_rng(seed)
    tt = t_axis(dur)
    noise = fft_filter(rng.standard_normal(tt.size), lo=1500, hi=9000)
    return noise * np.clip(tt / 0.03, 0, 1) * np.exp(-tt / (dur / 3)) * vel


def ride(vel=0.18, seed=0):
    rng = np.random.default_rng(seed)
    tt = t_axis(1.2)
    metal = sum(np.sin(2 * np.pi * f * tt + rng.uniform(0, 6)) for f in (3150, 4270, 5340, 6810, 8200))
    noise = fft_filter(rng.standard_normal(tt.size), lo=5000)
    return (metal * 0.12 + noise * 0.2) * np.exp(-tt * 5) * env(tt, 0.001, 10) * vel


def pluck(note, dur, bright=0.5, vel=0.6, seed=0):
    """Corde pincée (Karplus-Strong vectorisé par période)."""
    rng = np.random.default_rng(seed)
    f = midi(note)
    period = max(2, int(round(SR / f)))
    total = int((dur + 0.3) * SR)
    y = np.zeros(total + period + 1)
    y[:period + 1] = fft_filter(rng.uniform(-1, 1, period * 4), hi=2000 + 8000 * bright)[:period + 1]
    damp = 0.996 if note < 60 else 0.993
    i = period + 1
    while i < total:
        block = min(period, total - i)
        y[i:i + block] = damp * 0.5 * (y[i - period:i - period + block] + y[i - period - 1:i - period - 1 + block])
        i += block
    out = y[:total]
    tt = t_axis(out.size / SR)
    out *= np.clip((dur + 0.25 - tt) / 0.25, 0, 1)
    return out * vel


def strings(notes, dur, vel=0.3, attack=0.8, seed=0):
    """Nappe de cordes : scies désaccordées filtrées."""
    rng = np.random.default_rng(seed)
    tt = t_axis(dur)
    out = np.zeros(tt.size)
    for note in notes:
        f = midi(note)
        for det in (-0.12, 0.0, 0.11):
            ff = f * 2 ** (det / 12)
            phase = rng.uniform(0, 1)
            saw = 2 * ((ff * tt + phase) % 1) - 1
            vib = 1 + 0.003 * np.sin(2 * np.pi * 5.2 * tt + rng.uniform(0, 6))
            out += saw * vib
    out = fft_filter(out, hi=1800)
    e = np.clip(tt / attack, 0, 1) * np.clip((dur - tt) / max(0.3, attack / 2), 0, 1)
    return out * e * vel / (3 * len(notes))


def bell(f, dur=4.0, vel=0.6):
    tt = t_axis(dur)
    partials = [(0.5, 1.0, 0.9), (1.0, 0.8, 1.6), (1.19, 0.5, 2.2), (1.5, 0.45, 2.6), (2.0, 0.35, 3.2),
                (2.52, 0.25, 4.0), (3.0, 0.2, 5.0), (4.07, 0.12, 7.0)]
    out = sum(a * np.sin(2 * np.pi * f * r * tt) * np.exp(-tt * d / dur * 2) for r, a, d in partials)
    return out * env(tt, 0.002, 100) * vel


# ======================================================================
# Musiques
# ======================================================================
def music_aperitif():
    """Lounge jazz en ré mineur, 100 bpm, 16 mesures (boucle)."""
    bpm = 100
    beat = 60 / bpm
    bar = 4 * beat
    bars = 16
    length = int(bars * bar * SR)
    buf = np.zeros((length + 3 * SR, 2))
    # (fondamentale de la basse, notes du piano)
    prog = [("D2", ["F3", "A3", "C4", "E4"]), ("G2", ["F3", "B3", "E4", "A4"]), ("C2", ["E3", "G3", "B3", "D4"]),
            ("A2", ["G3", "C#4", "E4", "Bb4"]), ("D2", ["F3", "A3", "C4", "E4"]), ("Bb2", ["Ab3", "D4", "F4", "C5"]),
            ("E2", ["D3", "G3", "Bb3", "D4"]), ("A2", ["G3", "C#4", "F4", "Bb4"])]
    melody_a = [("A4", 0, 1.5), ("F4", 1.5, 0.5), ("E4", 2, 1), ("D4", 3, 1),
                ("E4", 4, 0.5), ("F4", 4.5, 0.5), ("A4", 5, 1), ("C5", 6, 2),
                ("B4", 8, 1.5), ("G4", 9.5, 0.5), ("E4", 10, 2), ("D4", 12.5, 0.5), ("E4", 13, 0.5),
                ("G4", 13.5, 0.5), ("Bb4", 14, 1), ("A4", 15, 1),
                ("D5", 16, 1.5), ("C5", 17.5, 0.5), ("A4", 18, 1), ("F4", 19, 1),
                ("Ab4", 20, 1), ("F4", 21, 0.5), ("D4", 21.5, 0.5), ("C4", 22, 2),
                ("D4", 24, 0.5), ("F4", 24.5, 0.5), ("G4", 25, 1), ("Bb4", 26, 1.5), ("A4", 27.5, 0.5),
                ("G4", 28, 0.5), ("E4", 28.5, 0.5), ("C#4", 29, 1), ("D4", 30, 2)]
    for b in range(bars):
        root, chord = prog[b % 8]
        t0 = b * bar
        r = n(root)
        # Basse marchante
        walk = [r, r + 7, r + 12 if b % 2 else r + 10, r + 7 - (1 if b % 3 == 0 else 0)]
        for k, note in enumerate(walk):
            place(buf, bass(note, beat * 0.92, 0.55), t0 + k * beat, pan=-0.1)
        # Piano : accords syncopés
        for at, dur, vel in ((beat * 1.66, beat * 0.9, 0.18), (beat * 3.66, beat * 0.5, 0.14)) if b % 2 == 0 else \
                ((0, beat * 1.4, 0.2), (beat * 2.66, beat * 1.2, 0.15)):
            for k, note in enumerate(chord):
                place(buf, epiano(n(note), dur, vel), t0 + at + k * 0.008, pan=0.25)
        # Batterie aux balais
        for k in range(4):
            place(buf, ride(0.10 if k % 2 == 0 else 0.07, seed=b * 4 + k), t0 + k * beat, pan=0.4)
            if k % 2 == 1:
                place(buf, brush(0.25, 0.15, seed=b * 9 + k), t0 + k * beat, pan=-0.3)
            place(buf, ride(0.05, seed=100 + b * 4 + k), t0 + k * beat + 0.66 * beat, pan=0.4)
    # Mélodie (vibraphone doux), deux fois, la seconde moitié à l'octave au second passage
    for rep in range(2):
        for name, at, dur in melody_a:
            note = n(name) + (12 if rep == 1 and at >= 16 else 0)
            seconds = dur * beat * 0.9
            tone = mix(epiano(note, seconds, 0.22), bell(midi(note), seconds + 1.0, 0.03))
            place(buf, tone, rep * 8 * bar + at * beat, pan=0.05)
    return finish(buf, 2.2, 0.22, 1)


def music_diner():
    """Valse sicilienne en la mineur : guitare en arpèges, mandoline en trémolo, nappe de cordes. 84 bpm."""
    beat = 60 / 84
    bar = 3 * beat
    chords = ["Am", "Am", "Dm", "Dm", "E7", "E7", "Am", "Am", "F", "F", "Dm", "Dm", "E7", "E7", "Am", "A7",
              "Dm", "Dm", "Am", "Am", "E7", "E7", "Am", "Am"]
    shapes = {"Am": ("A2", ["E3", "A3", "C4"]), "Dm": ("D3", ["F3", "A3", "D4"]), "E7": ("E2", ["D3", "G#3", "B3"]),
              "F": ("F2", ["F3", "A3", "C4"]), "A7": ("A2", ["E3", "G3", "C#4"])}
    pads = {"Am": ["A3", "C4", "E4"], "Dm": ["D4", "F4", "A4"], "E7": ["G#3", "B3", "D4"], "F": ["A3", "C4", "F4"],
            "A7": ["G3", "C#4", "E4"]}
    bars = len(chords)
    length = int(bars * bar * SR)
    buf = np.zeros((length + 3 * SR, 2))
    for b, c in enumerate(chords):
        root, upper = shapes[c]
        t0 = b * bar
        place(buf, pluck(n(root), beat * 1.5, 0.35, 0.5, seed=b), t0, pan=-0.2)
        for k in (1, 2):
            for j, note in enumerate(upper):
                place(buf, pluck(n(note), beat * 0.8, 0.5, 0.22, seed=b * 10 + k * 3 + j), t0 + k * beat + j * 0.012, pan=-0.25)
        if b % 2 == 0:
            place(buf, strings([n(x) for x in pads[c]], 2 * bar, 0.16, attack=1.2, seed=b), t0, pan=0.0)
    # Mélodie à la mandoline (trémolo), notes longues
    melody = [("E5", 0, 3), ("C5", 3, 2), ("B4", 5, 1), ("A4", 6, 3), ("F5", 9, 3), ("E5", 12, 2), ("D5", 14, 1),
              ("B4", 15, 3), ("G#4", 18, 2), ("A4", 20, 1), ("B4", 21, 3), ("C5", 24, 2), ("B4", 26, 1), ("A4", 27, 6),
              ("A4", 33, 2), ("C5", 35, 1), ("F5", 36, 3), ("E5", 39, 2), ("D5", 41, 1), ("D5", 42, 3),
              ("F5", 45, 2), ("E5", 47, 1), ("E5", 48, 3), ("D5", 51, 2), ("B4", 53, 1), ("C5", 54, 3), ("B4", 57, 2), ("A4", 59, 1),
              ("A4", 60, 3), ("C#5", 63, 2), ("E5", 65, 1)]
    for i, (name, at, dur) in enumerate(melody):
        seconds = dur * beat
        step = 1 / 13.0  # trémolo
        k = 0
        while k * step < seconds - 0.02:
            vel = 0.17 if k % 2 == 0 else 0.13
            place(buf, pluck(n(name), step * 1.2, 0.85, vel, seed=i * 50 + k), at * beat + k * step, pan=0.3)
            k += 1
    return finish(buf, 2.6, 0.28, 2)


def music_tension():
    """Battement de cœur, bourdon grave, cordes dissonantes. Pour le départ et la coupure de courant."""
    beat = 60 / 64
    bars = 12
    length = int(bars * 4 * beat * SR)
    buf = np.zeros((length + 3 * SR, 2))
    drone = strings([n("D2"), n("A2")], length / SR + 0.5, 0.35, attack=2.0, seed=3)
    place(buf, drone, 0, pan=0)
    for b in range(bars):
        t0 = b * 4 * beat
        for k in range(4):
            tt = t_axis(0.35)
            thump = np.sin(2 * np.pi * (55 * np.exp(-tt * 8) + 38) * tt) * env(tt, 0.004, 0.12)
            place(buf, thump * 0.9, t0 + k * beat, pan=0)
            place(buf, thump * 0.55, t0 + k * beat + 0.28, pan=0)
        if b % 4 == 2:
            place(buf, strings([n("Eb5"), n("D5")], 4 * beat * 2, 0.12, attack=3.0, seed=10 + b), t0, pan=0.3)
        if b % 4 == 3:
            tt = t_axis(2.5)
            noise = fft_filter(RNG.standard_normal(tt.size), hi=180)
            place(buf, noise * env(tt, 0.01, 0.6) * 0.5 + np.sin(2 * np.pi * 49 * tt) * env(tt, 0.005, 0.8) * 0.7, t0, pan=-0.1)
    return finish(buf, 3.0, 0.3, 3)


def music_revelation():
    """Montée orchestrale puis accord final, pour l'écran de révélation."""
    dur = 9.0
    buf = np.zeros((int((dur + 3) * SR), 2))
    place(buf, strings([n("D3"), n("A3"), n("D4"), n("F4")], 5.0, 0.5, attack=4.0, seed=4), 0)
    place(buf, strings([n("Bb2"), n("F3"), n("D4"), n("Bb4")], 2.0, 0.6, attack=0.2, seed=5), 4.6)
    place(buf, strings([n("D2"), n("A3"), n("D4"), n("F#4"), n("A4")], 4.2, 0.7, attack=0.1, seed=6), 6.4)
    tt = t_axis(3.0)
    boom = np.sin(2 * np.pi * (70 * np.exp(-tt * 4) + 36) * tt) * env(tt, 0.003, 0.9)
    place(buf, boom, 6.4)
    place(buf, bell(midi(n("D5")), 3.5, 0.25), 6.4, pan=0.3)
    return normalize(fade(reverb(buf, 3.0, 0.3, seed=4), 0.01, 1.0), 0.85)


# ======================================================================
# Sons d'events
# ======================================================================
def ev_cloche():
    """Cloche du dîner : trois coups."""
    buf = np.zeros(int(6 * SR))
    for k, (note, at) in enumerate((("G4", 0.0), ("E4", 0.7), ("C4", 1.4))):
        place_mono(buf, bell(midi(n(note)), 4.0, 0.6), at)
    return normalize(reverb(buf, 2.0, 0.3, seed=5)[: int(6 * SR)], 0.85)


def glass_clink(seed=0):
    rng = np.random.default_rng(seed)
    tt = t_axis(1.6)
    f = rng.uniform(1900, 2900)
    tone = sum(a * np.sin(2 * np.pi * f * r * tt) * np.exp(-tt * d) for r, a, d in ((1, 1, 3), (1.004, 0.6, 3.2), (2.71, 0.35, 6), (5.1, 0.15, 12)))
    click = fft_filter(rng.standard_normal(tt.size), lo=3000) * np.exp(-tt * 300) * 0.4
    return (tone + click) * env(tt, 0.0008, 100)


def ev_toast():
    """Les verres s'entrechoquent autour de la table, puis un petit brouhaha."""
    buf = np.zeros(int(4 * SR))
    for k in range(9):
        place_mono(buf, glass_clink(seed=k), 0.15 + k * 0.13 + RNG.uniform(0, 0.08), 0.35 + RNG.uniform(0, 0.25))
    place_mono(buf, crowd(3.0, voices=10, seed=7, laugh=True) * 0.5, 1.0)
    return normalize(fade(reverb(buf, 1.4, 0.2, seed=6)[: int(4 * SR)], 0.005, 0.8), 0.85)


def ev_mort():
    """Coup sourd et cordes stridentes."""
    dur = 4.5
    buf = np.zeros(int(dur * SR))
    tt = t_axis(dur)
    hit = np.sin(2 * np.pi * (60 * np.exp(-tt * 5) + 32) * tt) * env(tt, 0.002, 0.7)
    place_mono(buf, hit, 0)
    cluster = sum(epiano(n(x), 2.5, 0.35) for x in ("C2", "C#2", "G2"))
    place_mono(buf, cluster, 0)
    tt2 = t_axis(2.2)
    f = 1300 * 2 ** (tt2 * 0.6)
    screech = (2 * ((np.cumsum(f) / SR) % 1) - 1) * np.clip(tt2 / 0.05, 0, 1) * np.exp(-tt2 * 1.4)
    place_mono(buf, fft_filter(screech, lo=800, hi=5000) * 0.35, 0.05)
    return normalize(fade(reverb(buf, 2.4, 0.3, seed=7)[: int(dur * SR)], 0.002, 0.8), 0.85)


def ev_coupure():
    """Le courant saute : claquement, ronflement qui s'éteint."""
    dur = 3.0
    tt = t_axis(dur)
    f = 100 * np.exp(-tt * 1.3) + 22
    phase = 2 * np.pi * np.cumsum(f) / SR
    hum = (np.sin(phase) + 0.5 * np.sin(2 * phase) + 0.3 * np.sin(3 * phase)) * np.exp(-tt * 1.1)
    clunk = fft_filter(RNG.standard_normal(tt.size), hi=1500) * np.exp(-tt * 40) * 1.2
    spark = fft_filter(RNG.standard_normal(tt.size), lo=3000) * np.exp(-tt * 25) * (RNG.random(tt.size) > 0.6) * 0.6
    return normalize(fade(reverb(hum * 0.6 + clunk + spark, 1.5, 0.25, seed=8)[: tt.size], 0.001, 0.4), 0.85)


def ev_lumiere():
    """Le courant revient : grésillement puis ronronnement qui monte."""
    dur = 2.2
    tt = t_axis(dur)
    f = 30 + 70 * (1 - np.exp(-tt * 2.5))
    phase = 2 * np.pi * np.cumsum(f) / SR
    hum = (np.sin(phase) + 0.4 * np.sin(2 * phase)) * np.clip(tt / 0.8, 0, 1)
    flicker = (np.sin(2 * np.pi * 9 * tt) > 0.2) * np.exp(-tt * 1.5)
    buzz = fft_filter(RNG.standard_normal(tt.size), lo=2000, hi=7000) * flicker * 0.3
    return normalize(fade(hum * 0.5 + buzz, 0.01, 0.5), 0.5)


def ev_sirenes():
    """Sirènes de police au loin (deux tons), qui approchent."""
    dur = 9.0
    tt = t_axis(dur)
    out = np.zeros(tt.size)
    for k, (lo, hi, offset) in enumerate(((435, 580, 0.0), (440, 586, 0.31))):
        tone = np.where(((tt + offset) % 1.0) < 0.5, lo, hi).astype(float)
        tone = fft_filter(tone, hi=12)  # adoucit les transitions
        phase = 2 * np.pi * np.cumsum(tone) / SR
        sq = np.tanh(3 * np.sin(phase))
        out += sq * (0.4 + 0.6 * tt / dur)
    out = fft_filter(out, lo=300, hi=2200)
    out = reverb(out, 3.0, 0.5, seed=9)[: tt.size]
    return normalize(fade(out, 1.5, 1.5), 0.8)


# ======================================================================
# Ambiances de pièces (mono, positionnées dans la pièce)
# ======================================================================
def crowd(dur, voices=16, seed=0, laugh=False):
    """Brouhaha d'invités : voix synthétiques (bruit filtré modulé par des syllabes)."""
    rng = np.random.default_rng(seed)
    tt = t_axis(dur)
    out = np.zeros(tt.size)
    for v in range(voices):
        pitch = rng.uniform(95, 230)
        phase = 2 * np.pi * np.cumsum(pitch * (1 + 0.08 * np.sin(2 * np.pi * rng.uniform(0.2, 0.6) * tt))) / SR
        glott = np.tanh(4 * np.sin(phase))
        formant = fft_filter(glott + 0.3 * rng.standard_normal(tt.size), lo=rng.uniform(250, 450), hi=rng.uniform(1800, 3000))
        rate = rng.uniform(3.5, 6.0)
        syll = np.clip(np.sin(2 * np.pi * rate * tt + rng.uniform(0, 6)), 0, 1) ** 1.5
        phrases = np.clip(np.sin(2 * np.pi * rng.uniform(0.08, 0.25) * tt + rng.uniform(0, 6)) + 0.3, 0, 1)
        out += formant * syll * phrases * rng.uniform(0.4, 1.0)
    if laugh:
        for k in range(3):
            at = rng.uniform(0.2, dur - 1)
            lt = t_axis(0.9)
            ha = np.clip(np.sin(2 * np.pi * 6 * lt), 0, 1) * np.exp(-lt * 2)
            ph = 2 * np.pi * np.cumsum(rng.uniform(180, 300) * (1 - 0.2 * lt)) / SR
            place_mono(out, fft_filter(np.tanh(3 * np.sin(ph)), lo=400, hi=3000) * ha * 1.5, at)
    out = fft_filter(out, lo=150, hi=3500)
    return normalize(out, 0.6)


# ---------------------------- instruments solistes --------------------
def trumpet(note, dur, vel=0.3):
    """Trompette bouchée."""
    f = midi(note)
    tt = t_axis(dur + 0.12)
    vib = 1 + 0.006 * np.clip((tt - 0.25) / 0.3, 0, 1) * np.sin(2 * np.pi * 5.3 * tt)
    scoop = 1 - 0.03 * np.exp(-tt * 25)
    ph = 2 * np.pi * np.cumsum(f * vib * scoop) / SR
    tone = sum(a * np.sin(k * ph) for k, a in ((1, 0.5), (2, 0.7), (3, 0.9), (4, 0.6), (5, 0.45), (6, 0.25), (7, 0.15)))
    e = np.clip(tt / 0.04, 0, 1) * np.clip((dur + 0.12 - tt) / 0.12, 0, 1) * (0.75 + 0.25 * np.exp(-tt * 4))
    return fft_filter(tone, lo=500, hi=2600) * e * vel * 0.5


def flute(note, dur, vel=0.3, seed=0):
    rng = np.random.default_rng(seed)
    f = midi(note)
    tt = t_axis(dur + 0.15)
    ph = 2 * np.pi * np.cumsum(f * (1 + 0.005 * np.clip(tt / 0.4, 0, 1) * np.sin(2 * np.pi * 4.8 * tt))) / SR
    air = fft_filter(rng.standard_normal(tt.size), lo=f, hi=f * 4) * 0.05
    e = np.clip(tt / 0.07, 0, 1) * np.clip((dur + 0.15 - tt) / 0.15, 0, 1)
    return (np.sin(ph) + 0.22 * np.sin(2 * ph) + 0.08 * np.sin(3 * ph) + air) * e * vel


def accordion(note, dur, vel=0.2):
    f = midi(note)
    tt = t_axis(dur + 0.08)
    out = sum(2 * ((f * d * tt) % 1) - 1 for d in (1.0, 1.006, 0.5))
    e = np.clip(tt / 0.03, 0, 1) * np.clip((dur + 0.08 - tt) / 0.08, 0, 1)
    return fft_filter(out, lo=200, hi=2400) * e * (1 + 0.1 * np.sin(2 * np.pi * 6 * tt)) * vel * 0.35


def violin(note, dur, vel=0.25):
    f = midi(note)
    tt = t_axis(dur + 0.1)
    vib = 1 + 0.008 * np.clip(tt / 0.35, 0, 1) * np.sin(2 * np.pi * 5.8 * tt)
    saw = 2 * ((np.cumsum(f * vib) / SR) % 1) - 1
    e = np.clip(tt / 0.09, 0, 1) * np.clip((dur + 0.1 - tt) / 0.1, 0, 1)
    return fft_filter(saw, lo=250, hi=3000) * e * vel * 0.8


def piano(note, dur, vel=0.4):
    f = midi(note)
    tt = t_axis(dur + 1.0)
    out = sum(np.sin(2 * np.pi * f * k * np.sqrt(1 + 0.0004 * k * k) * tt) * np.exp(-tt * (0.8 + 0.5 * k)) / k ** 1.3
              for k in range(1, 8))
    return out * np.clip(tt / 0.004, 0, 1) * np.clip((dur + 1.0 - tt) / 0.8, 0, 1) * vel


CHORDS = {"m7": (0, 3, 7, 10), "maj7": (0, 4, 7, 11), "7": (0, 4, 7, 10), "m7b5": (0, 3, 6, 10), "m6": (0, 3, 7, 9),
          "m": (0, 3, 7, 12), "maj": (0, 4, 7, 12), "dim": (0, 3, 6, 9)}


def voicing(root, kind, low=53):
    """L'accord, notes ramenées dans l'octave au-dessus de `low`."""
    return sorted({low + (root + i - low) % 12 for i in CHORDS[kind]})


def improvise(prog, beats, seed, lo, hi, rhythms, rest=0.15):
    """Une mélodie sur la grille, en phrases A A' B A (4 mesures) : notes de l'accord sur les temps forts, gamme ailleurs.
    Renvoie [(note, temps, durée en temps)]."""
    rng = np.random.default_rng(seed)
    tonic = prog[0][0] % 12
    minor = prog[0][1].startswith("m") and not prog[0][1].startswith("maj")
    scale = {(tonic + s) % 12 for s in ((0, 2, 3, 5, 7, 8, 10) if minor else (0, 2, 4, 5, 7, 9, 11))}
    motifs = [[rhythms[rng.integers(len(rhythms))] for _ in range(4)] for _ in range(2)]
    moves = [[rng.integers(-2, 3) for _ in range(40)] for _ in range(2)]
    out = []
    cur = (lo + hi) // 2
    for b, (root, kind) in enumerate(prog):
        part = 1 if (b // 4) % 4 == 2 else 0
        tones = {(root + i) % 12 for i in CHORDS[kind]}
        at = 0.0
        for k, d in enumerate(motifs[part][b % 4]):
            if at >= beats:
                break
            d = min(d, beats - at)
            step = moves[part][((b % 4) * 8 + k) % 40]
            allowed = tones if at % 2 == 0 else (scale | tones)
            target = cur + int(step) * 2 + (3 if cur < lo + 3 else -3 if cur > hi - 3 else 0)
            options = [m for m in range(lo, hi + 1) if m % 12 in allowed]
            cur = min(options, key=lambda m: abs(m - target) + (2 if m == cur else 0))
            if rng.random() > rest:
                out.append((cur, b * beats + at, d))
            at += d
    return out


def finish(buf, room, wet, seed, out=3.5):
    """Réverbération et fondu de fin : le morceau se termine vraiment, il n'est pas fait pour boucler."""
    x = reverb(buf, room, wet, seed=seed)
    return normalize(fade(x, 0.01, out), 0.72)


def new_track(bars, beats, beat):
    return np.zeros((int((bars * beats * beat + 1.5) * SR), 2))


def music_swing():
    """Swing de cabaret, 132 bpm, trompette bouchée."""
    beat = 60 / 132
    cycle = [(48, "maj7"), (45, "7"), (50, "m7"), (43, "7"), (52, "m7"), (45, "7"), (50, "m7"), (43, "7"),
             (53, "maj7"), (54, "dim"), (48, "maj7"), (45, "7"), (50, "m7"), (43, "7"), (48, "maj7"), (43, "7")]
    prog = cycle * 2 + cycle[8:16]
    buf = new_track(len(prog), 4, beat)
    rng = np.random.default_rng(31)
    for b, (r, k) in enumerate(prog):
        t0 = b * 4 * beat
        nxt = prog[(b + 1) % len(prog)][0]
        c = CHORDS[k]
        for q, m in enumerate((r, r + c[1], r + c[2], nxt + (1 if nxt < r else -1))):
            place(buf, bass(m - 12, beat * 0.9, 0.5), t0 + q * beat, pan=-0.1)
            place(buf, ride(0.09 if q % 2 else 0.06, seed=b * 4 + q), t0 + q * beat, pan=0.4)
            if q % 2:
                place(buf, ride(0.05, seed=900 + b + q), t0 + (q + 0.67) * beat, pan=0.4)
                place(buf, brush(0.2, 0.16, seed=b * 7 + q), t0 + q * beat, pan=-0.3)
        for at in ((0.67, 2.67) if b % 2 else (1.67, 3.0)):
            for m in voicing(r, k, 57):
                place(buf, piano(m, beat * 0.4, 0.07), t0 + at * beat, pan=0.25)
    swing = [(1, 0.67, 0.33, 2), (0.67, 0.33, 0.67, 0.33, 2), (2, 0.67, 0.33, 1), (1, 1, 2), (3, 0.67, 0.33)]
    for i, (m, at, d) in enumerate(improvise(prog, 4, 8, 64, 81, swing, 0.2)):
        if at >= 16:
            place(buf, trumpet(m, d * beat * 0.85, 0.34) if at < 128 else flute(m, d * beat * 0.85, 0.16, i), at * beat, pan=0.1)
    return finish(buf, 1.6, 0.2, 31)


def music_bossa():
    """Bossa nova en la mineur, guitare et flûte, 116 bpm."""
    beat = 60 / 116
    cycle = [(45, "m7"), (45, "m7"), (47, "m7b5"), (52, "7"), (45, "m7"), (45, "m7"), (43, "m7"), (48, "7"),
             (53, "maj7"), (53, "maj7"), (50, "m7"), (43, "7"), (48, "maj7"), (47, "m7b5"), (52, "7"), (45, "m6")]
    prog = cycle * 2
    buf = new_track(len(prog), 4, beat)
    for b, (r, k) in enumerate(prog):
        t0 = b * 4 * beat
        for at, m in ((0, r), (1.5, r + 7), (2, r + 7), (3.5, r)):
            place(buf, bass(m - 12 if m > 48 else m, beat * 0.7, 0.4), t0 + at * beat, pan=-0.1)
        for at in ((0, 1.5, 3) if b % 2 == 0 else (0.5, 2, 3.5)):
            for j, m in enumerate(voicing(r, k, 55)):
                place(buf, pluck(m, beat * 0.9, 0.4, 0.2, seed=b * 9 + j), t0 + at * beat + j * 0.01, pan=-0.3)
        for e in range(8):
            place(buf, brush(0.09, 0.09 if e % 2 else 0.05, seed=e), t0 + e * beat / 2, pan=0.45)
    lines = [(1.5, 0.5, 2), (1, 0.5, 0.5, 2), (3, 1), (0.5, 1, 0.5, 2), (4,)]
    for i, (m, at, d) in enumerate(improvise(prog, 4, 12, 64, 81, lines, 0.12)):
        if at >= 16:
            place(buf, flute(m, d * beat * 0.92, 0.2, i), at * beat, pan=0.15)
    return finish(buf, 2.0, 0.24, 32)


def music_tarantelle():
    """Tarentelle joyeuse en 6/8 : mandoline, accordéon, tambourin."""
    beat = 60 / 150  # la noire pointée vaut 1,5 temps de 0,5... : 6 croches par mesure
    e8 = beat / 2 * 0.95
    cycle = [(57, "m"), (57, "m"), (50, "m"), (57, "m"), (52, "7"), (52, "7"), (57, "m"), (57, "m"),
             (48, "maj"), (55, "7"), (48, "maj"), (48, "maj"), (50, "m"), (57, "m"), (52, "7"), (57, "m")]
    prog = cycle * 2
    buf = np.zeros((int((len(prog) * 12 * e8 + 1.5) * SR), 2))
    for b, (r, k) in enumerate(prog):
        t0 = b * 12 * e8
        for half in range(4):
            at = t0 + half * 3 * e8
            place(buf, pluck((r if half % 2 == 0 else r - 5) - 12, e8 * 2, 0.4, 0.5, seed=b + half), at, pan=-0.1)
            for m in voicing(r, k, 57):
                place(buf, accordion(m, e8 * 0.7, 0.09), at + e8, pan=-0.35)
                place(buf, accordion(m, e8 * 0.7, 0.07), at + 2 * e8, pan=-0.35)
            place(buf, brush(0.12, 0.2, seed=half), at, pan=0.4)
            place(buf, ride(0.05, seed=half + 5), at + 2 * e8, pan=0.4)
    runs = [(1,) * 12, (2, 1) * 4, (1, 1, 1, 3, 1, 1, 1, 3), (3, 2, 1, 3, 3)]
    for i, (m, at, d) in enumerate(improvise(prog, 12, 5, 69, 86, runs, 0.05)):
        place(buf, pluck(m, d * e8 * 1.1, 0.85, 0.36, seed=i), at * e8, pan=0.25)
    return finish(buf, 1.4, 0.2, 33)


def music_serenade():
    """Sérénade lente à deux guitares et violon, 72 bpm."""
    beat = 60 / 72
    cycle = [(50, "m"), (55, "m"), (45, "7"), (50, "m"), (58, "maj"), (55, "m"), (52, "m7b5"), (45, "7")]
    prog = cycle * 2 + cycle[:3] + [(50, "m")]
    buf = new_track(len(prog), 4, beat)
    for b, (r, k) in enumerate(prog):
        t0 = b * 4 * beat
        v = voicing(r, k, 57)
        arp = [r - 12 if r > 48 else r, v[0], v[1], v[-1], v[-1] + 12 - 12, v[1], v[0], v[1]]
        for q, m in enumerate(arp):
            place(buf, pluck(m, beat * 1.4, 0.4, 0.34, seed=b * 8 + q), t0 + q * beat / 2, pan=-0.3)
        place(buf, strings(v, 4 * beat + 0.6, 0.1, 1.0, seed=b), t0)
    for i, (m, at, d) in enumerate(improvise(prog, 4, 21, 62, 79, [(2, 1, 1), (3, 1), (1, 1, 2), (4,)], 0.1)):
        if at >= 8:
            place(buf, violin(m, d * beat * 0.95, 0.2) if at < 48 else pluck(m, d * beat, 0.6, 0.4, seed=i), at * beat, pan=0.25)
    return finish(buf, 2.8, 0.3, 34)


def music_tango():
    """Tango sombre, accordéon et violon, 118 bpm."""
    beat = 60 / 118
    cycle = [(50, "m"), (50, "m"), (57, "7"), (57, "7"), (57, "7"), (57, "7"), (50, "m"), (50, "7"),
             (55, "m"), (55, "m"), (50, "m"), (50, "m"), (52, "m7b5"), (57, "7"), (50, "m"), (50, "m")]
    prog = cycle * 2
    buf = new_track(len(prog), 4, beat)
    for b, (r, k) in enumerate(prog):
        t0 = b * 4 * beat
        for at, m in ((0, r), (1.5, r + 7), (2, r), (3, r - 5)):
            place(buf, bass(m - 12, beat * 0.55, 0.5), t0 + at * beat, pan=-0.1)
        for q in range(4):
            for m in voicing(r, k, 57):
                place(buf, accordion(m, beat * 0.28, 0.14 if q % 2 == 0 else 0.1), t0 + q * beat, pan=-0.3)
                place(buf, piano(m - 12, beat * 0.2, 0.05), t0 + q * beat, pan=0.2)
        if b % 4 == 3:
            for s in range(3):
                place(buf, brush(0.1, 0.22, seed=s), t0 + (3 + s / 3) * beat, pan=0.3)
    figures = [(1.5, 0.5, 2), (0.5, 0.5, 0.5, 0.5, 2), (1, 0.5, 0.5, 1, 1), (3, 0.5, 0.5), (4,)]
    for i, (m, at, d) in enumerate(improvise(prog, 4, 44, 62, 79, figures, 0.08)):
        place(buf, violin(m, d * beat * 0.9, 0.24) if (at // 32) % 2 else accordion(m + 12, d * beat * 0.9, 0.3), at * beat, pan=0.2)
    return finish(buf, 1.8, 0.22, 35)


def music_noir():
    """Jazz de film noir, très lent, 60 bpm."""
    beat = 60 / 60
    prog = [(48, "m6"), (48, "m6"), (53, "m7"), (48, "m6"), (56, "maj7"), (50, "m7b5"), (43, "7"), (48, "m6"),
            (53, "m7"), (53, "m6"), (48, "m6"), (48, "m6"), (56, "maj7"), (43, "7"), (48, "m6"), (48, "m6")]
    buf = new_track(len(prog), 4, beat)
    for b, (r, k) in enumerate(prog):
        t0 = b * 4 * beat
        for q, m in ((0, r), (2, r + 7), (3.5, r + 10)):
            place(buf, bass(m - 12, beat * 1.3, 0.55), t0 + q * beat, pan=-0.1)
        for m in voicing(r, k, 55):
            place(buf, epiano(m, 3 * beat, 0.13), t0 + 0.5 * beat, pan=0.3)
        for q in range(4):
            place(buf, brush(0.7, 0.07, seed=b + q), t0 + q * beat, pan=-0.35)
            if q % 2:
                place(buf, ride(0.06, seed=q), t0 + q * beat, pan=0.4)
    for m, at, d in improvise(prog, 4, 3, 60, 75, [(0.67, 0.33, 3), (2, 0.67, 1.33), (1, 3), (4,)], 0.2):
        if at >= 8:
            place(buf, trumpet(m, d * beat * 0.9, 0.36), at * beat, pan=0.1)
    return finish(buf, 3.2, 0.34, 36)


def music_nocturne():
    """Nocturne au piano pour le dessert, l'heure tourne."""
    beat = 60 / 66
    cycle = [(52, "m"), (48, "maj7"), (57, "m"), (47, "7"), (52, "m"), (55, "maj"), (54, "m7b5"), (47, "7")]
    prog = cycle * 2 + cycle[:2] + [(52, "m")]
    buf = new_track(len(prog), 4, beat)
    for b, (r, k) in enumerate(prog):
        t0 = b * 4 * beat
        v = voicing(r, k, 52)
        arp = [r - 12, v[0], v[1], v[2], v[-1] + 0, v[2], v[1], v[0]]
        for q, m in enumerate(arp):
            place(buf, piano(m, beat * 1.2, 0.2 if q else 0.28), t0 + q * beat / 2, pan=-0.2)
        if b >= 8:
            place(buf, strings([m + 12 for m in v[:3]], 4 * beat + 0.8, 0.1, 1.4, seed=b), t0)
    for m, at, d in improvise(prog, 4, 17, 67, 84, [(2, 2), (3, 1), (1, 1, 2), (4,)], 0.1):
        if at >= 8:
            place(buf, piano(m, d * beat, 0.34), at * beat, pan=0.2)
    return finish(buf, 3.4, 0.32, 37)


def music_suspense():
    """Pizzicati qui rampent et horloge, pour le départ et la coupure."""
    beat = 60 / 92
    prog = [(50, "m"), (50, "m"), (51, "maj"), (50, "m"), (53, "dim"), (52, "dim"), (51, "maj"), (45, "7")] * 2
    buf = new_track(len(prog), 4, beat)
    place(buf, strings([38, 45], len(prog) * 4 * beat, 0.25, 4.0, seed=9), 0)
    for b, (r, k) in enumerate(prog):
        t0 = b * 4 * beat
        c = CHORDS[k]
        for e, off in enumerate((0, c[1], c[2], c[1], 0, c[1], c[2] + 1, c[2])):
            place(buf, pluck(r - 12 + off, 0.25, 0.5, 0.6, seed=b * 8 + e), t0 + e * beat / 2, pan=-0.2 + 0.05 * e)
        for q in range(4):
            place(buf, brush(0.04, 0.3, seed=q), t0 + q * beat, pan=0.4)
        if b % 2:
            place(buf, strings([r + 24, r + 25], 4 * beat, 0.12, 2.5, seed=b), t0, pan=0.3)
        if b % 4 == 0:
            tt = t_axis(2.0)
            place(buf, np.sin(2 * np.pi * (50 * np.exp(-tt * 5) + 36) * tt) * env(tt, 0.004, 0.6), t0)
    return finish(buf, 2.6, 0.28, 38)


# ======================================================================
# Ambiances de pièces : longues, fortes, une par lieu. Elles durent une seconde de plus que leur boucle et se
# fondent l'une dans l'autre (le plugin relance le son toutes les « durée - 1 » secondes).
# ======================================================================
def bed(x, dur, level=0.15):
    """Met une ambiance à un niveau sonore constant, avec les fondus de raccord."""
    x = x[: int((dur + 1) * SR)]
    x = x / (np.sqrt(np.mean(x ** 2)) + 1e-9) * level
    return fade(np.tanh(x * 1.1) * 0.95, 1.0, 1.0)


def scatter(buf, make, count, dur, lo, hi, rng):
    for k in range(count):
        place_mono(buf, make(k), rng.uniform(0.2, dur), rng.uniform(lo, hi))


def click_wood(f, rng, decay=60):
    tt = t_axis(0.12)
    return (fft_filter(rng.standard_normal(tt.size), lo=f * 0.6, hi=f * 1.6) + 0.5 * np.sin(2 * np.pi * f * 0.5 * tt)) * np.exp(-tt * decay)


def metal_hit(f, rng, decay=9):
    tt = t_axis(0.9)
    return sum(np.sin(2 * np.pi * f * r * tt + rng.uniform(0, 6)) * np.exp(-tt * decay * (1 + i * 0.5))
               for i, r in enumerate((1, 1.51, 2.37, 3.9))) * np.clip(tt / 0.001, 0, 1)


def fire(dur, rng):
    tt = t_axis(dur)
    roar = fft_filter(rng.standard_normal(tt.size), lo=60, hi=420) * (0.75 + 0.25 * fft_filter(rng.standard_normal(tt.size), hi=2) * 40)
    out = roar * 0.5
    for k in range(int(dur * 7)):
        ct = t_axis(0.03 + rng.uniform(0, 0.03))
        place_mono(out, fft_filter(rng.standard_normal(ct.size), lo=900, hi=rng.uniform(3000, 8000)) * np.exp(-ct * rng.uniform(90, 250)),
                   rng.uniform(0, dur), rng.uniform(0.5, 4) ** 1.3)
    return out


def ticks(dur, rng, gain=1.0):
    out = np.zeros(int(dur * SR))
    for k in range(int(dur)):
        place_mono(out, click_wood(2600 if k % 2 == 0 else 1900, rng, 80), k, gain)
    return out


def amb_foule():
    """Salle à manger : conversations, couverts, verres."""
    rng = np.random.default_rng(61)
    dur = 24
    x = crowd(dur + 1, 20, seed=11, laugh=True)
    scatter(x, lambda k: glass_clink(seed=40 + k), 10, dur, 0.04, 0.12, rng)
    scatter(x, lambda k: metal_hit(rng.uniform(2500, 4200), rng, 25), 30, dur, 0.02, 0.08, rng)
    return bed(reverb(x, 1.1, 0.2, seed=10), dur)


def amb_bar():
    """Bar : conversations plus proches, glaçons, shaker, verres posés."""
    rng = np.random.default_rng(62)
    dur = 24
    x = crowd(dur + 1, 11, seed=23, laugh=True)
    scatter(x, lambda k: glass_clink(seed=70 + k), 14, dur, 0.06, 0.2, rng)
    for start in (4.0, 15.5):
        for s in range(12):
            st_ = t_axis(0.09)
            place_mono(x, fft_filter(rng.standard_normal(st_.size), lo=3000, hi=9000) * np.sin(np.pi * st_ / 0.09), start + s * 0.17, 0.16)
    scatter(x, lambda k: click_wood(500, rng, 40), 9, dur, 0.15, 0.35, rng)
    return bed(reverb(x, 0.8, 0.16, seed=14), dur)


def amb_casino():
    """Casino : jetons, bille de roulette, machines à sous, conversations."""
    rng = np.random.default_rng(63)
    dur = 24
    x = crowd(dur + 1, 10, seed=37, laugh=True) * 0.6
    for start in (1.0, 12.5):
        gap, at = 0.05, start
        while gap < 0.5 and at < dur:
            place_mono(x, click_wood(3200, rng, 120), at, 0.16)
            at += gap
            gap *= 1.045
    for k in range(14):
        at = rng.uniform(0, dur)
        for j in range(rng.integers(2, 6)):
            place_mono(x, click_wood(rng.uniform(3500, 4500), rng, 110), at + j * 0.07, 0.2)
    for start in (6.0, 18.5):
        for j, m in enumerate((72, 76, 79, 84, 79, 84, 88)):
            place_mono(x, bell(midi(m), 0.5, 0.1), start + j * 0.11)
    return bed(reverb(x, 0.9, 0.18, seed=15), dur)


def amb_grillons():
    """Dehors : grillons, vent léger, chouette au loin."""
    rng = np.random.default_rng(64)
    dur = 24
    tt = t_axis(dur + 1)
    out = np.zeros(tt.size)
    for c in range(7):
        f, period, start = rng.uniform(4000, 5200), rng.uniform(0.6, 1.1), rng.uniform(0, 1)
        gate = (((tt - start) % period) < 0.16).astype(float) * (np.sin(2 * np.pi * 0.07 * tt + rng.uniform(0, 6)) > -0.5)
        out += np.sin(2 * np.pi * f * tt) * fft_filter((np.sin(2 * np.pi * 34 * tt) > 0.2) * gate, hi=300) * rng.uniform(0.2, 0.8)
    out += fft_filter(rng.standard_normal(tt.size), lo=150, hi=700) * (0.6 + 0.4 * np.sin(2 * np.pi * tt / 12)) * 0.6
    for at in (7.0, 7.9, 19.0):
        ht = t_axis(0.6)
        place_mono(out, np.sin(2 * np.pi * 390 * ht * (1 - 0.06 * ht)) * np.sin(np.pi * ht / 0.6) * 0.5, at)
    return bed(reverb(out, 1.4, 0.2, seed=11), dur, 0.11)


def amb_terrasse():
    """Terrasse : la nuit, l'eau de la piscine et le feu de l'asado."""
    rng = np.random.default_rng(65)
    dur = 24
    night = amb_grillons() * 1.3
    tt = t_axis(dur + 1)
    water = fft_filter(rng.standard_normal(tt.size), lo=400, hi=1600) * (0.5 + 0.5 * np.abs(fft_filter(rng.standard_normal(tt.size), hi=3)) * 60)
    water = water / np.sqrt(np.mean(water ** 2)) * 0.09
    f = fire(dur + 1, rng)
    return bed(night + water + f / np.sqrt(np.mean(f ** 2)) * 0.05, dur, 0.14)


def amb_horloge():
    """Hall : la grande pendule, dans un grand volume."""
    rng = np.random.default_rng(66)
    dur = 20
    x = ticks(dur + 1, rng, 1.0)
    for k, m in enumerate((55, 51, 53, 46)):
        place_mono(x, bell(midi(m), 4.5, 0.16), 10 + k * 0.9)
    x += fft_filter(rng.standard_normal(x.size), lo=60, hi=260) * 0.12
    return bed(reverb(x, 2.4, 0.35, seed=12), dur, 0.1)


def amb_cuisine():
    """Cuisine : friture, couteau sur la planche, casseroles."""
    rng = np.random.default_rng(67)
    dur = 20
    tt = t_axis(dur + 1)
    x = fft_filter(rng.standard_normal(tt.size), lo=2000, hi=8000) * (0.5 + 0.5 * np.abs(fft_filter(rng.standard_normal(tt.size), hi=4)) * 40) * 0.25
    for k in range(120):
        bt = t_axis(0.07)
        place_mono(x, np.sin(2 * np.pi * rng.uniform(250, 500) * (1 + 4 * bt) * bt) * np.exp(-bt * 50), rng.uniform(0, dur), 0.25)
    for start in (2.0, 7.5, 14.0):
        for j in range(14):
            place_mono(x, click_wood(900, rng, 70), start + j * 0.16, 0.8)
    scatter(x, lambda k: metal_hit(rng.uniform(500, 1400), rng, 7), 9, dur, 0.08, 0.25, rng)
    return bed(reverb(x, 0.6, 0.15, seed=16), dur, 0.14)


def amb_cave():
    """Cave : gouttes, grondement, bois des fûts qui craque."""
    rng = np.random.default_rng(68)
    dur = 22
    tt = t_axis(dur + 1)
    x = fft_filter(rng.standard_normal(tt.size), lo=35, hi=130) * 2.2

    def drop(k):
        dt = t_axis(0.25)
        f = rng.uniform(700, 1200) * (1 + 1.2 * dt / 0.25)
        return np.sin(2 * np.pi * np.cumsum(f) / SR) * env(dt, 0.001, 0.04)
    scatter(x, drop, 22, dur, 0.8, 1.8, rng)
    for at in (5.0, 13.2, 18.0):
        ct = t_axis(1.1)
        creak = np.sign(np.sin(2 * np.pi * np.cumsum(38 + 30 * ct) / SR) - 0.9)
        place_mono(x, fft_filter(creak, lo=200, hi=900) * np.sin(np.pi * ct / 1.1), at, 1.0)
    return bed(reverb(x, 3.5, 0.45, seed=13), dur, 0.14)


def amb_vent():
    """Vignes : le vent dans les feuilles et les planches de la cabane."""
    rng = np.random.default_rng(69)
    dur = 24
    tt = t_axis(dur + 1)
    noise = rng.standard_normal(tt.size)
    gust = 0.5 + 0.5 * np.sin(2 * np.pi * tt / 8) * np.sin(2 * np.pi * tt / 24 + 1)
    x = fft_filter(noise, lo=120, hi=600) * (0.4 + 0.6 * gust) + fft_filter(noise, lo=1200, hi=4000) * gust ** 2 * 0.7
    scatter(x, lambda k: click_wood(350, rng, 30), 6, dur, 0.8, 2.0, rng)
    return bed(x, dur, 0.13)


def amb_cheminee():
    """Salon et bureau : un bon feu."""
    rng = np.random.default_rng(70)
    return bed(reverb(fire(21, rng), 0.6, 0.1, seed=17), 20, 0.14)


def amb_fumoir():
    """Fumoir : le feu et quelques voix basses."""
    rng = np.random.default_rng(71)
    x = fire(25, rng)
    x = x / np.sqrt(np.mean(x ** 2)) * 0.1 + fft_filter(crowd(25, 5, seed=53), hi=700) * 0.5
    return bed(reverb(x, 0.8, 0.15, seed=18), 24, 0.14)


def amb_bibliotheque():
    """Bibliothèque : pendule, pages tournées, parquet, feu discret."""
    rng = np.random.default_rng(72)
    dur = 20
    x = ticks(dur + 1, rng, 0.9) + fire(dur + 1, rng) * 0.12
    for at in (3.4, 9.6, 15.3):
        pt = t_axis(0.5)
        place_mono(x, fft_filter(rng.standard_normal(pt.size), lo=1800, hi=7000) * np.sin(np.pi * pt / 0.5) ** 2, at, 0.8)
    scatter(x, lambda k: click_wood(260, rng, 25), 4, dur, 0.5, 1.2, rng)
    return bed(reverb(x, 0.7, 0.14, seed=19), dur, 0.1)


def amb_cuves():
    """Salle des cuves : pompes, vapeur, vin qui fermente."""
    rng = np.random.default_rng(73)
    dur = 20
    tt = t_axis(dur + 1)
    x = sum(np.sin(2 * np.pi * f * tt) * a for f, a in ((50, 0.5), (100, 0.35), (150, 0.15), (201, 0.08))) * (0.8 + 0.2 * np.sin(2 * np.pi * 1.5 * tt))
    x += fft_filter(rng.standard_normal(tt.size), lo=200, hi=900) * 0.5
    for k in range(90):
        bt = t_axis(0.12)
        place_mono(x, np.sin(2 * np.pi * rng.uniform(150, 350) * (1 + 3 * bt) * bt) * np.exp(-bt * 30), rng.uniform(0, dur), 0.5)
    for at in (6.0, 15.0):
        st_ = t_axis(1.4)
        place_mono(x, fft_filter(rng.standard_normal(st_.size), lo=3000) * np.sin(np.pi * st_ / 1.4) ** 2, at, 1.0)
    return bed(reverb(x, 1.8, 0.2, seed=20), dur, 0.13)


# ======================================================================
# Écriture
# ======================================================================
SOUNDS = {
    # clé : (fonction, dossier, stream)
    "musique.aperitif": (music_aperitif, "musique", True),
    "musique.diner": (music_diner, "musique", True),
    "musique.tension": (music_tension, "musique", True),
    "musique.swing": (music_swing, "musique", True),
    "musique.bossa": (music_bossa, "musique", True),
    "musique.tarantelle": (music_tarantelle, "musique", True),
    "musique.serenade": (music_serenade, "musique", True),
    "musique.tango": (music_tango, "musique", True),
    "musique.noir": (music_noir, "musique", True),
    "musique.nocturne": (music_nocturne, "musique", True),
    "musique.suspense": (music_suspense, "musique", True),
    "musique.revelation": (music_revelation, "musique", False),
    "event.cloche": (ev_cloche, "event", False),
    "event.toast": (ev_toast, "event", False),
    "event.mort": (ev_mort, "event", False),
    "event.coupure": (ev_coupure, "event", False),
    "event.lumiere": (ev_lumiere, "event", False),
    "event.sirenes": (ev_sirenes, "event", False),
    "ambiance.foule": (amb_foule, "ambiance", True),
    "ambiance.bar": (amb_bar, "ambiance", True),
    "ambiance.casino": (amb_casino, "ambiance", True),
    "ambiance.grillons": (amb_grillons, "ambiance", True),
    "ambiance.terrasse": (amb_terrasse, "ambiance", True),
    "ambiance.horloge": (amb_horloge, "ambiance", True),
    "ambiance.cuisine": (amb_cuisine, "ambiance", True),
    "ambiance.cave": (amb_cave, "ambiance", True),
    "ambiance.vent": (amb_vent, "ambiance", True),
    "ambiance.cheminee": (amb_cheminee, "ambiance", True),
    "ambiance.fumoir": (amb_fumoir, "ambiance", True),
    "ambiance.bibliotheque": (amb_bibliotheque, "ambiance", True),
    "ambiance.cuves": (amb_cuves, "ambiance", True),
}


def write_ogg(x, path, quality):
    x = np.clip(x, -1, 1)
    data = (x * 32767).astype("<i2")
    channels = 1 if x.ndim == 1 else x.shape[1]
    with tempfile.NamedTemporaryFile(suffix=".wav", delete=False) as tmp:
        wav_path = tmp.name
    with wave.open(wav_path, "wb") as w:
        w.setnchannels(channels)
        w.setsampwidth(2)
        w.setframerate(SR)
        w.writeframes(data.tobytes())
    path.parent.mkdir(parents=True, exist_ok=True)
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", wav_path, "-c:a", "libvorbis", "-q:a", str(quality),
                    "-map_metadata", "-1", "-fflags", "+bitexact", "-flags:a", "+bitexact", str(path)], check=True)
    Path(wav_path).unlink()


def build(out_dir, ns="mafia", only=None):
    """Écrit les .ogg et sounds.json. Renvoie {clé: durée en secondes}."""
    sounds_json = {}
    durations = {}
    for key, (fn, folder, stream) in SOUNDS.items():
        name = key.split(".", 1)[1]
        ogg = out_dir / "assets" / ns / "sounds" / folder / f"{name}.ogg"
        if only is None or key in only:
            x = fn()
            durations[key] = round(x.shape[0] / SR, 2)
            # Musique en stéréo, le reste en mono
            write_ogg(x, ogg, 2)
        entry = {"name": f"{ns}:{folder}/{name}"}
        if stream:
            entry["stream"] = True
        sounds_json[key] = {"sounds": [entry]}
    (out_dir / "assets" / ns / "sounds.json").write_text(json.dumps(sounds_json, indent=1) + "\n", encoding="utf-8")
    return durations


if __name__ == "__main__":
    import sys
    target = Path(sys.argv[1]) if len(sys.argv) > 1 else Path("/tmp/mafia-sounds")
    for k, v in build(target).items():
        print(f"{k}: {v} s")
