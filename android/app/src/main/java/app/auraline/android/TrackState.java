package app.auraline.android;

import android.graphics.Bitmap;
import android.graphics.Color;

final class TrackState {
    static volatile String title="System audio", artist="Lit";
    static volatile Bitmap art;
    static volatile int accent=Color.rgb(105,223,209);
    static volatile int backdrop=Color.rgb(25,61,64);
    static volatile long position, duration, updatedAt;
    static volatile float speed;

    static int fromArt(Bitmap bitmap) {
        if (bitmap==null) return Color.rgb(105,223,209);
        int width=bitmap.getWidth(),height=bitmap.getHeight();
        int[] count=new int[384],red=new int[384],green=new int[384],blue=new int[384];
        float[] hsv=new float[3];
        for (int y=0;y<height;y+=Math.max(1,height/32))
            for (int x=0;x<width;x+=Math.max(1,width/32)) {
                int pixel=bitmap.getPixel(x,y); Color.colorToHSV(pixel,hsv);
                int hue=Math.min(23,(int)(hsv[0]/15f));
                int saturation=Math.min(3,(int)(hsv[1]*4));
                int value=Math.min(3,(int)(hsv[2]*4));
                int bin=(hue*4+saturation)*4+value;
                count[bin]++;red[bin]+=Color.red(pixel);green[bin]+=Color.green(pixel);blue[bin]+=Color.blue(pixel);
            }
        int best=-1,neutral=-1;float bestScore=0,neutralScore=0;
        for (int i=0;i<count.length;i++) {
            if (count[i]==0) continue;
            int pixel=Color.rgb(red[i]/count[i],green[i]/count[i],blue[i]/count[i]);
            Color.colorToHSV(pixel,hsv);
            float n=count[i]*hsv[2];
            if(n>neutralScore){neutralScore=n;neutral=i;}
            if(hsv[1]<.24f||hsv[2]<.18f)continue;
            float score=(float)Math.sqrt(count[i])*hsv[1]*hsv[1]*(.5f+hsv[2]);
            if(score>bestScore){bestScore=score;best=i;}
        }
        int selected=best>=0?best:neutral;
        if(selected<0)return Color.rgb(197,204,210);
        int pixel=Color.rgb(red[selected]/count[selected],green[selected]/count[selected],blue[selected]/count[selected]);
        Color.colorToHSV(pixel,hsv);
        if(best<0){hsv[1]=0;hsv[2]=Math.max(.65f,hsv[2]);}
        else {hsv[1]=Math.max(.5f,Math.min(1,hsv[1]*1.20f));hsv[2]=Math.max(.80f,hsv[2]);}
        return Color.HSVToColor(hsv);
    }

    static int background(int accent) {
        float[] hsv=new float[3]; Color.colorToHSV(accent,hsv);
        if (hsv[1]<.15f) return Color.rgb(65,68,73);
        hsv[1]=Math.min(.86f,Math.max(.55f,hsv[1]));
        hsv[2]=Math.min(.52f,Math.max(.37f,hsv[2]*.58f));
        return Color.HSVToColor(hsv);
    }

    static long currentPosition() {
        if (speed==0) return position;
        long current=position+(long)((android.os.SystemClock.elapsedRealtime()-updatedAt)*speed);
        return duration>0?Math.min(duration,current):current;
    }
}
