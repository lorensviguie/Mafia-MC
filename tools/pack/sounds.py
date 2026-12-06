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
    out = reverb(buf, 2.2, 0.22, seed=1)
    out = loop_fold(out, length)
    return normalize(out, 0.7)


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
    out = reverb(buf, 2.6, 0.28, seed=2)
    out = loop_fold(out, length)
    return normalize(out, 0.7)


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
    out = reverb(buf, 3.0, 0.3, seed=3)
    out = loop_fold(out, length)
    return normalize(out, 0.7)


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


def amb_foule():
    dur = 14.0
    x = crowd(dur + 2, 18, seed=11, laugh=True)
    for k in range(4):
        place_mono(x, glass_clink(seed=40 + k) * 0.12, RNG.uniform(1, dur - 1))
    x = reverb(x, 1.2, 0.2, seed=10)
    return normalize(loop_fold(x, int(dur * SR)), 0.7)


def amb_grillons():
    dur = 12.0
    tt = t_axis(dur + 1)
    out = np.zeros(tt.size)
    for c in range(6):
        f = RNG.uniform(4200, 5200)
        period = RNG.uniform(0.55, 0.9)
        start = RNG.uniform(0, period)
        carrier = np.sin(2 * np.pi * f * tt)
        pulses = (np.sin(2 * np.pi * 32 * tt) > 0.3).astype(float)
        gate = (((tt - start) % period) < 0.12).astype(float)
        out += carrier * fft_filter(pulses * gate, hi=400) * RNG.uniform(0.3, 1.0)
    wind = fft_filter(RNG.standard_normal(tt.size), lo=200, hi=900) * (0.5 + 0.5 * np.sin(2 * np.pi * 0.07 * tt)) * 0.25
    out = out * 0.5 + wind
    return normalize(loop_fold(reverb(out, 1.0, 0.15, seed=11), int(dur * SR)), 0.6)


def amb_horloge():
    """Pendule du hall : tic-tac."""
    dur = 8.0
    buf = np.zeros(int((dur + 1) * SR))
    for k in range(int(dur)):
        tt = t_axis(0.08)
        f = 2600 if k % 2 == 0 else 1900
        click = fft_filter(RNG.standard_normal(tt.size), lo=f * 0.7, hi=f * 1.4) * np.exp(-tt * 90)
        wood = np.sin(2 * np.pi * (f / 3) * tt) * np.exp(-tt * 60) * 0.5
        place_mono(buf, click + wood, k)
    return normalize(loop_fold(reverb(buf, 1.6, 0.35, seed=12), int(dur * SR)), 0.6)


def amb_cuisine():
    """Friture, casseroles qui frémissent."""
    dur = 10.0
    tt = t_axis(dur + 1)
    sizzle = fft_filter(RNG.standard_normal(tt.size), lo=2500, hi=9000) * (0.6 + 0.4 * RNG.random(tt.size) ** 8)
    crackle = (RNG.random(tt.size) > 0.9993) * RNG.uniform(1, 3, tt.size)
    crackle = fft_filter(crackle, lo=1500)
    simmer = np.zeros(tt.size)
    for k in range(40):
        bt = t_axis(0.06)
        place_mono(simmer, np.sin(2 * np.pi * RNG.uniform(300, 600) * (1 + 3 * bt) * bt) * np.exp(-bt * 60), RNG.uniform(0, dur))
    out = sizzle * 0.4 + crackle * 0.8 + simmer * 0.3
    return normalize(loop_fold(out, int(dur * SR)), 0.55)


def amb_cave():
    """Gouttes d'eau et grondement sourd sous les voûtes."""
    dur = 12.0
    tt = t_axis(dur + 2)
    rumble = fft_filter(RNG.standard_normal(tt.size), hi=110) * 2.5
    buf = rumble.copy()
    for k in range(9):
        dt = t_axis(0.25)
        f = RNG.uniform(700, 1100) * (1 + 1.2 * dt / 0.25)
        drop = np.sin(2 * np.pi * np.cumsum(f) / SR) * env(dt, 0.001, 0.04)
        place_mono(buf, drop * RNG.uniform(0.3, 0.7), RNG.uniform(0, dur))
    return normalize(loop_fold(reverb(buf, 3.5, 0.45, seed=13), int(dur * SR)), 0.55)


def amb_vent():
    """Vent dans les vignes."""
    dur = 14.0
    tt = t_axis(dur + 1)
    noise = RNG.standard_normal(tt.size)
    low = fft_filter(noise, lo=120, hi=600)
    high = fft_filter(noise, lo=800, hi=2500)
    gust = 0.5 + 0.5 * np.sin(2 * np.pi * 0.09 * tt) * np.sin(2 * np.pi * 0.031 * tt + 1)
    out = low * (0.4 + 0.6 * gust) + high * gust ** 2 * 0.5
    return normalize(loop_fold(out, int(dur * SR)), 0.55)


def amb_cheminee():
    """Feu de cheminée du fumoir et du salon."""
    dur = 10.0
    tt = t_axis(dur + 1)
    roar = fft_filter(RNG.standard_normal(tt.size), lo=80, hi=500) * (0.7 + 0.3 * np.sin(2 * np.pi * 0.4 * tt))
    pops = fft_filter((RNG.random(tt.size) > 0.9995) * RNG.uniform(1, 4, tt.size), lo=600, hi=6000)
    return normalize(loop_fold(roar * 0.6 + pops * 1.2, int(dur * SR)), 0.55)


# ======================================================================
# Écriture
# ======================================================================
SOUNDS = {
    # clé : (fonction, dossier, stream)
    "musique.aperitif": (music_aperitif, "musique", True),
    "musique.diner": (music_diner, "musique", True),
    "musique.tension": (music_tension, "musique", True),
    "musique.revelation": (music_revelation, "musique", False),
    "event.cloche": (ev_cloche, "event", False),
    "event.toast": (ev_toast, "event", False),
    "event.mort": (ev_mort, "event", False),
    "event.coupure": (ev_coupure, "event", False),
    "event.lumiere": (ev_lumiere, "event", False),
    "event.sirenes": (ev_sirenes, "event", False),
    "ambiance.foule": (amb_foule, "ambiance", False),
    "ambiance.grillons": (amb_grillons, "ambiance", False),
    "ambiance.horloge": (amb_horloge, "ambiance", False),
    "ambiance.cuisine": (amb_cuisine, "ambiance", False),
    "ambiance.cave": (amb_cave, "ambiance", False),
    "ambiance.vent": (amb_vent, "ambiance", False),
    "ambiance.cheminee": (amb_cheminee, "ambiance", False),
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
            # La musique est en stéréo (non positionnée) ; le reste en mono pour être placé dans la pièce
            write_ogg(x, ogg, 2 if folder == "musique" else 1)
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
