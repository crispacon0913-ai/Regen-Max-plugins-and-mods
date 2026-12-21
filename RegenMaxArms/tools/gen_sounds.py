#!/usr/bin/env python3
"""Sintetiza todos los sonidos del mod (procedurales, sin muestras de terceros) y los codifica a .ogg mono."""
import os, subprocess, sys, tempfile, wave
import numpy as np

SR = 44100
ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), '..'))
OUT = os.path.join(ROOT, 'src/main/resources/assets/regenmaxarms/sounds')
rng = np.random.default_rng(1234)

def t(sec):
    return np.arange(int(sec * SR)) / SR

def noise(sec):
    return rng.standard_normal(int(sec * SR))

def lowpass(x, cutoff):
    a = np.exp(-2 * np.pi * cutoff / SR)
    y = np.zeros_like(x); acc = 0.0
    for i in range(len(x)):
        acc = (1 - a) * x[i] + a * acc
        y[i] = acc
    return y

def lp_fast(x, cutoff, passes=2):
    # filtro de 1 polo aplicado vía convolución con respuesta exponencial truncada (rápido)
    a = np.exp(-2 * np.pi * cutoff / SR)
    n = min(len(x), int(5 / (1 - a)) + 1)
    k = (1 - a) * a ** np.arange(n)
    y = x
    for _ in range(passes):
        y = np.convolve(y, k)[:len(x)]
    return y

def hp(x, cutoff):
    return x - lp_fast(x, cutoff, 1)

def env(sec, attack, decay):
    tt = t(sec)
    e = np.minimum(1, tt / max(attack, 1e-4)) * np.exp(-tt / decay)
    return e

def place(buf, sig, at):
    i = int(at * SR)
    end = min(len(buf), i + len(sig))
    buf[i:end] += sig[:end - i]
    return buf

def click(freqs=(2800, 4300, 6100), dur=0.05, decay=0.008, amp=1.0, noise_amp=0.6):
    tt = t(dur)
    s = sum(np.sin(2 * np.pi * f * tt + rng.uniform(0, 6)) for f in freqs) / len(freqs)
    s += noise(dur) * noise_amp
    return s * np.exp(-tt / decay) * amp

def thunk(freq=180, dur=0.12, decay=0.03, amp=1.0):
    tt = t(dur)
    return (np.sin(2 * np.pi * freq * tt) * 0.8 + lp_fast(noise(dur), 900) * 2.0) * np.exp(-tt / decay) * amp

def gunshot(body_lp=2500, body_decay=0.09, thump_f=70, thump_amp=0.9, crack=0.7, tail_decay=0.5, tail_amp=0.25, mech=0.15, length=1.4):
    out = np.zeros(int(length * SR))
    c = hp(noise(0.012), 3000) * env(0.012, 0.0003, 0.003) * crack * 3
    place(out, c, 0)
    body = lp_fast(noise(0.6), body_lp) * env(0.6, 0.001, body_decay) * 3.0
    place(out, body, 0.0005)
    tt = t(0.4)
    f = thump_f * (1 + 1.5 * np.exp(-tt / 0.01))
    th = np.sin(2 * np.pi * np.cumsum(f) / SR) * np.exp(-tt / 0.07) * thump_amp
    place(out, th, 0)
    tail = lp_fast(noise(length), 700) * env(length, 0.02, tail_decay) * tail_amp * 3
    place(out, tail, 0.02)
    if mech:
        place(out, click(amp=mech), 0.045)
    return out

def norm(x, peak=0.92):
    x = np.tanh(x / (np.max(np.abs(x)) + 1e-9) * 1.6) / np.tanh(1.6)
    return x * peak

def save(name, x, peak=0.92):
    x = norm(x, peak)
    path = os.path.join(OUT, name + '.ogg')
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with tempfile.NamedTemporaryFile(suffix='.wav', delete=False) as f:
        wav = f.name
    with wave.open(wav, 'wb') as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR)
        w.writeframes((x * 32767).astype(np.int16).tobytes())
    subprocess.run(['ffmpeg', '-y', '-loglevel', 'error', '-i', wav, '-c:a', 'libvorbis', '-q:a', '4', path], check=True)
    os.remove(wav)

def main():
    # Disparos (dos variantes por arma)
    shots = {
        'p9': dict(body_lp=3200, body_decay=0.05, thump_f=110, thump_amp=0.5, crack=0.8, tail_decay=0.35, tail_amp=0.18, length=1.0),
        'vx9': dict(body_lp=3000, body_decay=0.05, thump_f=100, thump_amp=0.5, crack=0.7, tail_decay=0.3, tail_amp=0.15, length=0.9),
        'xr4': dict(body_lp=2600, body_decay=0.07, thump_f=80, thump_amp=0.8, crack=0.9, tail_decay=0.5, tail_amp=0.25),
        'k47': dict(body_lp=2000, body_decay=0.09, thump_f=65, thump_amp=1.0, crack=0.8, tail_decay=0.6, tail_amp=0.3),
        'lm556': dict(body_lp=2300, body_decay=0.07, thump_f=75, thump_amp=0.9, crack=0.9, tail_decay=0.5, tail_amp=0.25),
        'sr338': dict(body_lp=1600, body_decay=0.16, thump_f=50, thump_amp=1.3, crack=1.0, tail_decay=1.1, tail_amp=0.4, length=2.2, mech=0),
        's12': dict(body_lp=1500, body_decay=0.13, thump_f=55, thump_amp=1.3, crack=0.5, tail_decay=0.8, tail_amp=0.35, length=1.8, mech=0),
    }
    for gid, p in shots.items():
        for v in (1, 2):
            save(f'gun/{gid}_shot{v}', gunshot(**p))
    # Silenciado
    for v in (1, 2):
        x = np.zeros(int(0.5 * SR))
        place(x, lp_fast(noise(0.3), 1400) * env(0.3, 0.001, 0.035) * 3, 0)
        place(x, click(amp=0.5), 0.02)
        place(x, thunk(140, 0.1, 0.02, 0.4), 0)
        save(f'gun/suppressed{v}', x)
    # Mecánicos
    save('gun/dry_fire', click((3200, 5200), 0.06, 0.006, 1.0, 0.3) + np.pad(click((1800, 2600), 0.05, 0.01, 0.5), (0, int(0.01 * SR)))[:int(0.06 * SR)])
    x = np.zeros(int(2.2 * SR))
    place(x, click((1600, 2900), 0.08, 0.015, 0.9), 0.15)        # suelta el cargador
    place(x, lp_fast(noise(0.25), 2500) * env(0.25, 0.02, 0.08) * 0.6, 0.2)
    place(x, thunk(220, 0.12, 0.03, 0.9) + click((2400, 3800), 0.12, 0.01, 0.8)[:int(0.12 * SR)], 1.15)  # inserta
    place(x, click((2000, 3500, 5000), 0.08, 0.012, 1.0), 1.75)  # palanca de carga
    place(x, click((2600, 4100), 0.08, 0.01, 1.0), 1.88)
    save('gun/reload_mag', x)
    x = np.zeros(int(5.4 * SR))
    place(x, click((1500, 2500), 0.1, 0.02, 0.9), 0.3)            # abre la tapa
    place(x, lp_fast(noise(0.8), 1800) * env(0.8, 0.05, 0.3) * 0.5, 1.0)
    place(x, thunk(160, 0.15, 0.04, 1.0), 2.4)
    place(x, lp_fast(noise(0.5), 3000) * env(0.5, 0.02, 0.15) * 0.5, 3.0)
    place(x, click((1400, 2400), 0.1, 0.02, 1.0), 4.2)            # cierra la tapa
    place(x, click((2200, 3600), 0.08, 0.012, 1.0), 4.8)
    save('gun/reload_lmg', x)
    x = np.zeros(int(0.35 * SR))
    place(x, click((1700, 2900), 0.08, 0.012, 0.7), 0.0)
    place(x, thunk(300, 0.1, 0.02, 0.6), 0.06)
    save('gun/reload_shell', x)
    x = np.zeros(int(1.2 * SR))
    place(x, click((1900, 3300), 0.08, 0.015, 0.9), 0.35)          # cerrojo arriba/atrás
    place(x, lp_fast(noise(0.12), 3500) * env(0.12, 0.01, 0.04) * 0.6, 0.42)
    place(x, click((2300, 3900), 0.08, 0.012, 1.0), 0.6)           # adelante/abajo
    place(x, click((1600, 2800), 0.06, 0.01, 0.8), 0.7)
    save('gun/bolt', x)
    x = np.zeros(int(0.9 * SR))
    place(x, lp_fast(noise(0.12), 2500) * env(0.12, 0.005, 0.05) * 0.8 + click((1500, 2600), 0.12, 0.02, 0.8)[:int(0.12 * SR)], 0.25)
    place(x, lp_fast(noise(0.12), 2500) * env(0.12, 0.005, 0.05) * 0.8 + click((1900, 3100), 0.12, 0.02, 1.0)[:int(0.12 * SR)], 0.45)
    save('gun/pump', x)
    save('gun/fire_mode', click((3000, 4800), 0.05, 0.006, 1.0, 0.2))
    x = np.zeros(int(0.3 * SR))
    place(x, click((2100, 3400), 0.08, 0.012, 0.8), 0.0)
    place(x, click((2600, 4200), 0.08, 0.01, 1.0), 0.09)
    save('gun/attach', x)
    for v in (1, 2, 3):
        x = np.zeros(int(0.3 * SR))
        place(x, hp(noise(0.08), 1200) * env(0.08, 0.0005, 0.015) * 1.5, 0)
        place(x, lp_fast(noise(0.2), 1500) * env(0.2, 0.002, 0.05), 0.002)
        save(f'gun/impact{v}', x, 0.7)
    for v in (1, 2):
        d = 0.45
        tt = t(d)
        bp = hp(lp_fast(noise(d), 5000), 1500)
        sweep = np.sin(2 * np.pi * np.cumsum(3800 - 2600 * tt / d) / SR)
        e = np.exp(-((tt - 0.12) / 0.06) ** 2)
        save(f'gun/whiz{v}', (bp * 0.8 + sweep * 0.25) * e, 0.6)
    tt = t(0.07)
    save('gun/hitmarker', np.sin(2 * np.pi * 1900 * tt) * np.exp(-tt / 0.012) + click((4000,), 0.07, 0.004, 0.4, 0.1), 0.6)
    tt = t(0.35)
    save('gun/headshot', (np.sin(2 * np.pi * 2600 * tt) + 0.5 * np.sin(2 * np.pi * 3900 * tt)) * np.exp(-tt / 0.07), 0.6)
    # Granadas
    x = np.zeros(int(0.5 * SR)); tt = t(0.4)
    place(x, (np.sin(2 * np.pi * 3100 * tt) * 0.5 + np.sin(2 * np.pi * 4700 * tt) * 0.3) * np.exp(-tt / 0.06), 0.0)
    place(x, click((1800, 2700), 0.08, 0.015, 0.8), 0.18)
    save('grenade/pin', x)
    for v in (1, 2):
        tt = t(0.25)
        x = (np.sin(2 * np.pi * (900 + 200 * v) * tt) * 0.6 + lp_fast(noise(0.25), 2500)) * np.exp(-tt / 0.03)
        save(f'grenade/bounce{v}', x, 0.7)
    x = np.zeros(int(3.0 * SR))
    place(x, hp(noise(0.02), 2000) * env(0.02, 0.0003, 0.004) * 3, 0)
    place(x, lp_fast(noise(2.8), 600) * env(2.8, 0.005, 0.45) * 4, 0)
    tt = t(0.8)
    place(x, np.sin(2 * np.pi * np.cumsum(45 * (1 + np.exp(-tt / 0.03))) / SR) * np.exp(-tt / 0.25) * 1.5, 0)
    place(x, lp_fast(noise(2.0), 2500) * env(2.0, 0.2, 0.5) * 0.3, 0.3)   # escombros
    save('grenade/frag', x, 0.98)
    x = np.zeros(int(3.0 * SR)); tt = t(2.8)
    place(x, hp(noise(0.02), 1500) * env(0.02, 0.0003, 0.005) * 3, 0)
    place(x, lp_fast(noise(0.6), 2500) * env(0.6, 0.001, 0.08) * 3, 0)
    place(x, np.sin(2 * np.pi * 3600 * tt) * np.exp(-tt / 0.9) * 0.25, 0.05)  # pitido
    save('grenade/flash', x, 0.98)
    x = lp_fast(noise(3.5), 4500) * hp(np.ones(int(3.5 * SR)), 1) * 0 + hp(lp_fast(noise(3.5), 5000), 800) * env(3.5, 0.15, 1.4)
    save('grenade/smoke', x, 0.6)
    tt = t(0.75)
    sc = hp(lp_fast(noise(0.75), 1800), 300) * (np.minimum(1, tt / 0.03) * np.exp(-tt / 0.35)) * (1 + 0.3 * np.sin(2 * np.pi * 23 * tt))
    save('player/slide', sc, 0.7)

if __name__ == '__main__':
    main()
    print('ok')
