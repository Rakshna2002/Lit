package app.auraline.android;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

public final class MainActivity extends Activity {
    private static final int OVERLAY=10, AUDIO=11, PROJECTION=12;
    private final int ink=0xff101215, panel=0xff1b1e22, raised=0xff24282d;
    private final int accent=0xffa9e5d7, muted=0xff9da5aa, hairline=0xff30353a;
    private TextView status;
    private boolean inSubpage;
    private TextView trackTitle,trackArtist;
    private ImageView trackArt;
    private Bitmap shownArt;
    private View blackSwatch,colourSwatch;
    private int shownAccent,shownBackdrop;
    private boolean onStage;
    private boolean visualizerRequested;
    private LineView stageLine;
    private long lastStageTap;
    private int stageTapCount;
    private int dp(float value) { return (int)(value*getResources().getDisplayMetrics().density+.5f); }
    private GradientDrawable background(int colour,int radius) {
        GradientDrawable bg=new GradientDrawable();bg.setColor(colour);bg.setCornerRadius(dp(radius));return bg;
    }
    private GradientDrawable outlined(int colour,int radius) {
        GradientDrawable bg=background(colour,radius);bg.setStroke(dp(1),hairline);return bg;
    }
    private TextView label(String value,int size,int colour) {
        TextView text=new TextView(this);text.setText(value);text.setTextSize(size);text.setTextColor(colour);
        text.setFontFeatureSettings("kern");return text;
    }
    private void add(LinearLayout parent,View child,int top) {
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,-2);params.topMargin=dp(top);parent.addView(child,params);
    }
    private TextView action(String value,int fill,int foreground,Runnable callback) {
        TextView view=label(value,15,foreground);
        view.setTypeface(android.graphics.Typeface.create("sans-serif-medium",0));
        view.setGravity(Gravity.CENTER);view.setMinHeight(dp(52));
        view.setPadding(dp(14),dp(12),dp(14),dp(12));
        view.setBackground(fill==panel?outlined(fill,15):background(fill,15));
        view.setClickable(true);view.setOnClickListener(v->callback.run());
        return view;
    }
    private TextView section(String value) {
        TextView title=label(value,11,muted);title.setLetterSpacing(.17f);
        title.setTypeface(android.graphics.Typeface.create("sans-serif-medium",0));return title;
    }
    private ScrollView page() {
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setBackgroundColor(ink);
        scroll.setVerticalScrollBarEnabled(false);return scroll;
    }
    private LinearLayout column(int left,int top,int right,int bottom) {
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(left),dp(top),dp(right),dp(bottom));return root;
    }
    private View trackCard() {
        shownArt=null;
        LinearLayout card=new LinearLayout(this);card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(14),dp(14),dp(14),dp(14));card.setBackground(outlined(panel,18));
        trackArt=new ImageView(this);trackArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
        trackArt.setBackground(background(raised,11));trackArt.setClipToOutline(true);
        card.addView(trackArt,new LinearLayout.LayoutParams(dp(70),dp(70)));
        LinearLayout copy=new LinearLayout(this);copy.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams copyParams=new LinearLayout.LayoutParams(0,-2,1);copyParams.leftMargin=dp(16);
        card.addView(copy,copyParams);
        TextView kicker=section("NOW PLAYING");kicker.setTextColor(accent);copy.addView(kicker);
        trackTitle=label("Your music",18,Color.WHITE);
        trackTitle.setTypeface(android.graphics.Typeface.create("sans-serif-medium",1));
        trackTitle.setSingleLine(true);trackTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams titleParams=new LinearLayout.LayoutParams(-1,-2);titleParams.topMargin=dp(7);
        copy.addView(trackTitle,titleParams);
        trackArtist=label("Play a song to begin",13,muted);
        trackArtist.setSingleLine(true);trackArtist.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams artistParams=new LinearLayout.LayoutParams(-1,-2);artistParams.topMargin=dp(2);
        copy.addView(trackArtist,artistParams);
        return card;
    }
    private void refreshTrack() {
        if (trackTitle==null || !trackTitle.isAttachedToWindow()) return;
        String title=TrackState.title;
        boolean available=TrackState.art!=null || !"System audio".equals(title);
        trackTitle.setText(available?title:"Your music");
        trackArtist.setText(available?TrackState.artist:"Play a song to begin");
        Bitmap art=TrackState.art;
        if (art!=shownArt) {
            shownArt=art;trackArt.setImageBitmap(art);
            if (art==null) trackArt.setBackground(background(raised,11));
        }
        if (shownAccent!=TrackState.accent || shownBackdrop!=TrackState.backdrop) {
            shownAccent=TrackState.accent;shownBackdrop=TrackState.backdrop;
            if (blackSwatch!=null) blackSwatch.invalidate();
            if (colourSwatch!=null) colourSwatch.invalidate();
        }
        trackTitle.postDelayed(this::refreshTrack,1200);
    }
    private View spaceCard(String name,String description,boolean colour) {
        LinearLayout card=new LinearLayout(this);card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(14),dp(13),dp(14),dp(13));card.setBackground(outlined(panel,17));
        View swatch=new ModeSwatchView(colour);
        if (colour) colourSwatch=swatch;else blackSwatch=swatch;
        card.addView(swatch,new LinearLayout.LayoutParams(dp(52),dp(52)));
        LinearLayout copy=new LinearLayout(this);copy.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams copyParams=new LinearLayout.LayoutParams(0,-2,1);copyParams.leftMargin=dp(15);
        card.addView(copy,copyParams);
        TextView title=label(name,16,Color.WHITE);title.setTypeface(android.graphics.Typeface.create("sans-serif-medium",1));copy.addView(title);
        TextView subtitle=label(description,12,muted);LinearLayout.LayoutParams sub=new LinearLayout.LayoutParams(-1,-2);
        sub.topMargin=dp(3);copy.addView(subtitle,sub);
        TextView arrow=label("↗",19,accent);card.addView(arrow);
        card.setClickable(true);card.setOnClickListener(v->confirmStage(colour));return card;
    }
    private final class ModeSwatchView extends View {
        private final boolean colourMode;
        private final Paint pen=new Paint(3);
        ModeSwatchView(boolean colour) { super(MainActivity.this);colourMode=colour; }
        @Override protected void onDraw(Canvas canvas) {
            float w=getWidth(),h=getHeight(),r=dp(11);
            int base=colourMode?TrackState.backdrop:Color.BLACK;
            pen.setStyle(Paint.Style.FILL);pen.setColor(base);
            canvas.drawRoundRect(new RectF(0,0,w,h),r,r,pen);
            Path clip=new Path();clip.addRoundRect(new RectF(0,0,w,h),r,r,Path.Direction.CW);
            canvas.save();canvas.clipPath(clip);
            Path flow=new Path();flow.moveTo(dp(1),h*.83f);
            flow.cubicTo(dp(2),h*.40f,dp(2),dp(2),w*.31f,dp(2));
            flow.cubicTo(w*.48f,dp(1),w*.71f,dp(5),w*.88f,dp(2));
            pen.setStyle(Paint.Style.STROKE);pen.setStrokeCap(Paint.Cap.ROUND);
            pen.setStrokeWidth(dp(5));pen.setColor(TrackState.accent);pen.setAlpha(48);
            canvas.drawPath(flow,pen);
            pen.setStrokeWidth(dp(2));pen.setAlpha(240);canvas.drawPath(flow,pen);
            canvas.restore();
            pen.setStrokeWidth(dp(1));pen.setColor(0xff50585c);pen.setAlpha(180);
            canvas.drawRoundRect(new RectF(dp(.5f),dp(.5f),w-dp(.5f),h-dp(.5f)),r,r,pen);
        }
    }
    private View menuCard(String name,String description,Runnable callback) {
        LinearLayout card=new LinearLayout(this);card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(18),dp(17),dp(18),dp(17));card.setBackground(outlined(panel,16));
        LinearLayout copy=new LinearLayout(this);copy.setOrientation(LinearLayout.VERTICAL);
        card.addView(copy,new LinearLayout.LayoutParams(0,-2,1));
        TextView title=label(name,15,Color.WHITE);title.setTypeface(android.graphics.Typeface.create("sans-serif-medium",0));copy.addView(title);
        TextView subtitle=label(description,12,muted);LinearLayout.LayoutParams sub=new LinearLayout.LayoutParams(-1,-2);
        sub.topMargin=dp(3);copy.addView(subtitle,sub);
        card.addView(label("→",19,accent));card.setClickable(true);card.setOnClickListener(v->callback.run());return card;
    }
    @Override public void onCreate(Bundle state) { super.onCreate(state);showHome(); }
    @Override protected void onResume() { super.onResume();if (!onStage && status!=null) status.setText(AudioState.captureRunning?"●  Line active":"○  Line is ready"); }
    private void showHome() {
        if (stageLine!=null) { LineService.leaveStage(stageLine);stageLine=null; }
        onStage=false;inSubpage=false;getWindow().getDecorView().setSystemUiVisibility(0);
        getWindow().setStatusBarColor(ink);getWindow().setNavigationBarColor(ink);
        if (Build.VERSION.SDK_INT>=28) {
            WindowManager.LayoutParams window=getWindow().getAttributes();
            window.layoutInDisplayCutoutMode=WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT;
            getWindow().setAttributes(window);
        }
        ScrollView scroll=page();
        LinearLayout root=column(24,26,24,38);scroll.addView(root);
        LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout name=new LinearLayout(this);name.setOrientation(LinearLayout.VERTICAL);
        TextView brand=label("Lit",26,Color.WHITE);
        brand.setTypeface(android.graphics.Typeface.create("sans-serif-medium",1));brand.setLetterSpacing(-.035f);
        name.addView(brand);
        TextView signature=section("MUSIC IN MOTION");signature.setTextColor(accent);
        LinearLayout.LayoutParams sigParams=new LinearLayout.LayoutParams(-1,-2);sigParams.topMargin=dp(1);name.addView(signature,sigParams);
        header.addView(name,new LinearLayout.LayoutParams(0,-2,1));
        TextView edition=label("01 / ANDROID",10,muted);edition.setLetterSpacing(.12f);header.addView(edition);
        add(root,header,0);
        add(root,trackCard(),31);
        status=label(AudioState.captureRunning?"●  Line active":"○  Line is ready",13,accent);
        status.setPadding(dp(2),0,0,0);add(root,status,17);
        LinearLayout actions=new LinearLayout(this);actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.addView(action("Start Line",accent,ink,()->chooseSource(true)),new LinearLayout.LayoutParams(0,dp(54),1));
        TextView stop=action("Stop",panel,Color.WHITE,()->{
            stopService(new Intent(this,LineService.class));status.setText("Line stopping…");
            status.postDelayed(()->status.setText(AudioState.captureRunning?"Line is still stopping":"Line stopped"),750);
        });
        LinearLayout.LayoutParams stopParams=new LinearLayout.LayoutParams(dp(96),dp(54));stopParams.leftMargin=dp(10);
        actions.addView(stop,stopParams);add(root,actions,17);
        add(root,section("LISTENING SPACES"),34);
        add(root,spaceCard("Black", "Pure focus", false),12);
        add(root,spaceCard("Album colour", "A room shaped by the cover", true),10);
        TextView hint=label("Tap three times to leave a listening space",12,muted);add(root,hint,11);
        add(root,section("PERSONALISE"),34);
        add(root,menuCard("Tune the Line", "Motion, colour and outside presence",this::showControls),12);
        add(root,menuCard("Music access", "Song details and audio source",this::showMusicAccess),10);
        setContentView(scroll);
        scroll.post(()->scroll.scrollTo(0,0));
        trackTitle.post(this::refreshTrack);
    }
    private LinearLayout subpage(String title,String description) {
        inSubpage=true;status=null;trackTitle=null;trackArtist=null;trackArt=null;
        ScrollView scroll=page();LinearLayout root=column(24,26,24,38);scroll.addView(root);
        TextView back=label("←  Lit",14,accent);back.setTypeface(android.graphics.Typeface.create("sans-serif-medium",0));
        back.setPadding(0,dp(6),0,dp(6));back.setOnClickListener(v->showHome());add(root,back,0);
        TextView heading=label(title,29,Color.WHITE);
        heading.setTypeface(android.graphics.Typeface.create("sans-serif-medium",1));heading.setLetterSpacing(-.025f);
        add(root,heading,27);
        TextView intro=label(description,14,muted);intro.setLineSpacing(dp(3),1);add(root,intro,7);
        setContentView(scroll);return root;
    }
    private void showControls() {
        LinearLayout root=subpage("Tune the Line","A little control over how the music moves.");
        add(root,section("RESPONSE"),32);
        toggle(root,"React to music","reactive",true);
        toggle(root,"Use album colour","auto",true);
        toggle(root,"Clockwise flow","clockwise",true);
        add(root,action("Choose a custom colour  →",panel,Color.WHITE,this::chooseColour),12);
        add(root,section("SHAPE & MOTION"),32);
        slider(root,"Reach","reach",5,45,18);
        slider(root,"Thickness","thickness",2,12,4);
        slider(root,"Glow","glow",5,65,22);
        slider(root,"Speed","speed",20,200,100);
        slider(root,"Intensity","intensity",20,100,90);
        add(root,section("OUTSIDE THE LISTENING SPACE"),32);
        slider(root,"Outside presence","outsidePresence",25,100,55);
        slider(root,"Audio sensitivity","sensitivity",30,200,100);
        add(root,action("Reset to defaults",panel,Color.WHITE,()->new AlertDialog.Builder(this)
            .setTitle("Reset Line settings?").setMessage("Restore the original reach, thickness, glow, speed, intensity, outside presence, sensitivity and colour settings.")
            .setPositiveButton("Reset",(dialog,which)->{LineSettings.reset(this);showControls();})
            .setNegativeButton("Cancel",null).show()),26);
    }
    private void showMusicAccess() {
        LinearLayout root=subpage("Music access","Connect song details or choose another audio source.");
        add(root,section("SONG DETAILS"),32);
        add(root,menuCard("Allow song details", "Cover art, title and artist",()->
            startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))),12);
        add(root,section("AUDIO SOURCE"),32);
        add(root,menuCard("Playback capture", "Optional source for other players",()->{
            showHome();chooseSource(false);
        }),12);
        TextView note=label("Playback capture opens Android’s screen-recording prompt. Some players do not permit this source. Start Line on the home screen uses the output mix.",13,muted);
        note.setLineSpacing(dp(3),1);add(root,note,15);
    }
    private void toggle(LinearLayout root,String title,String key,boolean fallback) {
        Switch sw=new Switch(this);sw.setText(title);sw.setTextColor(Color.WHITE);sw.setTextSize(15);
        sw.setChecked(LineSettings.get(this,key,fallback));sw.setOnCheckedChangeListener((button,checked)->LineSettings.put(this,key,checked));
        sw.setPadding(dp(16),dp(12),dp(16),dp(12));sw.setMinHeight(dp(56));
        sw.setBackground(outlined(panel,14));
        sw.setThumbTintList(android.content.res.ColorStateList.valueOf(accent));
        add(root,sw,9);
    }
    private void chooseColour() {
        String[] names={"Aqua","Electric blue","Violet","Magenta","Coral","Amber","Lime"};
        int[] colours={0xff69dfd1,0xff3988ff,0xff9666f0,0xffed52ba,0xffff654c,0xffffb333,0xff8dcd43};
        new AlertDialog.Builder(this).setTitle("Custom line colour")
            .setItems(names,(dialog,index)->{LineSettings.put(this,"colour",colours[index]);LineSettings.put(this,"auto",false);showControls();})
            .setNegativeButton("Cancel",null).show();
    }
    private void slider(LinearLayout root,String title,String key,int min,int max,int fallback) {
        LinearLayout card=column(14,12,14,8);card.setBackground(outlined(panel,14));
        LinearLayout heading=new LinearLayout(this);heading.setGravity(Gravity.CENTER_VERTICAL);
        TextView caption=label(title,14,Color.WHITE);heading.addView(caption,new LinearLayout.LayoutParams(0,-2,1));
        TextView valueText=label(String.valueOf(LineSettings.get(this,key,fallback)),13,accent);
        heading.addView(valueText);card.addView(heading);
        SeekBar seek=new SeekBar(this);seek.setMax(max-min);seek.setProgress(LineSettings.get(this,key,fallback)-min);
        seek.setProgressTintList(android.content.res.ColorStateList.valueOf(accent));
        seek.setThumbTintList(android.content.res.ColorStateList.valueOf(accent));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar bar,int progress,boolean user) { int value=progress+min;valueText.setText(String.valueOf(value));if(user)LineSettings.put(MainActivity.this,key,value); }
            public void onStartTrackingTouch(SeekBar bar) {} public void onStopTrackingTouch(SeekBar bar) {}
        });card.addView(seek,new LinearLayout.LayoutParams(-1,-2));add(root,card,9);
    }
    private void confirmStage(boolean colour) {
        new AlertDialog.Builder(this).setTitle("Enter "+(colour?"album colour":"black")+" screen?")
            .setMessage("The listening space fills the display, including the camera and navigation areas. Tap anywhere three times to exit. Back/Escape also returns.")
            .setPositiveButton("Enter",(dialog,which)->showStage(colour)).setNegativeButton("Cancel",null).show();
    }
    private void showStage(boolean colour) {
        onStage=true;
        if (Build.VERSION.SDK_INT>=28) {
            WindowManager.LayoutParams window=getWindow().getAttributes();
            window.layoutInDisplayCutoutMode=Build.VERSION.SDK_INT>=30?
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS:
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            getWindow().setAttributes(window);
        }
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN|
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY|
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN|View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION|
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        FrameLayout frame=new FrameLayout(this);frame.setBackgroundColor(Color.BLACK);
        frame.addView(new StageView(this,colour),new FrameLayout.LayoutParams(-1,-1));
        stageLine=new LineView(this);
        stageLine.setFullStage(true);
        LineService.enterStage(stageLine);
        frame.addView(stageLine,new FrameLayout.LayoutParams(-1,-1));
        stageTapCount=0;lastStageTap=0;
        frame.setClickable(true);
        frame.setOnTouchListener((view,event)->{
            if(event.getAction()==MotionEvent.ACTION_UP) {
                long now=SystemClock.uptimeMillis();
                stageTapCount=now-lastStageTap<700?stageTapCount+1:1;
                lastStageTap=now;
                if(stageTapCount>=3){showHome();return true;}
            }
            return true;
        });
        setContentView(frame);
    }
    @Override protected void onDestroy() {
        if (stageLine!=null) LineService.leaveStage(stageLine);
        super.onDestroy();
    }
    @Override protected void onPause() {
        if (onStage) showHome();
        super.onPause();
    }
    @Override public boolean onKeyDown(int code,KeyEvent event) {
        if (onStage && (code==KeyEvent.KEYCODE_BACK||code==KeyEvent.KEYCODE_ESCAPE)) { showHome();return true; }
        return super.onKeyDown(code,event);
    }
    @Override public void onBackPressed() { if (onStage||inSubpage) showHome();else super.onBackPressed(); }
    private void chooseSource(boolean visualizer) {
        visualizerRequested=visualizer;
        if (AudioState.captureRunning) {
            stopService(new Intent(this,LineService.class));
            status.setText("Switching music source…");
            status.postDelayed(()->{
                if(AudioState.captureRunning)status.setText("Line is still stopping · tap Start again");
                else startFlow();
            },1200);
        } else startFlow();
    }
    private void startFlow() {
        if (!Settings.canDrawOverlays(this)) {
            status.setText("Allow display over other apps, then return here.");
            startActivityForResult(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+getPackageName())),OVERLAY);return;
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},AUDIO);return;
        }
        if (visualizerRequested) {
            Intent service=new Intent(this,LineService.class);service.setAction("VISUALIZER");
            if(Build.VERSION.SDK_INT>=26)startForegroundService(service);else startService(service);
            status.setText("Output mix starting · play music to check response");
            status.postDelayed(()->status.setText(AudioState.captureRunning?
                "Line running · output mix":"Output mix unavailable on this device"),1100);
            return;
        }
        MediaProjectionManager manager=(MediaProjectionManager)getSystemService(MEDIA_PROJECTION_SERVICE);
        startActivityForResult(manager.createScreenCaptureIntent(),PROJECTION);
    }
    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if (request==OVERLAY) { if(Settings.canDrawOverlays(this))startFlow();else status.setText("Overlay permission is needed for the edge."); }
        else if (request==PROJECTION) {
            if (result==RESULT_OK && data!=null) {
                Intent service=new Intent(this,LineService.class);service.putExtra("result",result);service.putExtra("data",data);
                if(Build.VERSION.SDK_INT>=26)startForegroundService(service);else startService(service);
                status.setText("Line starting · Stop from here or its notification");
                status.postDelayed(()->status.setText(AudioState.captureRunning?"Line running · music response active":"Capture unavailable · try starting again"),900);
            } else status.setText("Audio capture was not approved.");
        }
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] grants) {
        super.onRequestPermissionsResult(request,permissions,grants);
        if (request==AUDIO) { if(grants.length>0&&grants[0]==PackageManager.PERMISSION_GRANTED)startFlow();else status.setText("Audio permission is needed for music response."); }
    }
}
