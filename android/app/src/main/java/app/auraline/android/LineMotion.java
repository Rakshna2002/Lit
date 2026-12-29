package app.auraline.android;

/** Direct port of Lit's Python LineMotion timing rules. */
final class LineMotion {
    float phase, velocity, pulse, split, lastBeat, lastImpact, brake;
    float length = 1f;

    void copyFrom(LineMotion other) {
        phase=other.phase;velocity=other.velocity;pulse=other.pulse;split=other.split;
        lastBeat=other.lastBeat;lastImpact=other.lastImpact;brake=other.brake;length=other.length;
    }

    static float clamp(float v) { return Math.max(0f, Math.min(1f, v)); }

    void advance(float dt, float beat, float energy, float build, float impact, boolean playing, float speed) {
        dt = Math.max(0f, Math.min(.1f, dt));
        beat = clamp(beat); energy = clamp(energy); build = clamp(build); impact = clamp(impact);
        if (playing && beat > .73f && lastBeat <= .73f) {
            pulse = Math.max(pulse, beat);
            split = Math.max(split, .55f * beat);
        }
        if (playing && impact > .67f && lastImpact <= .67f) {
            pulse = Math.max(pulse, impact);
            split = Math.max(split, .9f * impact);
            brake = .9f;
        }
        lastBeat = beat; lastImpact = impact;
        pulse *= (float)Math.exp(-dt / .38f);
        split *= (float)Math.exp(-dt / .48f);
        brake = Math.max(0f, brake - dt);
        float pace = playing ? .065f + energy * .17f + build * .16f + pulse * .20f + impact * .22f : .009f;
        float targetVelocity = pace * (brake > 0f ? .35f : 1f);
        velocity += (targetVelocity - velocity) * (1f - (float)Math.exp(-dt / .13f));
        float targetLength = playing ? .58f + energy * .55f + build * .43f + pulse * .50f : .55f;
        length += (targetLength - length) * (1f - (float)Math.exp(-dt / .17f));
        phase = (phase + dt * velocity * Math.max(.2f, speed / 100f)) % 1f;
    }
}
