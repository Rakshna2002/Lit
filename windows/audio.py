import ctypes as c
import threading
import time
from collections import deque
import numpy as np

HRESULT = c.c_long
DWORD = c.c_ulong
UINT = c.c_uint
REFERENCE_TIME = c.c_longlong
LPVOID = c.c_void_p

class GUID(c.Structure):
    _fields_ = [('a', c.c_uint32), ('b', c.c_uint16), ('d', c.c_uint16), ('e', c.c_ubyte * 8)]
    def __init__(self, s):
        import uuid
        u = uuid.UUID(s)
        super().__init__(u.time_low, u.time_mid, u.time_hi_version, (c.c_ubyte * 8).from_buffer_copy(u.bytes[8:]))

def method(obj, index, restype, *types):
    table = c.cast(obj, c.POINTER(c.POINTER(c.c_void_p))).contents
    return c.WINFUNCTYPE(restype, c.c_void_p, *types)(table[index])

def check(hr):
    if hr < 0:
        raise OSError(f'WASAPI error 0x{hr & 0xffffffff:08x}')

class AudioCapture:
    def __init__(self, callback):
        self.callback = callback
        self.running = False
        self.error = None
        self.thread = None

    def start(self):
        if self.running: return
        self.running = True
        self.thread = threading.Thread(target=self._loop, daemon=True)
        self.thread.start()

    def stop(self):
        self.running = False
        if self.thread and self.thread.is_alive(): self.thread.join(timeout=2)

    def _loop(self):
        ole = c.windll.ole32
        ole.CoInitializeEx(None, 0)
        enumerator = LPVOID(); device = LPVOID(); client = LPVOID(); capture = LPVOID(); fmt = LPVOID()
        try:
            check(ole.CoCreateInstance(c.byref(GUID('bcde0395-e52f-467c-8e3d-c4579291692e')), None, 1,
                c.byref(GUID('a95664d2-9614-4f35-a746-de8db63617e6')), c.byref(enumerator)))
            check(method(enumerator, 4, HRESULT, c.c_int, c.c_int, c.POINTER(LPVOID))(enumerator, 0, 0, c.byref(device)))
            check(method(device, 3, HRESULT, c.POINTER(GUID), DWORD, LPVOID, c.POINTER(LPVOID))(
                device, c.byref(GUID('1cb9ad4c-dbfa-4c32-b178-c2f568a703b2')), 23, None, c.byref(client)))
            check(method(client, 8, HRESULT, c.POINTER(LPVOID))(client, c.byref(fmt)))
            raw = c.string_at(fmt, 40)
            tag = int.from_bytes(raw[0:2], 'little'); channels = int.from_bytes(raw[2:4], 'little')
            rate = int.from_bytes(raw[4:8], 'little'); bits = int.from_bytes(raw[14:16], 'little')
            subtype = int.from_bytes(raw[24:28], 'little') if tag == 65534 else tag
            if subtype not in (1, 3) or bits not in (16, 32): raise RuntimeError('Unsupported audio mix format')
            check(method(client, 3, HRESULT, DWORD, DWORD, REFERENCE_TIME, REFERENCE_TIME, LPVOID, LPVOID)(
                client, 0, 0x20000, 1000000, 0, fmt, None))
            check(method(client, 14, HRESULT, c.POINTER(GUID), c.POINTER(LPVOID))(
                client, c.byref(GUID('c8adbd64-e71e-48a0-a4de-185c395cd317')), c.byref(capture)))
            check(method(client, 10, HRESULT)(client))
            last = time.monotonic()
            while self.running:
                count = UINT()
                check(method(capture, 5, HRESULT, c.POINTER(UINT))(capture, c.byref(count)))
                if not count.value:
                    if time.monotonic() - last > 0.25: self.callback(np.zeros(1024, dtype=np.float32), rate)
                    time.sleep(.01); continue
                data = LPVOID(); frames = UINT(); flags = DWORD(); p1 = c.c_ulonglong(); p2 = c.c_ulonglong()
                check(method(capture, 3, HRESULT, c.POINTER(LPVOID), c.POINTER(UINT), c.POINTER(DWORD), c.POINTER(c.c_ulonglong), c.POINTER(c.c_ulonglong))(
                    capture, c.byref(data), c.byref(frames), c.byref(flags), c.byref(p1), c.byref(p2)))
                if flags.value & 2: samples = np.zeros(frames.value, dtype=np.float32)
                else:
                    dtype = np.float32 if subtype == 3 else (np.int16 if bits == 16 else np.int32)
                    samples = np.frombuffer(c.string_at(data, frames.value * channels * (bits // 8)), dtype=dtype).astype(np.float32)
                    if subtype == 1: samples /= float(2 ** (bits - 1))
                    samples = samples.reshape(-1, channels).mean(axis=1)
                check(method(capture, 4, HRESULT, UINT)(capture, frames))
                self.callback(samples, rate); last = time.monotonic()
            method(client, 11, HRESULT)(client)
        except Exception as e:
            self.error = str(e)
            self.callback(np.zeros(1024, dtype=np.float32), 48000)
        finally:
            for obj in (capture, client, device, enumerator):
                if obj.value: method(obj, 2, c.c_ulong)(obj)
            if fmt.value: ole.CoTaskMemFree(fmt)
            ole.CoUninitialize()
            self.running = False

class Analyser:
    def __init__(self):
        self.buffer = np.zeros(4096, dtype=np.float32)
        self.values = np.zeros(6, dtype=np.float32)
        self.rms = 0.0
        self.beat = 0.0
        self.low_average = 0.001
        self.previous_spectrum = np.zeros(2049, dtype=np.float32)
        self.flux_history = deque(maxlen=60)
        self.beat_times = deque(maxlen=16)
        self.onset = 0.0
        self.bpm = None
        self.last = 0.0
        self.lock = threading.Lock()

    def ingest(self, samples, rate):
        with self.lock:
            n = min(len(samples), len(self.buffer))
            self.buffer = np.roll(self.buffer, -n)
            self.buffer[-n:] = samples[-n:]
            now = time.monotonic()
            if now - self.last < 1/30: return
            self.last = now
            self.rms = self.rms * .65 + float(np.sqrt(np.mean(self.buffer ** 2))) * .35
            spec = np.abs(np.fft.rfft(self.buffer * np.hanning(len(self.buffer)))) / len(self.buffer)
            flux=float(np.mean(np.maximum(spec-self.previous_spectrum,0)))
            self.previous_spectrum=spec.astype(np.float32)
            threshold=max(0.000005,float(np.median(self.flux_history))*1.7) if self.flux_history else 0.000005
            self.flux_history.append(flux)
            self.onset=self.onset*.72
            transient=flux>threshold and (not self.beat_times or now-self.beat_times[-1]>.18)
            if transient:
                self.onset=1.0
                self.beat_times.append(now)
                if len(self.beat_times)>=4:
                    intervals=np.diff(np.array(self.beat_times))
                    intervals=intervals[(intervals>.28)&(intervals<1.5)]
                    if len(intervals)>=3:
                        value=60/float(np.median(intervals))
                        self.bpm=round(value,1)
            freq = np.fft.rfftfreq(len(self.buffer), 1/rate)
            edges = [20, 60, 250, 500, 2000, 6000, 18000]
            raw = [float(np.mean(spec[(freq >= a) & (freq < b)])) if np.any((freq >= a) & (freq < b)) else 0 for a,b in zip(edges, edges[1:])]
            target = np.clip(np.array(raw) * 36, 0, 1)
            self.values = self.values * .68 + target * .32
            low = float(target[0]*.35 + target[1]*.65)
            self.beat *= .82
            if transient or (low > self.low_average * 1.55 and low > .055):
                self.beat = 1.0
            self.low_average = self.low_average*.94 + low*.06

    def snapshot(self):
        with self.lock: return self.rms, self.values.copy()

    def motion(self):
        with self.lock: return self.rms, self.values.copy(), self.beat

    def features(self):
        with self.lock:
            return {'rms':self.rms,'bands':self.values.copy(),'beat':self.beat,
                    'onset':self.onset,'bpm':self.bpm}
