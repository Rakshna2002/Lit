package app.auraline.android;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;

final class LineSettings {
    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("line",Context.MODE_PRIVATE);
    }
    static int get(Context context,String key,int fallback) { return prefs(context).getInt(key,fallback); }
    static boolean get(Context context,String key,boolean fallback) { return prefs(context).getBoolean(key,fallback); }
    static void put(Context context,String key,int value) { prefs(context).edit().putInt(key,value).apply(); }
    static void put(Context context,String key,boolean value) { prefs(context).edit().putBoolean(key,value).apply(); }
    static void reset(Context context) { prefs(context).edit().clear().apply(); }
    static int accent(Context context) {
        return get(context,"auto",true)?TrackState.accent:get(context,"colour",Color.rgb(105,223,209));
    }
    static void apply(Context context,LineView line) {
        line.clockwise=get(context,"clockwise",true);
        line.lineSpan=get(context,"reach",18);
        line.thickness=get(context,"thickness",4);
        line.glow=get(context,"glow",22);
        line.intensity=get(context,"intensity",90);
        line.speed=get(context,"speed",100);
    }
}
