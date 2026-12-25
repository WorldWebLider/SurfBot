"""Bo'sh qobiq uchun soxta miya: faqat ilovaning ishlashini sinash uchun, o'yinni bilmaydi."""
import json, time
import cv2, numpy as np


def _bayt(a):
    try: return np.frombuffer(memoryview(a), np.uint8)
    except TypeError: print("SINOV memoryview ishlamadi"); return np.frombuffer(bytes(a), np.uint8)


class Bot:
    def __init__(s, x, p): s.n = 0; s.t = 0; s.k = 0; s.t0 = None; s.ms = []; s.miya = None; print("SINOV miya", cv2.__version__, np.__version__)
    def sozla(s, n): s.dos = n
    def toxta(s): s.miya = None
    def rasm(s, a, w, h):
        t = time.perf_counter(); s.im = cv2.cvtColor(_bayt(a)[:w * h * 4].reshape(h, w, 4), cv2.COLOR_RGBA2BGR); s.r = 1000 * (time.perf_counter() - t); s.o = (w, h)
    def qadam(s, t, d, n, sarf):
        s.n += 1; s.miya = 1; s.t0 = s.t0 or t; s.ms.append((sarf * 1000, s.r)); d = np.array(d, np.float64)
        if s.n % 100 == 0: print("SINOV", s.o, "kadr", s.n, "fps %.1f" % (s.n / (t - s.t0)), "sarf ms %.1f" % np.median([a for a, _ in s.ms[-100:]]), "rasm ms %.2f" % np.median([b for _, b in s.ms[-100:]]), "ramka", n, d[:6].tolist(), "rang", s.im[225, 400].tolist(), s.im[5, 5].tolist())
        if t - s.t > 1.5:
            s.t = t; s.k += 1; a = ("chap", "ong", "sakrash", "sirpanish", "teg;640;360;x")[s.k % 5]; print("SINOV amal", a, "%.3f" % t); return a if ";" in a else a + ";sinov"
        return ""
    def reklama(s): return False
    def holat(s): return json.dumps({"fps": round(s.n / 10), "ms": 1, "qosh": 0, "oyin": s.k, "ortacha": 1, "rekord": 2})
