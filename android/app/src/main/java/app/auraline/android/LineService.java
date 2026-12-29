package app.auraline.android;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.PixelFormat;
import android.graphics.drawable.Icon;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioPlaybackCaptureConfiguration;
import android.media.AudioRecord;
import android.media.audiofx.Visualizer;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;
import android.view.WindowManager;

public final class LineService extends Service {
    private static final String CHANNEL="auraline_capture";
    private static final int NOTIFICATION_ID=21;
    private static volatile LineService activeService;
    private WindowManager manager;
    private LineView line;
    private MediaProjection projection;
    private AudioRecord recorder;
    private Visualizer visualizer;
    private volatile boolean running;
    private Thread worker;
    private float meanRms,meanBass,oldRms,oldEnergy,oldBass,buildup;
    private long lastBeat,lastImpact,lastReport;
    private int onsetsSinceReport,impactsSinceReport;

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent,int flags,int startId) {
        if (intent!=null && "STOP".equals(intent.getAction())) { stopSelf(); return START_NOT_STICKY; }
        boolean outputMix=intent!=null && "VISUALIZER".equals(intent.getAction());
        if (intent==null || (!outputMix && intent.getParcelableExtra("data")==null)) { stopSelf(); return START_NOT_STICKY; }
        if (running) return START_NOT_STICKY;
        NotificationManager notifications=getSystemService(NotificationManager.class);
        notifications.createNotificationChannel(new NotificationChannel(CHANNEL,"Lit music response",NotificationManager.IMPORTANCE_LOW));
        Intent stop=new Intent(this,LineService.class); stop.setAction("STOP");
        PendingIntent stopAction=PendingIntent.getService(this,1,stop,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        Notification note=new Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.auraline_icon)
            .setContentTitle("Lit is responding to music")
            .setContentText("Tap Stop to remove the edge and end audio analysis")
            .addAction(new Notification.Action.Builder(Icon.createWithResource(this,R.drawable.auraline_icon),"Stop",stopAction).build()).build();
        if (Build.VERSION.SDK_INT>=34) startForeground(NOTIFICATION_ID,note,outputMix?
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE:ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        else startForeground(NOTIFICATION_ID,note);
        try {
            manager=(WindowManager)getSystemService(WINDOW_SERVICE);
            line=new LineView(this);
            WindowManager.LayoutParams params=new WindowManager.LayoutParams(-1,-1,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE|
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,PixelFormat.TRANSLUCENT);
            manager.addView(line,params);
            activeService=this;
            running=true;
            AudioState.captureRunning=true;
            if (outputMix) {
                startVisualizer();
                return START_NOT_STICKY;
            }
            MediaProjectionManager projectionManager=(MediaProjectionManager)getSystemService(MEDIA_PROJECTION_SERVICE);
            projection=projectionManager.getMediaProjection(intent.getIntExtra("result",0),intent.getParcelableExtra("data"));
            if (projection==null) throw new IllegalStateException("Capture approval expired");
            projection.registerCallback(new MediaProjection.Callback() {
                @Override public void onStop() { stopSelf(); }
            },new Handler(Looper.getMainLooper()));
            AudioPlaybackCaptureConfiguration capture=new AudioPlaybackCaptureConfiguration.Builder(projection)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA).build();
            int size=Math.max(4096,AudioRecord.getMinBufferSize(48000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT));
            recorder=new AudioRecord.Builder().setAudioFormat(new AudioFormat.Builder().setSampleRate(48000)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_IN_MONO).build())
                .setBufferSizeInBytes(size).setAudioPlaybackCaptureConfig(capture).build();
            if (recorder.getState()!=AudioRecord.STATE_INITIALIZED) throw new IllegalStateException("Playback capture unavailable");
            recorder.startRecording();
            worker=new Thread(this::captureLoop,"Lit audio analysis"); worker.start();
        } catch (Exception error) { Log.e("LitAudio","Audio source unavailable",error);stopSelf(); }
        return START_NOT_STICKY;
    }

    private void startVisualizer() {
        visualizer=new Visualizer(0);
        visualizer.setCaptureSize(Visualizer.getCaptureSizeRange()[1]);
        visualizer.setScalingMode(Visualizer.SCALING_MODE_AS_PLAYED);
        int rate=Math.min(20000,Visualizer.getMaxCaptureRate());
        visualizer.setDataCaptureListener(new Visualizer.OnDataCaptureListener() {
            @Override public void onWaveFormDataCapture(Visualizer source,byte[] wave,int samplingRate) {
                double sum=0,low=0;float filter=0;
                for(byte sample:wave) {
                    float value=((sample&255)-128)/128f;
                    sum+=value*value;filter+=.12f*(value-filter);low+=filter*filter;
                }
                updateDynamics((float)Math.sqrt(sum/wave.length),(float)Math.sqrt(low/wave.length));
            }
            @Override public void onFftDataCapture(Visualizer source,byte[] fft,int samplingRate) {}
        },rate,true,false);
        visualizer.setEnabled(true);
        Log.i("LitAudio","Output-mix Visualizer started");
    }

    private synchronized void updateDynamics(float rms,float bass) {
        float sensitivity=LineSettings.get(this,"sensitivity",100)/100f;
        long now=System.nanoTime();
        if(meanRms==0)meanRms=Math.max(.003f,rms);
        if(meanBass==0)meanBass=Math.max(.003f,bass);
        float ratio=rms/Math.max(.003f,meanRms);
        float energy=rms<.004f?0:LineMotion.clamp(.46f+(ratio-1)*2.6f*sensitivity);
        float beat=AudioState.beat*.72f;
        boolean bassRise=bass>meanBass*(1.14f/sensitivity) && bass>oldBass*1.07f;
        boolean levelRise=rms>meanRms*(1.18f/sensitivity) && rms>oldRms*1.08f;
        boolean onset=rms>.008f && (bassRise||levelRise) && now-lastBeat>220_000_000L;
        if (onset) { beat=1;lastBeat=now;onsetsSinceReport++; }
        buildup=Math.max(0,Math.min(1,buildup*.97f+Math.max(0,energy-oldEnergy)*.45f));
        float impact=AudioState.impact*.94f;
        if (onset && buildup>.16f && now-lastImpact>2_500_000_000L) {
            impact=1;lastImpact=now;buildup=0;impactsSinceReport++;
        }
        AudioState.energy=energy;AudioState.beat=beat;AudioState.build=buildup;
        AudioState.impact=impact;AudioState.active=rms>.003f;
        meanRms=meanRms*.98f+rms*.02f;
        meanBass=meanBass*.975f+bass*.025f;
        oldEnergy=oldEnergy*.7f+energy*.3f;oldBass=bass;oldRms=rms;
        if (now-lastReport>1_000_000_000L) {
            Log.i("LitAudio","level="+Math.round(rms*1000)+" energy="+Math.round(energy*100)+
                " onsets="+onsetsSinceReport+" impacts="+impactsSinceReport);
            onsetsSinceReport=0;impactsSinceReport=0;
            lastReport=now;
        }
    }

    private void captureLoop() {
        short[] samples=new short[1024];
        while (running) {
            int count=recorder.read(samples,0,samples.length);
            if (count<0) { stopSelf();break; }
            if (count==0) continue;
            double sum=0,low=0; float filter=0;
            for (int i=0;i<count;i++) {
                float s=samples[i]/32768f; sum+=s*s;
                filter+=.018f*(s-filter); low+=filter*filter;
            }
            updateDynamics((float)Math.sqrt(sum/count),(float)Math.sqrt(low/count));
        }
    }

    @Override public void onDestroy() {
        if (activeService==this) activeService=null;
        running=false;
        if (recorder!=null) { try { recorder.stop(); } catch (Exception ignored) {} recorder.release(); recorder=null; }
        if (visualizer!=null) { try { visualizer.setEnabled(false); } catch (Exception ignored) {} visualizer.release();visualizer=null; }
        if (worker!=null) { try { worker.join(500); } catch (InterruptedException ignored) {} worker=null; }
        if (line!=null) { try { manager.removeView(line); } catch (Exception ignored) {} line=null; }
        if (projection!=null) { projection.stop(); projection=null; }
        AudioState.reset();
        super.onDestroy();
    }

    static void enterStage(LineView stageLine) {
        LineService service=activeService;
        if (service!=null && service.line!=null) {
            stageLine.copyMotionFrom(service.line);
            service.line.setVisibility(android.view.View.INVISIBLE);
        }
    }

    static void leaveStage(LineView stageLine) {
        LineService service=activeService;
        if (service!=null && service.line!=null) {
            service.line.copyMotionFrom(stageLine);
            service.line.setVisibility(android.view.View.VISIBLE);
        }
    }
}
