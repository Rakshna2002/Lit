package app.auraline.android;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

/** Black and album-colour stages sharing the live edge Line overlay. */
public final class StageView extends View {
    private final Paint paint=new Paint(3);
    private final boolean colourMode;

    public StageView(Context context,boolean colour) { super(context); colourMode=colour; }

    private void text(Canvas canvas,String value,float x,float baseline,float size,int colour,boolean bold,float maxWidth) {
        paint.reset(); paint.setAntiAlias(true); paint.setColor(colour); paint.setTextSize(size);
        paint.setTypeface(bold?android.graphics.Typeface.create("sans-serif-medium",1):android.graphics.Typeface.create("sans-serif",0));
        String shown=value==null?"":value;
        while (shown.length()>1 && paint.measureText(shown)>maxWidth) shown=shown.substring(0,shown.length()-2)+"…";
        canvas.drawText(shown,x,baseline,paint);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w=getWidth(),h=getHeight();
        int accent=TrackState.accent;
        canvas.drawColor(colourMode?TrackState.backdrop:Color.BLACK);
        if (colourMode) {
            paint.reset(); paint.setAntiAlias(true);
            float[] hsv=new float[3];Color.colorToHSV(accent,hsv);
            hsv[1]=Math.max(.27f,Math.min(.74f,hsv[1]*.75f));hsv[2]=Math.max(.48f,Math.min(.70f,hsv[2]*.82f));
            int bloom=Color.HSVToColor(hsv);
            paint.setShader(new RadialGradient(w*.53f,h*.40f,Math.max(w,h)*.75f,
                new int[]{bloom,TrackState.backdrop},null,Shader.TileMode.CLAMP));
            canvas.drawRect(0,0,w,h,paint); paint.setShader(null);
        }
        float density=getResources().getDisplayMetrics().density;
        float margin=Math.max(24*density,w*.065f);
        boolean landscape=w>h;
        float titleSize=Math.min(27*density,Math.max(21*density,w*.060f));
        float artistSize=16*density;
        float barHeight=Math.max(3*density,4);
        float artGap=28*density;
        float detailsHeight=titleSize+artistSize*1.65f+26*density+25*density+5*density;
        float artSize=landscape?Math.min(h*.72f,w*.42f):Math.min(w-margin*2,
            Math.min(h*.43f,h-detailsHeight-artGap-2*margin));
        artSize=Math.max(1,artSize);
        float detailsWidth=landscape?Math.min(w*.44f,w-2*margin-artSize-artGap):w-2*margin;
        float groupWidth=landscape?artSize+artGap+detailsWidth:artSize;
        float left=landscape?(w-groupWidth)/2:(w-artSize)/2;
        float top=landscape?(h-artSize)/2:(h-(artSize+artGap+detailsHeight))/2;
        RectF artRect=new RectF(left,top,left+artSize,top+artSize);
        float radius=Math.min(18*density,artSize*.035f);
        for (int offset:new int[]{18,10,4}) {
            float shift=offset*density*.55f;
            paint.reset();paint.setAntiAlias(true);paint.setColor(Color.argb(75/Math.max(1,offset/4),
                Color.red(accent),Color.green(accent),Color.blue(accent)));
            RectF layer=new RectF(artRect); layer.offset(shift,shift); canvas.drawRoundRect(layer,radius,radius,paint);
        }
        paint.setColor(0xff15202b);canvas.drawRoundRect(artRect,radius,radius,paint);
        Bitmap bitmap=TrackState.art;
        if (bitmap!=null && !bitmap.isRecycled()) {
            int side=Math.min(bitmap.getWidth(),bitmap.getHeight());
            Rect source=new Rect((bitmap.getWidth()-side)/2,(bitmap.getHeight()-side)/2,
                (bitmap.getWidth()+side)/2,(bitmap.getHeight()+side)/2);
            Path clip=new Path();clip.addRoundRect(artRect,radius,radius,Path.Direction.CW);
            canvas.save();canvas.clipPath(clip);paint.setColor(Color.WHITE);paint.setFilterBitmap(true);
            canvas.drawBitmap(bitmap,source,artRect,paint);canvas.restore();
        } else text(canvas,"LIT",left+artSize*.16f,top+artSize*.53f,Math.max(25,artSize*.085f),0xffe0f4ef,true,artSize*.72f);
        float textX=landscape?left+artSize+artGap:margin;
        float textRight=landscape?textX+detailsWidth:w-margin;
        float detailsTop=landscape?(h-detailsHeight)/2:top+artSize+artGap;
        float titleY=detailsTop+titleSize;
        float artistY=titleY+artistSize*1.65f;
        text(canvas,TrackState.title,textX,titleY,titleSize,Color.WHITE,true,textRight-textX);
        text(canvas,TrackState.artist,textX,artistY,artistSize,0xffe1e9eb,false,textRight-textX);
        float trackerLeft=textX,trackerRight=textRight;
        float progressY=artistY+26*density;
        paint.reset();paint.setAntiAlias(true);paint.setColor(0x88edf5f5);
        RectF bar=new RectF(trackerLeft,progressY,trackerRight,progressY+barHeight);
        canvas.drawRoundRect(bar,barHeight/2,barHeight/2,paint);
        long duration=TrackState.duration,position=TrackState.currentPosition();
        if (duration>0) {
            float fraction=Math.max(0,Math.min(1,position/(float)duration));
            paint.setColor(accent);
            RectF filled=new RectF(trackerLeft,progressY,trackerLeft+(trackerRight-trackerLeft)*fraction,progressY+barHeight);
            canvas.drawRoundRect(filled,barHeight/2,barHeight/2,paint);
        }
        float timerY=progressY+25*density;
        int timerColour=0xffdce7e9;
        text(canvas,duration>0?stamp(position):"—:——",trackerLeft,timerY,12*density,timerColour,false,w*.3f);
        paint.reset();paint.setAntiAlias(true);paint.setTextSize(12*density);
        paint.setTypeface(android.graphics.Typeface.create("sans-serif-medium",0));
        String end=duration>0?stamp(duration):"—:——";
        text(canvas,end,trackerRight-paint.measureText(end),timerY,12*density,timerColour,false,w*.3f);
        postInvalidateDelayed(150);
    }

    private String stamp(long milliseconds) {
        long seconds=Math.max(0,milliseconds/1000);
        return (seconds/60)+":"+String.format(java.util.Locale.US,"%02d",seconds%60);
    }
}
