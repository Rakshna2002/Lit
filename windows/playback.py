"""Monotonic playback clock corrected by intermittent Windows media samples."""


class PlaybackClock:
    def __init__(self):
        self.track = None
        self.anchor_ms = 0.0
        self.anchor_time = 0.0
        self.reported_ms = None
        self.playing = False
        self.duration_ms = None

    def position(self, now):
        value = self.anchor_ms + max(0, now-self.anchor_time)*1000 if self.playing else self.anchor_ms
        if self.duration_ms and self.duration_ms > 0:
            value = min(value, self.duration_ms)
        return max(0, int(value))

    def update(self, track, reported_ms, playing, now, duration_ms=None):
        if not track or reported_ms is None:
            event='source_lost' if self.track else None
            self.track = None
            self.reported_ms = None
            self.playing = False
            return event
        reported_ms = max(0, int(reported_ms))
        event=None
        if track != self.track or self.reported_ms is None:
            event='track_changed'
            self.anchor_ms = reported_ms
            self.anchor_time = now
        elif playing != self.playing:
            event='playback_resumed' if playing else 'playback_paused'
            predicted = self.position(now)
            self.anchor_ms = reported_ms if abs(reported_ms-predicted)>2500 else predicted
            self.anchor_time = now
        elif reported_ms != self.reported_ms:
            predicted = self.position(now)
            difference = reported_ms-predicted
            # A large jump is a seek. Small delayed samples gently correct drift.
            if abs(difference)>3500: event='playback_seeked'
            self.anchor_ms = reported_ms if abs(difference)>3500 else predicted+difference*.2
            self.anchor_time = now
        # Repeated positions are common with Spotify: keep advancing locally.
        self.track = track
        self.reported_ms = reported_ms
        self.playing = playing
        self.duration_ms = duration_ms
        return event
