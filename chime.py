import math
import struct
import sys
import wave

rate = 44100
tones = [(0, 659.255, .69), (.18, 987.767, .56), (.425, 880, .6)]

def note(t, frequency):
    if t < 0:
        return 0
    phi = math.tau * frequency * t
    return (1 - math.exp(-500*t)) * (math.sin(phi)*math.exp(-5.6*t)
            + .22*math.sin(2.003*phi)*math.exp(-10*t)
            + .09*math.sin(3.975*phi)*math.exp(-17*t))

samples = [sum(volume*note(i/rate - onset, hz) for onset, hz, volume in tones)
           for i in range(int(rate*1.55))]
gain = 27000/max(map(abs, samples))
with wave.open(sys.argv[1], "wb") as out:
    out.setparams((1, 2, rate, 0, "NONE", "NONE"))
    out.writeframes(b"".join(struct.pack("<h", round(v*gain)) for v in samples))
