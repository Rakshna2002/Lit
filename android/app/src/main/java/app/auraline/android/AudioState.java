package app.auraline.android;

final class AudioState {
    static volatile float energy, beat, build, impact;
    static volatile boolean active;
    static volatile boolean captureRunning;
    static void reset() { energy=beat=build=impact=0; active=false; captureRunning=false; }
}
