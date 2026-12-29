"""Shared, conservative real-time musical dynamics for visual engines.

These are energy phases, not claims about verse/chorus or instrumentation.
"""
from collections import deque
import math


class SongDynamics:
    def __init__(self):
        self.reset()

    def reset(self):
        self.energy = 0.0
        self.build = 0.0
        self.drop = 0.0
        self.impact = 0.0
        self.phase = 'quiet'
        self.history = deque()
        self.target_history = deque()
        self.last_time = None
        self.last_event = -1e9
        self.peak = 0.0
        self.previous_beat = 0.0
        self.last_impact_at = -1e9
        self.last_drop_at = -1e9
        self.reference_energy = 0.0

    def update(self, now, rms, bands, playing=True, beat=0.0):
        dt = .033 if self.last_time is None else max(.001, min(.5, now-self.last_time))
        self.last_time = now
        band = list(bands)
        target = min(1.0, max(0.0, rms*5.5 + band[0]*.35 + band[1]*.42 + band[2]*.22)) if playing else 0.0
        previous_energy=self.energy
        smoothing = 1-math.exp(-dt/(.55 if target>self.energy else 1.1))
        self.energy += (target-self.energy)*smoothing
        self.history.append((now,self.energy))
        self.target_history.append((now,target))
        while self.history and now-self.history[0][0]>14:
            self.history.popleft()
        while self.target_history and now-self.target_history[0][0]>14:
            self.target_history.popleft()
        older = [value for stamp,value in self.history if 3 <= now-stamp <= 7]
        reference = sum(older)/len(older) if older else self.energy
        self.reference_energy = reference
        old_targets = [value for stamp,value in self.target_history if 3 <= now-stamp <= 7]
        target_reference = sum(old_targets)/len(old_targets) if old_targets else target
        # A flat song slowly filling the smoothing buffer is not a build.
        rise = max(0.0,min(self.energy-reference,target-target_reference))
        self.build += (min(1,rise*3.5)-self.build)*min(1,dt*2)
        self.peak = max(self.energy,self.peak*math.exp(-dt/5))
        self.drop *= math.exp(-dt/1.1)
        self.impact *= math.exp(-dt/.75)
        # An ordinary onset is rhythm, not a scene change. Reserve impact for
        # an onset after a sustained rise or a genuinely large energy step.
        significant_rise = self.build>.34 and target>target_reference+.17
        sudden_arrival = target-target_reference>.32 and target-previous_energy>.22
        if playing and beat>.78 and self.previous_beat<=.78 and (
                significant_rise or sudden_arrival) and now-self.last_impact_at>6.0:
            self.impact=1.0
            self.last_impact_at=now
        self.previous_beat=beat
        if playing and self.peak>.46 and self.peak-self.energy>.25 and now-self.last_drop_at>4:
            self.drop = 1.0
            self.last_drop_at = now
            self.peak = self.energy
        if self.energy<.14:
            self.phase='quiet'
        elif self.drop>.45:
            self.phase='release'
        elif self.build>.30:
            self.phase='build'
        else:
            self.phase='steady'
        return self
