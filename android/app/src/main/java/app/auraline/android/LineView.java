package app.auraline.android;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/** Transparent, non-interactive canvas using the desktop Line geometry. */
public final class LineView extends View {
    private final Paint paint = new Paint(3);
    private final LineMotion motion = new LineMotion();
    private long lastFrame = System.nanoTime();
    private final float[][] outer = new float[145][2];
    private final float[][] body = new float[145][2];
    private final float[][] middle = new float[145][2];
    private final float[][] halo = new float[145][2];
    public boolean clockwise = true;
    public int colour = Color.rgb(105, 223, 209);
    public int lineSpan = 18, thickness = 4, glow = 22, intensity = 90, speed = 100;
    private boolean fullStage;
    private float outsideEnergy, outsideBuild, outsideImpact, outsidePulse, outsideSplit, outsideSpan=.525f;

    public LineView(Context context) { super(context); setLayerType(View.LAYER_TYPE_SOFTWARE, null); }
    void setFullStage(boolean value) { fullStage=value; invalidate(); }
    void copyMotionFrom(LineView other) {
        motion.copyFrom(other.motion);
        lastFrame=System.nanoTime();
        invalidate();
    }

    private void point(float width, float height, float t, float inset, float[] out) {
        float margin = .8f;
        float left = margin, top = margin, right = width - margin, bottom = height - margin;
        float radius = Math.min(28f, Math.min((right-left)/4f, (bottom-top)/4f));
        float horizontal = right-left-2*radius, vertical = bottom-top-2*radius;
        float arc = (float)Math.PI * radius / 2f;
        float perimeter = 2*(horizontal+vertical)+4*arc;
        float d = ((t % 1f)+1f)%1f * perimeter;
        float x, y;
        if (d < horizontal) { x=left+radius+d; y=top; }
        else if ((d -= horizontal) < arc) {
            float a=-(float)Math.PI/2+d/radius;
            x=right-radius+radius*(float)Math.cos(a); y=top+radius+radius*(float)Math.sin(a);
        } else if ((d -= arc) < vertical) { x=right; y=top+radius+d; }
        else if ((d -= vertical) < arc) {
            float a=d/radius; x=right-radius+radius*(float)Math.cos(a); y=bottom-radius+radius*(float)Math.sin(a);
        } else if ((d -= arc) < horizontal) { x=right-radius-d; y=bottom; }
        else if ((d -= horizontal) < arc) {
            float a=(float)Math.PI/2+d/radius;
            x=left+radius+radius*(float)Math.cos(a); y=bottom-radius+radius*(float)Math.sin(a);
        } else if ((d -= arc) < vertical) { x=left; y=bottom-radius-d; }
        else { d-=vertical; float a=(float)Math.PI+d/radius;
            x=left+radius+radius*(float)Math.cos(a); y=top+radius+radius*(float)Math.sin(a); }
        float dx=width*.5f-x, dy=height*.5f-y;
        float norm=Math.max(1f,(float)Math.hypot(dx,dy));
        out[0]=x+dx/norm*inset; out[1]=y+dy/norm*inset;
    }

    private Path ribbon(float[][] outside, float[][] inside) {
        Path path=new Path(); path.moveTo(outside[0][0],outside[0][1]);
        for (int i=1;i<outside.length;i++) path.lineTo(outside[i][0],outside[i][1]);
        for (int i=inside.length-1;i>=0;i--) path.lineTo(inside[i][0],inside[i][1]);
        path.close(); return path;
    }

    private void fill(Canvas canvas, Path path, int alpha) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(colour);
        paint.setAlpha(Math.max(0,Math.min(255,alpha)));
        canvas.drawPath(path,paint);
    }

    private static float ease(float current, float target, float dt, float attack, float release) {
        float time=target>current?attack:release;
        return current+(target-current)*(1f-(float)Math.exp(-dt/time));
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        LineSettings.apply(getContext(),this);
        colour=LineSettings.accent(getContext());
        long now=System.nanoTime(); float dt=Math.min(.1f,(now-lastFrame)/1_000_000_000f); lastFrame=now;
        boolean reactive=LineSettings.get(getContext(),"reactive",true);
        float energy=reactive?AudioState.energy:0, beat=reactive?AudioState.beat:0;
        float build=reactive?AudioState.build:0, impact=reactive?AudioState.impact:0;
        boolean playing=AudioState.active && reactive;
        motion.advance(dt,beat,energy,build,impact,playing,speed*(.78f+.32f*energy+.55f*impact));
        outsideEnergy=ease(outsideEnergy,energy,dt,.20f,.46f);
        outsideBuild=ease(outsideBuild,build,dt,.24f,.55f);
        outsideImpact=ease(outsideImpact,impact,dt,.16f,.42f);
        outsidePulse=ease(outsidePulse,motion.pulse,dt,.14f,.45f);
        outsideSplit=ease(outsideSplit,motion.split,dt,.16f,.48f);
        if (!fullStage) {
            energy=outsideEnergy;
            build=outsideBuild;
            impact=outsideImpact;
        }
        float pulse=fullStage?motion.pulse:outsidePulse;
        float split=fullStage?motion.split:outsideSplit;
        float width=getWidth(),height=getHeight();
        if (width<20 || height<20) return;
        float expression=LineMotion.clamp(energy*.55f+build*.40f+pulse*.75f+impact*.35f);
        float outside=LineSettings.get(getContext(),"outsidePresence",55)/100f;
        float footprint=fullStage?1f:Math.max(.30f,outside);
        float liveThickness=thickness*(.78f+.35f*energy+.58f*pulse);
        float liveGlow=glow*(.55f+.55f*energy+.95f*pulse)*(fullStage?1f:footprint*.7f);
        float extra=(lineSpan-18)*.002f+(motion.length-.65f)*.22f+expression*.025f;
        float span;
        if (fullStage) span=Math.max(.535f,Math.min(.79f,.535f+extra));
        else {
            float targetSpan=Math.max(.50f,Math.min(.55f,.525f+(motion.length-.65f)*.025f+expression*.012f));
            outsideSpan=ease(outsideSpan,targetSpan,dt,.38f,.45f);
            span=outsideSpan;
        }
        float direction=clockwise?1f:-1f, head=direction*motion.phase;
        for (int i=0;i<=144;i++) {
            float u=i/144f, t=head-direction*span+direction*span*u;
            float taper=(float)Math.pow(Math.sin(Math.PI*u),.68);
            float wave=(float)Math.sin(u*Math.PI*2*1.65-motion.phase*Math.PI*2*1.9);
            float center=.28f+.44f*(.5f+.5f*(float)Math.sin(motion.phase*Math.PI*2*1.3));
            float crest=(float)Math.exp(-Math.pow((u-center)/.15f,2));
            float depth=(8+liveThickness*1.2f+energy*25+build*24+pulse*42);
            depth*=taper*(.48f+.52f*wave*wave)*(.74f+.26f*u)*(1+pulse*.95f*crest);
            depth*=footprint;
            point(width,height,t,0,outer[i]); point(width,height,t,depth,body[i]);
            point(width,height,t,depth*.47f,middle[i]); point(width,height,t,depth+liveGlow*.28f*taper,halo[i]);
        }
        float level=Math.min(1.25f,intensity/100f*(.72f+.27f*energy+.33f*pulse))
            *(fullStage?1f:.50f+outside*.32f);
        fill(canvas,ribbon(outer,halo),Math.round((24+energy*10+pulse*15)*level));
        fill(canvas,ribbon(outer,body),Math.round((160+energy*22+pulse*30)*level));
        fill(canvas,ribbon(outer,middle),Math.round((62+energy*16+pulse*20)*level));
        if (split>.08f) {
            Path branch=new Path();
            for (int i=0;i<=32;i++) {
                float u=.57f+(.83f-.57f)*i/32f;
                float envelope=(float)Math.pow(Math.sin(Math.PI*(u-.57f)/(.83f-.57f)),1.4);
                int j=Math.round(u*144); float dx=width*.5f-outer[j][0],dy=height*.5f-outer[j][1];
                float norm=Math.max(1f,(float)Math.hypot(dx,dy));
                float distance=(4+liveThickness*2)*split*envelope*footprint*(fullStage?1f:.65f);
                float x=body[j][0]+dx/norm*distance,y=body[j][1]+dy/norm*distance;
                if (i==0) branch.moveTo(x,y); else branch.lineTo(x,y);
            }
            paint.setColor(colour); paint.setAlpha(Math.round(165*split*level));
            paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(Math.max(1,liveThickness*.48f*footprint));
            paint.setStrokeCap(Paint.Cap.ROUND); paint.setStrokeJoin(Paint.Join.ROUND);
            canvas.drawPath(branch,paint);
        }
        postInvalidateDelayed(33);
    }
}
